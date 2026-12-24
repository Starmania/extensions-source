package eu.kanade.tachiyomi.extension.fr.lesporoiniens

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
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.text.Normalizer

@Source
abstract class LesPoroiniens : KeiSource() {

    private val apiUrl = "https://api.lesporoiniens.org"

    override suspend fun getPopularMangaList(page: Int): MangasPage = fetchWorks(page, "popular")

    override suspend fun getLatestMangaList(page: Int): MangasPage = fetchWorks(page, "latest")

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage = fetchWorks(page, "popular", query.trim())

    private suspend fun fetchWorks(page: Int, sort: String, query: String = ""): MangasPage {
        val url = apiUrl.toHttpUrl().newBuilder()
            .addPathSegment("works")
            .addQueryParameter("type", "manga")
            .addQueryParameter("sort", sort)
            .addQueryParameter("page", page.toString())
            .apply { if (query.isNotEmpty()) addQueryParameter("q", query) }
            .build()
        val works = client.get(url, Fetch.XHR).parseAs<WorksPage>()
        return MangasPage(works.items.map { it.toSManga() }, works.hasNextPage)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host) return null
        val segments = url.pathSegments
        if (segments.size < 2 || segments[0] != "oeuvres") return null
        return fetchWork(segments[1]).toDetailedSManga()
    }

    override fun getMangaUrl(manga: SManga): String = "$baseUrl/oeuvres/${manga.url.removePrefix("/")}"

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val slug = resolveSlug(manga.url)
        return SMangaUpdate(
            manga = { fetchWork(slug).toDetailedSManga() },
            chapters = {
                client.get("$apiUrl/works/$slug/chapters", Fetch.XHR).parseAs<ChaptersResponse>()
                    .groups.flatMap { it.toSChapters(slug) }
            },
        )
    }

    private suspend fun fetchWork(slug: String): WorkDto = client.get("$apiUrl/works/$slug", Fetch.XHR).parseAs<WorkDto>()

    override fun getChapterUrl(chapter: SChapter): String {
        val (slug, number) = chapter.url.removePrefix("/").split('/', limit = 2)
        return "$baseUrl/oeuvres/$slug/chapitre/$number"
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val legacySlug = chapter.url.substringBeforeLast('/')
        val number = chapter.url.substringAfterLast('/')
        val chapterData = client.get("$apiUrl/works/${resolveSlug(legacySlug)}/chapters/$number", Fetch.XHR)
            .parseAs<ChapterPagesDto>()
        return chapterData.pages.mapIndexed { index, imageUrl -> Page(index, imageUrl = imageUrl) }
    }

    // Before the site's rewrite, entries were stored as "/" + the title slugified with dashes
    // ("/jour-apres-jour"); the API knows works by its own slug ("jour_apres_jour"), so old library
    // entries are matched on the letters and digits of their title.
    private suspend fun resolveSlug(url: String): String {
        if (!url.startsWith("/")) return url
        val wanted = url.alphanumeric()
        var page = 1
        while (true) {
            val works = client.get("$apiUrl/works?type=manga&sort=title&page=$page", Fetch.XHR).parseAs<WorksPage>()
            works.items.firstOrNull { it.title.alphanumeric() == wanted }?.let { return it.slug }
            if (!works.hasNextPage) throw Exception("Série introuvable : migrez-la vers cette même source")
            page++
        }
    }

    private fun String.alphanumeric(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).filter { it in 'a'..'z' || it in '0'..'9' }
}
