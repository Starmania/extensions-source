package eu.kanade.tachiyomi.extension.en.luminaretranslations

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
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.string
import keiyoushi.utils.toJsonElement
import keiyoushi.utils.tryParseDateTime
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@Source
abstract class LuminareTranslations : KeiSource() {

    override suspend fun getPopularMangaList(page: Int): MangasPage = getSearchMangaList(page, "", FilterList(SortFilter(SortFilter.POPULAR)))

    override suspend fun getLatestMangaList(page: Int): MangasPage = getSearchMangaList(page, "", FilterList(SortFilter(SortFilter.LATEST)))

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        // The explore page lists every series at once; the site sorts and filters them in the browser
        val cards = client.get("$baseUrl/series/", Fetch.DOCUMENT).asJsoup()
            .select("#grid a.s-card[data-type=manga]")

        val search = query.trim().lowercase()
        val genres = filters.firstInstanceOrNull<GenreFilter>()?.checked.orEmpty()
        val tags = filters.firstInstanceOrNull<TagFilter>()?.checked.orEmpty()
        val status = filters.firstInstanceOrNull<StatusFilter>()?.selected.orEmpty()

        val matching = cards.filter { card ->
            search in card.attr("data-search") &&
                card.attr("data-genres").split(',').containsAll(genres) &&
                card.attr("data-tags").split(',').containsAll(tags) &&
                (status.isEmpty() || card.attr("data-status") == status)
        }

        val sorted = when (filters.firstInstanceOrNull<SortFilter>()?.state ?: SortFilter.POPULAR) {
            SortFilter.POPULAR -> matching.sortedByDescending { it.attr("data-views").toLong() }
            SortFilter.LATEST -> matching.sortedByDescending { it.attr("data-updated").toLong() }
            SortFilter.RATING -> matching.sortedByDescending { it.attr("data-rating").toDouble() }
            else -> matching.sortedBy { it.attr("data-title") }
        }

        return MangasPage(sorted.map(::cardToManga), hasNextPage = false)
    }

    private fun cardToManga(card: Element) = SManga.create().apply {
        url = card.absUrl("href").toHttpUrl().pathSegments[1]
        title = card.selectFirst(".name")!!.text()
        thumbnailUrl = card.selectFirst(".cover img")?.absUrl("src")
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host || url.pathSegments.firstOrNull() != "series") return null
        val slug = url.pathSegments.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
        val manga = SManga.create().apply { this.url = slug }
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        if (document.facts()["Type"] != "Manga") return null
        return parseDetails(document, manga).apply { initialized = true }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()

        // Chapters not yet in a volume are the newest, but the page lists their group first
        val (volumes, unsorted) = document.select("#vols .volume").partition { it.selectFirst(".vol-tile b") != null }
        val rows = (volumes + unsorted).flatMap { it.select("li[data-id]") }
        // The series page only shows relative dates ("2w"), the REST API has the real ones
        val dates = rows.map { it.attr("data-id") }.chunked(100).flatMap { ids ->
            val url = "$baseUrl/wp-json/wp/v2/chapter".toHttpUrl().newBuilder()
                .addQueryParameter("include", ids.joinToString(","))
                .addQueryParameter("per_page", ids.size.toString())
                .addQueryParameter("_fields", "id,date_gmt")
                .build()
            client.get(url, Fetch.XHR).parseAs<List<ChapterDate>>()
        }.associate { it.id.toString() to it.date }

        val chapterList = rows.map { row ->
            val volume = row.closest(".volume")!!.selectFirst(".vol-tile b")?.text()
            SChapter.create().apply {
                url = row.attr("data-id")
                memo = buildJsonObject { put("seriesSlug", manga.url) }
                name = listOfNotNull(volume?.let { "Vol. $it" }, row.selectFirst(".ttl")!!.text()).joinToString(" ")
                chapterNumber = row.attr("data-text").substringAfterLast(' ').toFloatOrNull() ?: -1f
                dateUpload = dateFormat.tryParseDateTime(dates[url], ZoneOffset.UTC)
            }
        }.reversed()

        return SMangaUpdate(parseDetails(document, manga), chapterList)
    }

    private fun Document.facts() = select(".facts > div").associate { it.selectFirst("dt")!!.text() to it.selectFirst("dd")!!.text() }

    private fun parseDetails(document: Document, manga: SManga) = manga.apply {
        val facts = document.facts()
        title = document.selectFirst(".series-info h1")!!.text()
        thumbnailUrl = document.selectFirst(".series-cover img")?.absUrl("src")
        description = document.selectFirst("#synopsis .text")?.wholeText()?.trim()
        author = facts["Author"]
        artist = facts["Illustrator"]
        genre = document.select(".tag-row .pill-tag").joinToString { it.text() }
        status = when (facts["Status"]?.lowercase()) {
            "ongoing" -> SManga.Status.ONGOING
            "completed" -> SManga.Status.COMPLETED
            "hiatus" -> SManga.Status.ON_HIATUS
            "dropped" -> SManga.Status.CANCELLED
            else -> SManga.Status.UNKNOWN
        }
    }

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/series/${manga.url}/"

    // The site redirects /series/<slug>/<chapter post id> to the chapter's real path
    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl/series/${chapter.memo["seriesSlug"]!!.string}/${chapter.url}"

    override suspend fun getPageList(chapter: SChapter): List<Page> = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        .select("#r-content img[data-src]")
        .mapIndexed { i, img -> Page(i, imageUrl = img.largestImage()) }

    // data-src is often a downscaled copy; the srcset also lists the original
    private fun Element.largestImage(): String = attr("data-srcset").split(',')
        .map { it.trim().split(' ') }
        .filter { it.size == 2 }
        .maxByOrNull { it[1].removeSuffix("w").toIntOrNull() ?: 0 }
        ?.first()
        ?: absUrl("data-src")

    override val supportsFilterFetching get() = true

    override suspend fun fetchFilterData(): JsonElement {
        val filters = client.get("$baseUrl/series/", Fetch.DOCUMENT).asJsoup().selectFirst("aside.filters")!!
        return FilterResponse(
            genres = filters.select("button[data-genre]").map { Filters(it.ownText(), it.attr("data-genre")) },
            tags = filters.select("button[data-tag]").map { Filters(it.attr("data-label"), it.attr("data-tag")) },
            statuses = filters.select("button[data-status]").map { Filters(it.attr("data-label"), it.attr("data-status")) },
        ).toJsonElement()
    }

    override fun getFilterList(data: JsonElement?): FilterList {
        val filterData = data?.parseAs<FilterResponse>() ?: return FilterList(SortFilter())
        return FilterList(
            Filter.Header("Note: Search and active filters are applied together"),
            SortFilter(),
            StatusFilter(filterData.statuses),
            Filter.Separator(),
            GenreFilter(filterData.genres),
            TagFilter(filterData.tags),
        )
    }

    companion object {
        private val dateFormat = DateTimeFormatter.ISO_LOCAL_DATE_TIME
    }
}
