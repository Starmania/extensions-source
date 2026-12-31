package eu.kanade.tachiyomi.extension.ja.mangarawink

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.attrOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

@Source
abstract class Mangarawink : KeiSource() {

    override suspend fun getPopularMangaList(page: Int): MangasPage = getMangaList(page, "hot")

    override suspend fun getLatestMangaList(page: Int): MangasPage = getMangaList(page, "")

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        if (query.isNotBlank()) return getSuggestions(query)
        return getMangaList(page, "search/manga") {
            filters.filterIsInstance<SelectFilter>()
                .filter { it.value.isNotEmpty() }
                .forEach { addQueryParameter(it.param, it.value) }
        }
    }

    // The search page answers HTTP 500, the header's search box still works: 10 results at most, not paged
    private suspend fun getSuggestions(query: String): MangasPage {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("Comic/Services/SuggestSearch.ashx")
            .addQueryParameter("q", query)
            .build()
        val mangas = client.get(url, Fetch.XHR).asJsoup().select("li > a").map { element ->
            SManga(
                url = element.absUrl("href").toHttpUrl().encodedPath,
                title = element.selectFirst(".name")!!.text(),
                thumbnailUrl = element.selectFirst("img")?.attrOrNull("abs:src"),
            )
        }
        return MangasPage(mangas, false)
    }

    private suspend fun getMangaList(page: Int, path: String, params: HttpUrl.Builder.() -> Unit = {}): MangasPage {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegments(path)
            .apply(params)
            .addQueryParameter("page", page.toString())
            .build()
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        // Home and /hot also open with a strip of top comics, outside .list_grid_out
        val mangas = document.select(".list_grid_out ul.list_grid > li").map { element ->
            val link = element.selectFirst(".book_name a")!!
            SManga(
                url = link.absUrl("href").toHttpUrl().encodedPath,
                title = link.text(),
                thumbnailUrl = element.selectFirst(".book_avatar img")?.attrOrNull("abs:data-original"),
            )
        }
        val hasNextPage = document.selectFirst(".page_redirect a:has(p.active) + a") != null
        return MangasPage(mangas, hasNextPage)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host || url.pathSegments.firstOrNull() != "manga") return null
        val slug = url.pathSegments.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
        val manga = SManga.create().apply { this.url = "/manga/$slug" }
        return getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(parseDetails(document, manga.url), parseChapters(document))
    }

    private fun parseDetails(document: Document, mangaUrl: String) = SManga.create().apply {
        val info = document.selectFirst(".book_info")!!
        url = mangaUrl
        title = info.selectFirst("h1")!!.text()
        thumbnailUrl = info.selectFirst(".book_avatar img")?.attrOrNull("abs:src")
        author = info.selectFirst(".author .col-xs-9")?.text()
            ?.takeIf { it != "更新中" }
            ?.split(",")
            ?.joinToString { it.trim() }
        genres = info.select(".list01 a").map { it.text() }
        description = MarkdownDescription.Builder()
            .description(
                document.select(".story-detail-info p")
                    .map { it.text() }
                    // Older entries open with an SEO line, "<romanized title> Raw free"
                    .filterNot { it.isEmpty() || it.endsWith("Raw free") }
                    .joinToString("\n\n"),
            )
            .build()
        altTitles = info.selectFirst(".other-name")?.text()?.split(",").orEmpty().filter { it.trim() != title }
    }

    private fun parseChapters(document: Document) = document.select(".works-chapter-item").map { element ->
        SChapter.create().apply {
            val link = element.selectFirst(".name-chap a")!!
            setUrlWithoutDomain(link.absUrl("href"))
            name = link.text()
            dateUpload = parseRelativeDate(element.selectFirst(".time-chap")?.text())
        }
    }

    private fun parseRelativeDate(text: String?): Long {
        val (amount, unit) = text?.let { RELATIVE_DATE_REGEX.find(it) }?.destructured ?: return 0L
        return ZonedDateTime.now().minus(amount.toLong(), DATE_UNITS.getValue(unit)).toInstant().toEpochMilli()
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        .select(".page-chapter img")
        .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("data-original")) }

    override fun getFilterList(data: JsonElement?) = FilterList(
        Filter.Header("キーワード検索ではフィルターは無視されます"),
        GenreFilter(),
        StatusFilter(),
        SortFilter(),
    )

    companion object {
        private val RELATIVE_DATE_REGEX = Regex("""(\d+)\s*(秒|分|時間|日|週間|月|年)前""")

        private val DATE_UNITS = mapOf(
            "秒" to ChronoUnit.SECONDS,
            "分" to ChronoUnit.MINUTES,
            "時間" to ChronoUnit.HOURS,
            "日" to ChronoUnit.DAYS,
            "週間" to ChronoUnit.WEEKS,
            "月" to ChronoUnit.MONTHS,
            "年" to ChronoUnit.YEARS,
        )
    }
}
