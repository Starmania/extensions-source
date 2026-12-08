package eu.kanade.tachiyomi.extension.tr.hayalistic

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
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

@Source
abstract class Hayalistic : KeiSource() {

    private val apiUrl get() = "$baseUrl/api"

    override suspend fun getPopularMangaList(page: Int) = getSeriesList(page) { addQueryParameter("sort", "popular") }

    override suspend fun getLatestMangaList(page: Int) = getSeriesList(page) {}

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList) = getSeriesList(page) { addQueryParameter("search", query) }

    private suspend fun getSeriesList(page: Int, params: HttpUrl.Builder.() -> Unit): MangasPage {
        val url = "$apiUrl/series".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
            .apply(params)
            .build()
        val result = client.get(url, Fetch.XHR).parseAs<SeriesListDto>()
        return MangasPage(
            result.items.filter { !it.isNovel }.map { it.toSManga(baseUrl) },
            result.pagination.page < result.pagination.pages,
        )
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val segments = url.pathSegments
        if (segments.size < 2 || segments[0] !in setOf("series", "manga")) return null
        return getDetails(segments[1]).apply { initialized = true }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val slug = manga.slug
        return SMangaUpdate(
            manga = { if (fetchDetails) getDetails(slug) else manga },
            chapters = { if (fetchChapters) getChapters(slug) else chapters },
        )
    }

    private suspend fun getDetails(slug: String): SManga = client.get("$apiUrl/series/$slug", Fetch.XHR)
        .parseAs<SeriesDetailsDto>().item.toSManga(baseUrl)

    // The series endpoint embeds only the newest 20 chapters; this one pages through all of them, 50 at most per page.
    private suspend fun getChapters(slug: String): List<SChapter> {
        val chapters = mutableListOf<SChapter>()
        var page = 1
        do {
            val url = "$apiUrl/series/$slug/chapters".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("limit", "50")
                .addQueryParameter("order", "desc")
                .build()
            val result = client.get(url, Fetch.XHR).parseAs<ChapterListDto>()
            result.items.mapTo(chapters) { it.toSChapter(slug) }
            page++
        } while (result.hasMore)
        return chapters
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        // Image URLs are presigned for 15 minutes, so a cached response can hand out expired ones.
        val result = client.get("$apiUrl${chapter.url}", Fetch.XHR, CacheControl.FORCE_NETWORK)
            .parseAs<ChapterPagesDto>()
        return result.item.pages.mapIndexed { i, page -> Page(i, imageUrl = page.imageUrl) }
    }

    // Library entries saved by the former WordPress site are "/manga/<slug>/", the same slugs as now.
    private val SManga.slug get() = url.trimEnd('/').substringAfterLast('/')
}
