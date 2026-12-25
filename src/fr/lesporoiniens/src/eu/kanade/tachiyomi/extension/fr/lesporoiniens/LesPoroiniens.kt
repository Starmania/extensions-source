package eu.kanade.tachiyomi.extension.fr.lesporoiniens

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
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.stringOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

@Source
abstract class LesPoroiniens : KeiSource() {

    override suspend fun getPopularMangaList(page: Int) = fetchWorks(page, sort = "popular").toMangasPage(page)

    override suspend fun getLatestMangaList(page: Int) = fetchWorks(page, sort = "latest").toMangasPage(page)

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList) = fetchWorks(
        page,
        sort = filters.firstInstanceOrNull<SortFilter>()?.selected,
        query = query.trim(),
        category = filters.firstInstanceOrNull<CategoryFilter>()?.selected,
        status = filters.firstInstanceOrNull<StatusFilter>()?.selected,
        tags = filters.firstInstanceOrNull<TagFilter>()?.selected,
    ).toMangasPage(page)

    private suspend fun fetchWorks(
        page: Int,
        sort: String?,
        query: String? = null,
        category: String? = null,
        status: String? = null,
        tags: String? = null,
    ): WorksDto {
        val url = "$API_URL/works".toHttpUrl().newBuilder()
            .addQueryParameter("type", "manga")
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", PAGE_SIZE.toString())
            .apply {
                sort?.let { addQueryParameter("sort", it) }
                query?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("q", it) }
                category?.let { addQueryParameter("category", it) }
                status?.let { addQueryParameter("status", it) }
                tags?.let { addQueryParameter("tags", it) }
            }
            .build()
        return client.get(url, Fetch.XHR).parseAs<WorksDto>()
    }

    private fun WorksDto.toMangasPage(page: Int) = MangasPage(items.map { it.toSManga() }, page * PAGE_SIZE < total)

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host || url.pathSegments[0] != "oeuvres") return null
        val slug = url.pathSegments.getOrNull(1)?.ifEmpty { null } ?: return null
        return fetchWork(slug).takeIf { it.type == "manga" }?.toSManga()
    }

    override fun getMangaUrl(manga: SManga) = manga.memo.slug()?.let { "$baseUrl/oeuvres/$it" } ?: super.getMangaUrl(manga)

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val slug = manga.memo.slug() ?: findSlug(manga.url)
        return SMangaUpdate(
            manga = { if (fetchDetails) fetchWork(slug).toSManga() else manga },
            chapters = { if (fetchChapters) fetchChapters(manga.url, slug) else chapters },
        )
    }

    private suspend fun fetchWork(slug: String) = client.get("$API_URL/works/$slug", Fetch.XHR).parseAs<WorkDetailsDto>()

    private suspend fun fetchChapters(mangaUrl: String, slug: String) = client.get("$API_URL/works/$slug/chapters?order=desc", Fetch.XHR).parseAs<ChaptersDto>()
        .groups.flatMap { it.toSChapters(mangaUrl, slug) }

    override fun getChapterUrl(chapter: SChapter) = chapter.memo.slug()?.let { "$baseUrl/oeuvres/$it/chapitre/${chapter.number()}" }
        ?: super.getChapterUrl(chapter)

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val slug = chapter.memo.slug() ?: findSlug(chapter.url.substringBeforeLast("/"))
        return client.get("$API_URL/works/$slug/chapters/${chapter.number()}", Fetch.XHR).parseAs<PagesDto>()
            .pages.mapIndexed { index, url -> Page(index, imageUrl = url) }
    }

    private fun SChapter.number() = url.substringAfterLast("/")

    private fun JsonObject.slug() = this[MEMO_SLUG]?.stringOrNull

    /** Entries stored before the site's 2026 rewrite don't have its slug */
    private suspend fun findSlug(mangaUrl: String): String {
        var page = 1
        do {
            val works = fetchWorks(page, sort = "title")
            works.items.firstOrNull { it.legacyUrl == mangaUrl }?.let { return it.slug }
        } while (page++ * PAGE_SIZE < works.total)
        throw Exception("Cette série n'est plus sur le site, ou y a changé de titre")
    }

    override val supportsRelatedMangas get() = true

    override suspend fun getRelatedMangaList(manga: SManga): List<SManga> {
        val slug = manga.memo.slug() ?: findSlug(manga.url)
        return client.get("$API_URL/works/$slug/similar?limit=12", Fetch.XHR).parseAs<List<WorkDto>>().map { it.toSManga() }
    }

    override val supportsFilterFetching get() = true

    override suspend fun fetchFilterData() = client.get("$API_URL/tags", Fetch.XHR).parseAs<JsonElement>()

    override fun getFilterList(data: JsonElement?): FilterList {
        val tags = data?.parseAs<List<TagDto>>()?.map { it.name }
        return FilterList(
            SortFilter(),
            CategoryFilter(),
            StatusFilter(),
            if (tags != null) TagFilter(tags) else Filter.Header("Appuyez sur « Réinitialiser » pour charger les tags"),
        )
    }

    companion object {
        private const val API_URL = "https://api.lesporoiniens.org"
        private const val PAGE_SIZE = 48
    }
}
