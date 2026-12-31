package eu.kanade.tachiyomi.extension.es.enchiladascan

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
import keiyoushi.utils.parseAs
import okhttp3.HttpUrl

@Source
abstract class EnchiladaScan : KeiSource() {

    // Google Drive answers 403 to browser image requests (Sec-Fetch-Dest: image)
    override val imageFetch = Fetch.NONE

    override val supportsLatest = false

    private var catalog: List<Manga>? = null

    private suspend fun fetchCatalog(): List<Manga> = catalog
        ?: client.get("$baseUrl/catalogo.json", Fetch.XHR).parseAs<Catalog>().items.also { catalog = it }

    // ============================== Popular ==============================

    override suspend fun getPopularMangaList(page: Int): MangasPage {
        val mangaList = fetchCatalog().map { it.toSManga(baseUrl) }
        return MangasPage(mangaList, false)
    }

    // ============================== Latest ===============================

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    // ============================== Search ===============================

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val mangaList = fetchCatalog()
            .filter { it.title.contains(query, ignoreCase = true) }
            .map { it.toSManga(baseUrl) }

        return MangasPage(mangaList, false)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val slug = url.toString().substringAfter("$baseUrl/", "").substringBefore('/')
        return fetchCatalog().map { it.toSManga(baseUrl) }.find { it.url.startsWith("/$slug/") }
    }

    // ============================== Details ==============================

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        val container = document.selectFirst("main.container")!!

        manga.apply {
            title = container.selectFirst(".manga-title")!!.text()
            thumbnailUrl = container.selectFirst(".manga-cover img")!!.attr("abs:src")
            author = container.selectFirst(".manga-meta-list > li:contains(Autor)")?.ownText()
            artist = container.selectFirst(".manga-meta-list > li:contains(Arte)")?.ownText()
            genres = container.selectFirst(".manga-meta-list > li:contains(Género)")?.ownText()?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            status = parseStatus(container.selectFirst(".manga-meta-list > li:contains(Estado)")?.ownText())
            description = container.selectFirst(".manga-sinopsis")?.text()
        }

        val chapterList = document.select("ul#chaptersList > li").map { element ->
            SChapter.create().apply {
                setUrlWithoutDomain(STORED_PATH + element.selectFirst("a")!!.attr("abs:href").removePrefix(baseUrl))
                name = element.selectFirst(".cap-title")!!.text()
            }
        }.reversed()

        return SMangaUpdate(manga, chapterList)
    }

    // ============================= Chapters ==============================

    override fun getChapterUrl(chapter: SChapter) = baseUrl + chapter.url.removePrefix(STORED_PATH)

    // =============================== Pages ===============================

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        // The images folder does not always match the chapter's slug
        val html = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).use { it.body.string() }
        val imagesPath = imagesPathRegex.find(html)!!.groupValues[1]

        return client.get("$baseUrl/$imagesPath", Fetch.XHR)
            .parseAs<List<String>>()
            .mapIndexed { index, imageUrl ->
                Page(index, imageUrl = imageUrl)
            }
    }

    // ============================= Utilities =============================

    private fun parseStatus(text: String?): SManga.Status = when (text?.lowercase()) {
        "en publicación" -> SManga.Status.ONGOING
        "finalizado" -> SManga.Status.COMPLETED
        else -> SManga.Status.UNKNOWN
    }

    private val imagesPathRegex = Regex("""const RAW = \('([^']+)'""")

    companion object {
        // Path of the site's first address, kept in chapter URLs so stored chapters still match
        private const val STORED_PATH = "/enchiladaweb"
    }
}
