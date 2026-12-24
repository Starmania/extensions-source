package eu.kanade.tachiyomi.extension.id.izanamiscans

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
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.jsoup.nodes.Element

@Source
abstract class Asmori : KeiSource() {
    override fun OkHttpClient.Builder.configureClient() = rateLimit(3)

    override suspend fun getPopularMangaList(page: Int): MangasPage = getMangaList(page, listUrl().addQueryParameter("browse_sort", "popular"))

    override suspend fun getLatestMangaList(page: Int): MangasPage = getMangaList(page, listUrl().addQueryParameter("browse_sort", "latest_update"))

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = listUrl().apply {
            if (query.isNotBlank()) addQueryParameter("browse_search", query)
            filters.filterIsInstance<UrlFilter>().forEach { it.addToUrl(this) }
        }
        return getMangaList(page, url)
    }

    private fun listUrl(): HttpUrl.Builder = "$baseUrl/komik/".toHttpUrl().newBuilder()

    private suspend fun getMangaList(page: Int, url: HttpUrl.Builder): MangasPage {
        url.addQueryParameter("browse_page", page.toString())
        val document = client.get(url.build(), Fetch.DOCUMENT).asJsoup()
        val mangas = document.select("article.series-card").map(::mangaFromCard)
        return MangasPage(mangas, document.selectFirst("a.next.page-numbers") != null)
    }

    private fun mangaFromCard(element: Element): SManga {
        val link = element.selectFirst("a")!!
        return SManga(
            url = link.absUrl("href").toHttpUrl().pathSegments[1],
            title = element.selectFirst(".card-title")!!.text(),
            thumbnailUrl = element.selectFirst(".cover-wrap img")?.absUrl("src"),
        )
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host) return null
        val segments = url.pathSegments
        if (segments.size < 2 || segments[0] != "komik" || segments[1].isEmpty()) return null
        return getMangaUpdate(SManga(url = segments[1], title = ""), emptyList(), fetchDetails = true, fetchChapters = false).manga()
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        val format = document.selectFirst(".series-type-badge")?.text()
        val details = SManga(
            url = manga.url,
            title = document.selectFirst("h1.series-detail-title")!!.text(),
            altTitles = document.selectFirst(".series-alternative-title")?.text()?.split(", ").orEmpty(),
            thumbnailUrl = document.selectFirst(".series-detail-poster img")?.absUrl("src"),
            author = document.selectFirst(".series-author-fact strong")?.text(),
            status = parseStatus(document.selectFirst(".series-status-badge")?.text()),
            originalLanguage = when (format?.lowercase()) {
                "manga" -> "ja"
                "manhwa" -> "ko"
                "manhua" -> "zh"
                else -> null
            },
            rating = SManga.Rating.of(
                document.selectFirst(".series-mobile-score")?.text()?.removePrefix("★")?.trim()?.toDoubleOrNull(),
                10,
            ),
            description = MarkdownDescription.Builder()
                .description(document.selectFirst("#seriesSynopsis"))
                .build(),
            genres = listOfNotNull(format) + document.select(".series-genre-list a").map { it.text() },
        )
        val chapterList = document.select("#seriesChapterList a.series-chapter-row").map { row ->
            SChapter(
                url = row.absUrl("href").toHttpUrl().pathSegments[1],
                name = row.selectFirst(".series-chapter-name strong")!!.text(),
                dateUpload = row.attr("data-date").toLongOrNull()?.times(1000) ?: 0L,
            )
        }
        return SMangaUpdate(manga = details, chapters = chapterList)
    }

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/komik/${manga.url}/"

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl/baca/${chapter.url}/"

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val document = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        return document.select("#comic-reader-content img[data-reader-src]").mapIndexed { index, img ->
            Page(index, imageUrl = img.absUrl("data-reader-src"))
        }
    }

    override val supportsFilterFetching: Boolean get() = true

    override suspend fun fetchFilterData(): JsonElement {
        val document = client.get("$baseUrl/komik/", Fetch.DOCUMENT).asJsoup()
        return document.select("label.browse-genre-option:has(input[name=browse_genres[]])")
            .associate { it.selectFirst("span")!!.text() to it.selectFirst("input")!!.attr("value") }
            .toJsonElement()
    }

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(
        buildList {
            add(SortFilter())
            add(StatusFilter())
            add(FormatFilter())
            add(TypeFilter())
            data?.parseAs<Map<String, String>>()?.let { add(GenreFilter(it.toList())) }
        },
    )

    private fun parseStatus(status: String?): SManga.Status = when (status?.lowercase()) {
        "ongoing" -> SManga.Status.ONGOING
        "completed" -> SManga.Status.COMPLETED
        "hiatus" -> SManga.Status.ON_HIATUS
        "cancelled" -> SManga.Status.DROPPED
        else -> SManga.Status.UNKNOWN
    }
}
