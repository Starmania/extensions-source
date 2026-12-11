package eu.kanade.tachiyomi.extension.id.kombatch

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
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

@Source
abstract class Kumapoi : KeiSource() {

    private val apiUrl get() = baseUrl.toHttpUrl().newBuilder().addPathSegment("api")

    // The site has no paginated popular listing, only an 8-title sidebar
    override val supportsLatest = false

    override suspend fun getPopularMangaList(page: Int): MangasPage = getSearchMangaList(page, "", FilterList())

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = apiUrl.addPathSegment("latest")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .apply {
                if (query.isNotBlank()) addQueryParameter("q", query.trim())
                filters.filterIsInstance<QueryFilter>().forEach { it.addToUrl(this) }
            }
            .build()
        val result = client.get(url, Fetch.XHR).parseAs<SeriesListDto>()
        return MangasPage(result.items.map { it.toSManga(baseUrl) }, page < result.totalPages)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host) return null
        val segments = url.pathSegments
        if (segments.firstOrNull() !in setOf("manga", "read")) return null
        val slug = segments.getOrNull(1)?.takeIf(String::isNotEmpty) ?: return null
        return fetchSeries(slug).series.toSManga(baseUrl)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val result = fetchSeries(manga.url)
        return SMangaUpdate(
            result.series.toSManga(baseUrl),
            result.chapters.map { it.toSChapter(manga.url) },
        )
    }

    private suspend fun fetchSeries(slug: String): SeriesDetailsDto = client.get(apiUrl.addPathSegment("series").addPathSegment(slug).build(), Fetch.XHR)
        .parseAs<SeriesDetailsDto>()

    override fun getMangaUrl(manga: SManga): String = baseUrl.toHttpUrl().newBuilder()
        .addPathSegment("manga")
        .addPathSegment(manga.url)
        .build()
        .toString()

    // Chapter urls are "<series slug>/<chapter number>", the two keys of the reader api
    override fun getChapterUrl(chapter: SChapter): String {
        val (slug, number) = chapter.url.split("/", limit = 2)
        return baseUrl.toHttpUrl().newBuilder()
            .addPathSegment("read")
            .addPathSegment(slug)
            .addPathSegment("chapter-$number")
            .build()
            .toString()
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val (slug, number) = chapter.url.split("/", limit = 2)
        val url = apiUrl.addPathSegment("read").addPathSegment(slug).addPathSegment(number).build()
        return client.get(url, Fetch.XHR.from(getChapterUrl(chapter))).parseAs<ReaderDto>()
            .chapter.images
            .mapIndexed { index, image -> Page(index, imageUrl = image) }
    }

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement = client.get(apiUrl.addPathSegment("bootstrap").build(), Fetch.XHR)
        .parseAs<BootstrapDto>()
        .genres
        .map { it.name }
        .toJsonElement()

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(
        listOfNotNull(
            TypeFilter(),
            StatusFilter(),
            data?.parseAs<List<String>>()?.let { GenreFilter(it.sorted()) },
        ),
    )

    companion object {
        private const val PAGE_SIZE = 20
    }
}
