package eu.kanade.tachiyomi.extension.tr.okutoon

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
import keiyoushi.utils.ownTextOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.textOrNull
import keiyoushi.utils.toJsonElement
import keiyoushi.utils.tryParseDate
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Source
abstract class OkuToon : KeiSource() {

    private val apiUrl get() = "$baseUrl/api/v1".toHttpUrl()

    override suspend fun getPopularMangaList(page: Int): MangasPage = getSearchMangaList(page, "", FilterList(SortFilter(), PeriodFilter()))

    override suspend fun getLatestMangaList(page: Int): MangasPage = getSearchMangaList(page, "", FilterList(SortFilter("updated")))

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = apiUrl.newBuilder()
            .addPathSegment("series")
            .addQueryParameter("page", page.toString())
        if (query.isNotBlank()) {
            url.addQueryParameter("q", query.trim())
        }
        filters.filterIsInstance<UrlFilter>().forEach { it.addToUrl(url) }
        val response = client.get(url.build(), Fetch.XHR).parseAs<SeriesListResponse>()
        return MangasPage(response.data.map { it.toSManga() }, response.hasNextPage)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val host = url.host.removePrefix("www.")
        if (host != baseUrl.toHttpUrl().host && host != "okutoon.com") return null
        val slug = url.pathSegments.first().takeIf { it.isNotEmpty() && it != "tur" } ?: return null
        return getSeriesPage(slug).toSManga().apply { initialized = true }
    }

    // The series and chapter API endpoints answer 403 "app_required" outside the site's own app.
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = getSeriesPage(getMangaUrl(manga).toHttpUrl().pathSegments.first())
        return SMangaUpdate(document.toSManga(), document.toSChapterList())
    }

    private suspend fun getSeriesPage(slug: String): Document = client.get("$baseUrl/$slug", Fetch.DOCUMENT).asJsoup()

    private fun Document.toSManga() = SManga.create().apply {
        url = "/" + selectFirst("section.series-detail")!!.attr("data-series-slug")
        title = selectFirst("h1.series-detail-title")!!.text()
        thumbnailUrl = selectFirst(".series-detail-cover img")?.absUrl("src")
        author = credit("Yazar")
        artist = credit("Çizer")
        val rating = selectFirst(".series-stat--rating")
        description = MarkdownDescription.Builder()
            .rating(
                rating?.selectFirst("strong")?.text()?.toDoubleOrNull(),
                max = 5,
                votes = rating?.selectFirst(".series-stat-sub")?.text()?.trim('(', ')')?.toIntOrNull(),
            )
            .info("Yapay zeka çevirisi".takeIf { selectFirst(".series-ai-badge") != null })
            .description(selectFirst(".series-detail-desc-content"))
            .altTitles(selectFirst(".series-detail-alt-title")?.text()?.split(" · ").orEmpty(), label = "Alternatif Adlar")
            .build()
        genre = buildList {
            selectFirst(".series-detail-kicker > span")?.textOrNull()?.let(::add)
            select(".series-detail-genres a").mapTo(this) { it.text() }
        }.joinToString()
        val statusClasses = selectFirst(".series-status")?.classNames().orEmpty()
        status = when {
            "series-status--ongoing" in statusClasses -> SManga.Status.ONGOING
            "series-status--completed" in statusClasses -> SManga.Status.COMPLETED
            "series-status--hiatus" in statusClasses -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        }
    }

    private fun Document.credit(label: String) = select(".series-credit")
        .firstOrNull { it.selectFirst(".series-credit-label")?.text() == label }
        ?.ownTextOrNull()

    private fun Document.toSChapterList(): List<SChapter> {
        val seriesIsAi = selectFirst(".series-ai-badge") != null
        return select(".chapter-list-items .chapter-item").map { element ->
            SChapter.create().apply {
                url = element.selectFirst("a.chapter-item-link")!!.attr("href")
                val title = element.selectFirst(".chapter-title")!!.ownText()
                name = if (seriesIsAi || element.selectFirst(".ai-tag") != null) "$title AI" else title
                chapterNumber = element.attr("data-chapter-number").toFloatOrNull() ?: -1f
                dateUpload = DATE_FORMAT.tryParseDate(element.selectFirst(".chapter-date")?.text(), TIME_ZONE)
            }
        }
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        .select("img.reader-page")
        .mapIndexed { index, img -> Page(index, imageUrl = img.attrOrNull("data-original-src") ?: img.absUrl("src")) }

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement {
        val url = apiUrl.newBuilder().addPathSegment("categories").build()
        return client.get(url, Fetch.XHR).parseAs<CategoriesResponse>().data.toJsonElement()
    }

    override fun getFilterList(data: JsonElement?) = FilterList(
        listOfNotNull(
            SortFilter(),
            PeriodFilter(),
            StatusFilter(),
            TypeFilter(),
            FlagFilter("One-shot", "one_shot"),
            FlagFilter("Doujinshi", "doujinshi"),
            FlagFilter("AI çevirilerini gizle", "hide_ai"),
            Filter.Separator(),
            ChapterCountFilter("En az bölüm", "min_chapters"),
            ChapterCountFilter("En fazla bölüm", "max_chapters"),
            data?.parseAs<List<CategoryDto>>()?.let { categories -> GenreFilter(categories.map { Genre(it.name, it.slug) }) },
        ),
    )
}

private val DATE_FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("tr"))
private val TIME_ZONE = ZoneId.of("Europe/Istanbul")
