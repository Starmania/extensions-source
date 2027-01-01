package eu.kanade.tachiyomi.extension.pt.fleurblanche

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
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.stringOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

@Source
abstract class FleurBlanche : KeiSource() {
    // The API allows 120 requests per minute
    override fun OkHttpClient.Builder.configureClient() = rateLimit(2) { it.encodedPath.startsWith("/api/") }

    override suspend fun getPopularMangaList(page: Int): MangasPage = getWorks(page, order = "populares")

    override suspend fun getLatestMangaList(page: Int): MangasPage = getWorks(page, order = "recentes")

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage = getWorks(
        page = page,
        order = filters.firstInstanceOrNull<OrderFilter>()?.selected ?: "populares",
        query = query,
        type = filters.firstInstanceOrNull<TypeFilter>()?.selected.orEmpty(),
        status = filters.firstInstanceOrNull<StatusFilter>()?.selected.orEmpty(),
        genres = filters.firstInstanceOrNull<GenreFilter>()?.selected.orEmpty(),
    )

    private suspend fun getWorks(
        page: Int,
        order: String,
        query: String = "",
        type: String = "",
        status: String = "",
        genres: String = "",
    ): MangasPage {
        val url = "$baseUrl/api/works".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("genero", genres)
            .addQueryParameter("tipo", type)
            .addQueryParameter("status", status)
            .addQueryParameter("ordem", order)
            .addQueryParameter("pagina", page.toString())
            .addQueryParameter("limite", "24")
            .build()
        return client.get(url, Fetch.XHR).parseAs<WorksDto>().toMangasPage()
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host || url.pathSegments[0] != "manga") return null
        val slug = url.pathSegments.getOrNull(1)?.takeIf(String::isNotEmpty) ?: return null
        return getWork(slug).toSManga()
    }

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/manga/${manga.slug}"

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val work = getWork(manga.slug)
        return SMangaUpdate(
            manga = work.toSManga().apply {
                url = manga.url
                memo = manga.memo
            },
            chapters = work.toSChapters(),
        )
    }

    private suspend fun getWork(slug: String): WorkDto = client.get("$baseUrl/api/works/$slug", Fetch.XHR).parseAs()

    // Entries saved when the site ran Madara have the WordPress post ID as URL and the path in the memo
    private val SManga.slug: String
        get() = (memo["path"]?.stringOrNull ?: url).pathSlug()

    private val SChapter.mangaSlug: String
        get() = memo["mangaPath"]?.stringOrNull?.pathSlug() ?: error("Atualize a lista de capítulos.")

    private fun String.pathSlug() = trimEnd('/').substringAfterLast('/')

    override fun getChapterUrl(chapter: SChapter): String = "$baseUrl/manga/${chapter.mangaSlug}/${chapter.url}"

    override suspend fun getPageList(chapter: SChapter): List<Page> = client
        .get("$baseUrl/api/works/${chapter.mangaSlug}/chapters/${chapter.url}", Fetch.XHR)
        .parseAs<ChapterPagesDto>()
        .toPages()

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement = client.get("$baseUrl/api/genres", Fetch.XHR).parseAs()

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(
        listOfNotNull(
            OrderFilter(),
            TypeFilter(),
            StatusFilter(),
            data?.parseAs<List<GenreDto>>()?.let(::GenreFilter),
        ),
    )
}
