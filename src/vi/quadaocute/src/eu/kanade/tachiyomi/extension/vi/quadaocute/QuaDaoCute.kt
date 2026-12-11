package eu.kanade.tachiyomi.extension.vi.quadaocute

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.network.rateLimit
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstance
import keiyoushi.utils.textOrNull
import keiyoushi.utils.tryParseDate
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Source
abstract class QuaDaoCute : KeiSource() {
    override fun OkHttpClient.Builder.configureClient(): OkHttpClient.Builder = rateLimit(3)

    override suspend fun getPopularMangaList(page: Int): MangasPage = getMangaList("danh-sach/truyen-hot", page)

    override suspend fun getLatestMangaList(page: Int): MangasPage = getMangaList("danh-sach/truyen-moi-cap-nhat", page)

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        if (query.isNotBlank()) {
            val url = "$baseUrl/tim-kiem-nang-cao".toHttpUrl().newBuilder()
                .addQueryParameter("keyword", query)
                .addQueryParameter("page", page.toString())
                .build()
            return parseMangaList(client.get(url, Fetch.DOCUMENT).asJsoup())
        }
        val genre = filters.firstInstance<GenreFilter>().toUriPart()
        val path = if (genre.isNotEmpty()) "the-loai/$genre" else "danh-sach/${filters.firstInstance<ListFilter>().toUriPart()}"
        return getMangaList(path, page)
    }

    private suspend fun getMangaList(path: String, page: Int): MangasPage {
        val url = "$baseUrl/$path".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
            .build()
        return parseMangaList(client.get(url, Fetch.DOCUMENT).asJsoup())
    }

    private fun parseMangaList(document: Document): MangasPage {
        val mangas = document.select(".comic-item").map { element ->
            val link = element.selectFirst(".comic-title-link a")!!
            SManga(url = "", title = link.attr("title")).apply {
                setUrlWithoutDomain(link.absUrl("href"))
                thumbnailUrl = element.selectFirst(".comic-img img")?.imageUrl()
            }
        }
        val hasNextPage = document.selectFirst(".pager li.next:not(.disabled) a") != null
        return MangasPage(mangas, hasNextPage)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val slug = url.pathSegments.firstOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val manga = SManga(url = "/$slug", title = "")
        val response = client.get(getMangaUrl(manga), Fetch.DOCUMENT, ensureSuccess = false)
        // Lists and genres (/danh-sach/..., /the-loai/...) share the /<slug> layout: their first segment alone is a 404.
        if (!response.isSuccessful) {
            response.close()
            return null
        }
        val document = response.asJsoup()
        if (document.selectFirst("h1.info-title") == null) return null
        return parseDetails(document, manga).apply { initialized = true }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(parseDetails(document, manga), parseChapters(document))
    }

    private fun parseDetails(document: Document, manga: SManga): SManga {
        val info = document.selectFirst(".comic-info")!!
        return SManga(url = manga.url, title = info.selectFirst("h1.info-title")!!.text()).apply {
            thumbnailUrl = document.selectFirst(".comic-intro img.img-thumbnail")?.imageUrl()
            author = info.infoValue("Tác giả")
            genre = info.select(".tags a").joinToString { it.text() }
            status = when (info.selectFirst(".comic-stt")?.text()) {
                "Đang tiến hành" -> SManga.Status.ONGOING
                "Đã hoàn thành" -> SManga.Status.COMPLETED
                else -> SManga.Status.UNKNOWN
            }
            description = info.infoValue("Tên khác")?.let { "Tên khác: $it" }
        }
    }

    // Unknown fields read "Đang cập nhật" ("being updated") instead of being left out.
    private fun Element.infoValue(label: String): String? = selectFirst(".comic-intro-text strong:contains($label) + span")
        ?.textOrNull()
        ?.takeUnless { it == "Đang cập nhật" }

    private fun parseChapters(document: Document): List<SChapter> = document.select(".chapter-table tbody tr").map { row ->
        val link = row.selectFirst("a[href]")!!
        SChapter(
            url = "",
            // Each name repeats the truncated title: "Zero Side [...] – Chap 57".
            name = link.selectFirst("span")!!.text().substringAfter("[...] – "),
        ).apply {
            setUrlWithoutDomain(link.absUrl("href"))
            dateUpload = dateFormat.tryParseDate(row.selectFirst("td:last-child")?.text(), timeZone)
        }
    }

    // Every chapter is behind a login, so this only finds images once the user has logged in through WebView.
    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val document = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        return document.select(".reading-detail .page-chapter img").mapIndexed { i, img ->
            Page(i, imageUrl = img.imageUrl())
        }
    }

    private fun Element.imageUrl(): String = absUrl("data-src").ifEmpty { absUrl("src") }

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(
        Filter.Header("Không áp dụng khi tìm theo tên. Thể loại được ưu tiên hơn danh sách."),
        ListFilter(),
        GenreFilter(),
    )

    private open class UriPartFilter(displayName: String, private val vals: Array<Pair<String, String>>) : Filter.Select<String>(displayName, vals.map { it.first }.toTypedArray()) {
        fun toUriPart() = vals[state].second
    }

    private class ListFilter :
        UriPartFilter(
            "Danh sách",
            arrayOf(
                "Truyện Hot" to "truyen-hot",
                "Mới cập nhật" to "truyen-moi-cap-nhat",
                "Truyện mới đăng" to "truyen-tranh-moi",
                "Xem nhiều" to "xem-nhieu",
                "Trọn bộ" to "tron-bo",
            ),
        )

    private class GenreFilter :
        UriPartFilter(
            "Thể loại",
            arrayOf(
                "Tất cả" to "",
                "18+" to "18",
                "ABO" to "abo",
                "BL Manhwa" to "bl-manhwa",
                "BoyLove" to "boylove",
                "Chuyển Sinh" to "chuyen-sinh",
                "Cổ Đại" to "co-dai",
                "Đam Mỹ" to "dam-my",
                "Doujinshi" to "doujinshi",
                "Drama" to "drama",
                "Dưa Leo Truyện" to "dua-leo-truyen",
                "Echi" to "echi",
                "Giả Tưởng" to "gia-tuong",
                "Hài Hước" to "hai-huoc",
                "Hành Động" to "hanh-dong",
                "Harem" to "harem",
                "Hentai" to "hentai",
                "Kịch Tính" to "kich-tinh",
                "Lãng Mạn" to "lang-man",
                "Manga" to "manga",
                "Manhua" to "manhua",
                "Manhwa" to "manhwa",
                "Ngược" to "nguoc",
                "Người Thú" to "nguoi-thu",
                "Niên Hạ" to "nien-ha",
                "Oneshot" to "oneshot",
                "Phiêu Lưu" to "phieu-luu",
                "Phương Tây" to "phuong-tay",
                "School" to "school",
                "Tình Cảm" to "tinh-cam",
                "Truyện Màu" to "truyen-mau",
                "Yaoi" to "yaoi",
            ),
        )

    companion object {
        private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
        private val timeZone = ZoneId.of("Asia/Ho_Chi_Minh")
    }
}
