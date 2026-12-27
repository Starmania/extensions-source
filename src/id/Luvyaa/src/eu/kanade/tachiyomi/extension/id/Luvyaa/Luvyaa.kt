@file:Suppress("ktlint:standard:package-name")

package eu.kanade.tachiyomi.extension.id.Luvyaa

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
import keiyoushi.utils.comicTypeLanguage
import keiyoushi.utils.escapeMarkdown
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.parseAs
import keiyoushi.utils.textOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document

@Source
abstract class Luvyaa : KeiSource() {

    override fun OkHttpClient.Builder.configureClient() = addInterceptor(ScrambleInterceptor())

    // luvyaa.co redirects to the current domain, which answers the lookup with a Cloudflare challenge
    override suspend fun fetchBaseUrls(client: OkHttpClient): List<String> {
        val hub = HUB_URL.toHttpUrl()
        val current = client.newBuilder().followRedirects(false).build()
            .get(hub, Fetch.DOCUMENT, ensureSuccess = false)
            .use { it.header("Location")!!.toHttpUrl() }
        return if (current.topPrivateDomain() == hub.topPrivateDomain()) listOf(current.toString()) else emptyList()
    }

    override suspend fun getPopularMangaList(page: Int) = getCatalog(page, FilterList(SortFilter("popular")))

    override suspend fun getLatestMangaList(page: Int) = getCatalog(page, FilterList(SortFilter("latest")))

    // The catalog ignores a query, and the search page takes no filters
    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        if (query.isBlank()) return getCatalog(page, filters)
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment("cari")
            .addQueryParameter("q", query.trim())
            .apply { if (page > 1) addQueryParameter("page", page.toString()) }
            .build()
        return parseMangaList(url)
    }

    private suspend fun getCatalog(page: Int, filters: FilterList): MangasPage {
        val url = baseUrl.toHttpUrl().newBuilder().apply {
            addPathSegment("komik")
            filters.firstInstanceOrNull<SortFilter>()?.let { addQueryParameter("sort", it.value) }
            filters.firstInstanceOrNull<StatusFilter>()?.value?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("status", it) }
            filters.firstInstanceOrNull<TypeFilter>()?.value?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("type", it) }
            filters.firstInstanceOrNull<GenreFilter>()?.state?.filter { it.state }?.forEach { addQueryParameter("genres", it.value) }
            if (page > 1) addQueryParameter("page", page.toString())
        }.build()
        return parseMangaList(url)
    }

    private suspend fun parseMangaList(url: HttpUrl): MangasPage {
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        val mangas = document.select("article.catalog-grid-item").map { card ->
            val link = card.selectFirst("h3 a")!!
            SManga(
                url = link.absUrl("href").toHttpUrl().pathSegments.last(),
                title = link.text(),
                thumbnailUrl = card.selectFirst("img")?.absUrl("src"),
            )
        }
        val hasNextPage = document.selectFirst("nav[aria-label=Navigasi halaman] > a:last-child") != null
        return MangasPage(mangas, hasNextPage)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.topPrivateDomain() != baseUrl.toHttpUrl().topPrivateDomain()) return null
        val segments = url.pathSegments
        if (segments.size != 2 || segments[0] != "komik") return null
        return getMangaDetails(segments[1]).apply { initialized = true }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ) = SMangaUpdate(
        manga = { if (fetchDetails) getMangaDetails(manga.url) else manga },
        chapters = { if (fetchChapters) getChapterList(manga.url) else chapters },
    )

    private suspend fun getMangaDetails(id: String): SManga {
        val document = client.get("$baseUrl/komik/$id", Fetch.DOCUMENT).asJsoup()
        return document.toSManga(id)
    }

    private fun Document.toSManga(id: String): SManga {
        val hero = selectFirst("main > section")!!
        val title = hero.selectFirst("h1")!!
        val info = select("dl > div").associate { it.selectFirst("dt")!!.text() to it.selectFirst("dd")!! }
        val type = info["Tipe"]?.text()?.substringBefore(" ")
        return SManga(
            url = id,
            title = title.text(),
            altTitles = title.nextElementSibling()?.text()?.split(" / ").orEmpty(),
            thumbnailUrl = hero.selectFirst("img[fetchpriority=high]")?.absUrl("src"),
            author = info["Penulis"]?.textOrNull(),
            artist = info["Ilustrator"]?.textOrNull(),
            status = when (info["Status"]?.text()?.lowercase()) {
                "ongoing" -> SManga.Status.ONGOING
                "tamat", "completed" -> SManga.Status.COMPLETED
                "hiatus" -> SManga.Status.ON_HIATUS
                "dibatalkan", "cancelled" -> SManga.Status.CANCELLED
                else -> SManga.Status.UNKNOWN
            },
            originalLanguage = comicTypeLanguage(type),
            contentRating = if (hero.select("span").any { it.ownText() == "18+" }) SManga.ContentRating.Adults else null,
            description = selectFirst("#comic-synopsis-text")?.text()?.escapeMarkdown(),
            genres = listOfNotNull(type) + hero.select("a[href^=/genre/]").map { it.text() },
            extraInfo = listOf(SManga.ExtraInfo("Tahun Rilis", info["Tahun Rilis"]?.text())),
        )
    }

    private suspend fun getChapterList(id: String): List<SChapter> {
        val chapters = mutableListOf<SChapter>()
        var page = 1
        do {
            val url = "$baseUrl/api/v1/comics".toHttpUrl().newBuilder()
                .addPathSegment(id)
                .addPathSegment("chapters")
                .addQueryParameter("page", page++.toString())
                .addQueryParameter("limit", "100")
                .addQueryParameter("order", "desc")
                .build()
            val result = client.get(url, Fetch.XHR.from("$baseUrl/komik/$id")).parseAs<ResultDto<ChapterListDto>>().data
            result.items.mapTo(chapters) { it.toSChapter() }
        } while (result.hasMore)
        return chapters
    }

    override fun getMangaUrl(manga: SManga) = "$baseUrl/komik/${manga.url}"

    override fun getChapterUrl(chapter: SChapter) = "$baseUrl/baca/${chapter.url}"

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val url = "$baseUrl/api/v1/chapters/${chapter.url}/images"
        val result = client.get(url, readerHeaders, Fetch.XHR.from(getChapterUrl(chapter)), ensureSuccess = false)
            .parseAs<ReaderResultDto>()
        result.error?.let { error ->
            if (error.code == "LOCKED_CHAPTER") return emptyList()
            throw Exception(error.message)
        }
        return result.data!!.images
            .sortedBy { it.pageNumber }
            .mapIndexed { i, image -> Page(i, imageUrl = baseUrl.toHttpUrl().resolve(image.url)!!.toString()) }
    }

    // The reader reports whether it runs under automation; 0 is a normal browser
    private val readerHeaders get() = headers.newBuilder().set("x-view-ctx", "0").build()

    override fun getFilterList(data: JsonElement?) = FilterList(
        Filter.Header("Filter diabaikan saat mencari dengan kata kunci"),
        SortFilter("popular"),
        StatusFilter(),
        TypeFilter(),
        GenreFilter(),
    )

    companion object {
        private const val HUB_URL = "https://luvyaa.co/"
    }
}
