package eu.kanade.tachiyomi.extension.ja.rawkuma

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
import keiyoushi.utils.firstInstance
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

@Source
abstract class Rawkuma : KeiSource() {

    private val apiUrl get() = "$baseUrl/api/v1"

    override suspend fun getPopularMangaList(page: Int) = getSearchMangaList(page, "", FilterList(SortFilter()))

    override suspend fun getLatestMangaList(page: Int) = getSeriesList(page, "updated", "desc", "", FilterList())

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host || url.pathSegments.firstOrNull() != "series") return null
        val slug = url.pathSegments.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return null
        return getMangaDetails(slug).apply { initialized = true }
    }

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val sort = filters.firstInstance<SortFilter>()
        return getSeriesList(page, sort.sort, sort.order, query, filters)
    }

    private suspend fun getSeriesList(page: Int, sort: String, order: String, query: String, filters: FilterList): MangasPage {
        val url = "$apiUrl/series".toHttpUrl().newBuilder().apply {
            query.trim().takeIf { it.isNotEmpty() }?.let { addQueryParameter("q", it) }
            filters.firstInstanceOrNull<GenreFilter>()?.selected?.let { addQueryParameter("genre", it) }
            filters.firstInstanceOrNull<TypeFilter>()?.selected?.let { addQueryParameter("type", it) }
            filters.firstInstanceOrNull<StatusFilter>()?.selected?.let { addQueryParameter("status", it) }
            addQueryParameter("sort", sort)
            addQueryParameter("order", order)
            addQueryParameter("page", page.toString())
            addQueryParameter("limit", "24")
        }.build()

        val result = client.get(url, Fetch.XHR).parseAs<PagedDto<SeriesCardDto>>()
        return MangasPage(result.data.map { it.toSManga() }, result.hasNextPage)
    }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/series/${manga.slug()}"

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val slug = manga.slug()
        return SMangaUpdate(
            manga = { if (fetchDetails) getMangaDetails(slug) else manga },
            chapters = { if (fetchChapters) getChapterList(slug) else chapters },
        )
    }

    private suspend fun getMangaDetails(slug: String): SManga = client.get("$apiUrl/series/$slug", Fetch.XHR)
        .parseAs<DataDto<SeriesDto>>().data.toSManga()

    private suspend fun getChapterList(slug: String): List<SChapter> {
        val chapters = mutableListOf<SChapter>()
        var page = 1
        do {
            val result = client.get("$apiUrl/series/$slug/chapters?limit=200&page=$page", Fetch.XHR)
                .parseAs<PagedDto<ChapterDto>>()
            result.data.mapTo(chapters) { it.toSChapter(slug) }
            page++
        } while (result.hasNextPage)
        return chapters
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val (slug, number) = "$baseUrl${chapter.url}".toHttpUrl().pathSegments.let { it[1] to it[3] }
        return client.get("$apiUrl/series/$slug/chapters/$number", Fetch.XHR)
            .parseAs<DataDto<ChapterPagesDto>>().data.images
            .sortedBy { it.imageIndex }
            .mapIndexed { i, image -> Page(i, imageUrl = image.url) }
    }

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement = client.get("$apiUrl/genres", Fetch.XHR)
        .parseAs<DataDto<List<GenreDto>>>().data.toJsonElement()

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(
        listOfNotNull(
            SortFilter(),
            TypeFilter(),
            StatusFilter(),
            data?.let { GenreFilter(it.parseAs<List<GenreDto>>()) },
        ),
    )

    private fun SManga.slug() = if (url.startsWith("{")) {
        url.parseAs<MangaUrl>().slug
    } else {
        // entries stored before the WordPress theme switched to JSON urls: "/manga/<slug>/"
        "$baseUrl$url".toHttpUrl().pathSegments[1]
    }
}
