package eu.kanade.tachiyomi.extension.ar.mangadar

import android.util.Base64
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
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import org.jsoup.nodes.Document

@Source
abstract class MangaDar : KeiSource() {

    override val supportsLatest = true

    override fun OkHttpClient.Builder.configureClient() = rateLimit(2)

    // ============================== Popular ==============================

    override suspend fun getPopularMangaList(page: Int): MangasPage {
        val url = "$baseUrl/manga/page/$page/".toHttpUrl()
        val response = client.get(url, Fetch.DOCUMENT)
        return parseMangaListPage(response)
    }

    // ============================== Latest ===============================

    override suspend fun getLatestMangaList(page: Int): MangasPage {
        val urlBuilder = "$baseUrl/manga/".toHttpUrl().newBuilder()
            .addQueryParameter("sort", "new")
        if (page > 1) {
            urlBuilder.addPathSegment("page")
            urlBuilder.addPathSegment(page.toString())
        }
        val response = client.get(urlBuilder.build(), Fetch.DOCUMENT)
        return parseMangaListPage(response)
    }

    // ============================== Search ===============================

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        if (query.isNotBlank()) {
            val url = "$baseUrl/wp-admin/admin-ajax.php".toHttpUrl().newBuilder()
                .addQueryParameter("action", "mangaverse_search")
                .addQueryParameter("q", query)
                .build()
            val response = client.get(url, Fetch.DOCUMENT)
            return parseSearchJson(response)
        }

        val urlBuilder = "$baseUrl/manga/".toHttpUrl().newBuilder()

        val sortFilter = filters.firstInstanceOrNull<SortFilter>()
        val typeFilter = filters.firstInstanceOrNull<TypeFilter>()
        val statusFilter = filters.firstInstanceOrNull<StatusFilter>()
        val genreFilter = filters.firstInstanceOrNull<GenreFilter>()

        val sort = sortFilter?.selected.orEmpty()
        val type = typeFilter?.selected.orEmpty()
        val status = statusFilter?.selected.orEmpty()
        val genre = genreFilter?.selected.orEmpty()

        if (page > 1) {
            urlBuilder.addPathSegment("page")
            urlBuilder.addPathSegment(page.toString())
        }

        if (sort.isNotEmpty()) urlBuilder.addQueryParameter("sort", sort)
        if (type.isNotEmpty()) urlBuilder.addQueryParameter("type", type)
        if (status.isNotEmpty()) urlBuilder.addQueryParameter("status", status)
        if (genre.isNotEmpty()) urlBuilder.addQueryParameter("genre", genre)

        val response = client.get(urlBuilder.build(), Fetch.DOCUMENT)
        return parseMangaListPage(response)
    }

    // ============================== Details ==============================

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val slug = url.pathSegments.last { it.isNotEmpty() }
        if (slug.isBlank() || slug == "page") return null
        val response = client.get(url, Fetch.DOCUMENT)
        return parseMangaDetailsFromDoc(response.asJsoup()).apply {
            this.url = slug
            initialized = true
        }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val mangaUrl = "$baseUrl/manga/${manga.url}".toHttpUrl()
        val response = client.get(mangaUrl, Fetch.DOCUMENT)
        val doc = response.asJsoup()

        val mangaDetail = parseMangaDetailsFromDoc(doc).apply { url = manga.url }
        val chapterList = parseChaptersFromDoc(doc)

        return SMangaUpdate(mangaDetail, chapterList)
    }

    // ============================== Pages ===============================

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val url = "$baseUrl${chapter.url}".toHttpUrl()
        val response = client.get(url, Fetch.DOCUMENT)
        val doc = response.asJsoup()
        // The reader fills src from data-mds (base64 of a signed image URL) in JS
        return doc.select(".reader-page img[data-mds]").mapIndexed { index, img ->
            val imageUrl = String(Base64.decode(img.attr("data-mds"), Base64.DEFAULT))
            Page(index, imageUrl = imageUrl)
        }
    }

    // ============================== URLs ================================

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/manga/${manga.url}"

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl${chapter.url}"

    // ============================== Filters =============================

    override fun getFilterList(data: JsonElement?) = FilterList(
        SortFilter("الترتيب", sortingList),
        TypeFilter("النوع", typeList),
        StatusFilter("الحالة", statusList),
        GenreFilter("التصنيف", genreFilterList),
    )

    // ============================== Parsers ============================

    private fun parseSearchJson(response: Response): MangasPage {
        val result = response.parseAs<SearchResponse>()
        val mangas = result.data.map { item ->
            val slug = item.url.toHttpUrl().pathSegments.last { it.isNotEmpty() }
            SManga.create().apply {
                title = item.title
                thumbnailUrl = item.cover
                url = slug
            }
        }
        return MangasPage(mangas, false)
    }

    private fun parseMangaListPage(response: Response): MangasPage {
        val doc = response.asJsoup()
        val mangas = doc.select("a[href*=/manga/]").mapNotNull { element ->
            val href = element.absUrl("href")
            val segments = href.toHttpUrl().pathSegments.filter { it.isNotEmpty() }
            if (segments.size != 2 || segments[0] != "manga") return@mapNotNull null
            val slug = segments[1]
            if (slug.isBlank() || slug == "page") return@mapNotNull null
            val title = element.select("img").attr("alt")
                .ifBlank { element.select("h3, h4, .font-semibold").text() }
            if (title.isBlank()) return@mapNotNull null
            val thumbnail = element.select("img").let { img ->
                img.attr("abs:src").ifBlank { img.attr("abs:data-src") }
            }
            SManga.create().apply {
                url = slug
                this.title = title
                thumbnailUrl = thumbnail
            }
        }.distinctBy { it.url }
        val hasNextPage = doc.select("a.next, a[rel=next]").isNotEmpty()
        return MangasPage(mangas, hasNextPage)
    }

    private fun parseMangaDetailsFromDoc(doc: Document): SManga = SManga.create().apply {
        title = doc.select("h1").text()
        description = doc.select("meta[name=description]").attr("content")
            .ifBlank { doc.select("p.text-neutral-400").text() }
        val statusText = doc.text()
        status = when {
            statusText.contains("مستمر") -> SManga.Status.ONGOING
            statusText.contains("مكتمل") -> SManga.Status.COMPLETED
            else -> SManga.Status.UNKNOWN
        }
        genres = doc.select("a[href*=/genre/]")
            .distinctBy { it.text() }
            .map { it.text() }
        val infoRows = doc.select("aside div:has(> span)")
        infoRows.forEach { row ->
            val spans = row.select("span")
            if (spans.size >= 2) {
                val label = spans[0].text()
                val value = spans[1].text()
                when {
                    label.contains("المؤلف") -> author = value
                    label.contains("الرسام") -> artist = value
                }
            }
        }
        thumbnailUrl = doc.select("meta[property=og:image]").attr("content")
    }

    private fun parseChaptersFromDoc(doc: Document): List<SChapter> {
        val json = doc.selectFirst("script#mdg-manga-chapters-json")?.data()
            ?: error("Chapter list not found")
        return parseRows(json.parseAs<ChaptersDto>().rows)
    }

    // Each row is [id, number, url, timestamp, num]
    private fun parseRows(rows: List<JsonArray>): List<SChapter> {
        return rows.mapNotNull { row ->
            if (row.size < 4) return@mapNotNull null

            val chapterNumber = (row[1] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val chapterUrl = (row[2] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val timestamp = (row[3] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L

            if (chapterUrl.isBlank()) return@mapNotNull null

            SChapter.create().apply {
                this.url = chapterUrl.removePrefix(baseUrl)
                this.name = "الفصل $chapterNumber"
                this.chapterNumber = chapterNumber.toFloatOrNull() ?: 0f
                dateUpload = timestamp * 1000
            }
        }
    }
}
