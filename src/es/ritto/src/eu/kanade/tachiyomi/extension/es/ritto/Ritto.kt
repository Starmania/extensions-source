package eu.kanade.tachiyomi.extension.es.ritto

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
import keiyoushi.source.model.getUrlWithoutDomain
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.extractNextJs
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Response
import org.jsoup.nodes.Document

@Source
abstract class Ritto : KeiSource() {

    override suspend fun getPopularMangaList(page: Int) = getCatalog(page) { addQueryParameter("orden", "vistas") }

    override suspend fun getLatestMangaList(page: Int) = getCatalog(page) { addQueryParameter("orden", "reciente") }

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList) = getCatalog(page) {
        if (query.isNotBlank()) addQueryParameter("busqueda", query.trim())
        filters.filterIsInstance<UrlFilter>().forEach { it.addToUrl(this) }
    }

    private suspend fun getCatalog(page: Int, parameters: HttpUrl.Builder.() -> Unit): MangasPage {
        val url = "$baseUrl/catalogo".toHttpUrl().newBuilder()
            .apply(parameters)
            .addQueryParameter("pagina", page.toString())
            .build()
        val catalog = client.get(url, Fetch.DOCUMENT).asJsoup().extractNextJs<CatalogDto>()!!
        // "pagina" is how many batches of works to show, so page N repeats the N - 1 before it
        val works = catalog.obras.drop((page - 1) * catalog.porTanda)
        return MangasPage(works.toSMangas(), catalog.obras.size < catalog.total)
    }

    // Author pages keep the older design's cards; the first label is the work's type
    private fun Document.authorWorkCards() = select("div.ot")
        .filterNot { card -> card.selectFirst(".ot__etq .etiqueta")?.text() == NOVEL }
        .map { card ->
            val link = card.selectFirst("a.ot__titulo")!!
            SManga(
                url = getUrlWithoutDomain(link.absUrl("href")),
                title = link.text(),
                thumbnailUrl = card.selectFirst("img")?.absUrl("src"),
            )
        }

    override suspend fun getMangasByUrl(url: HttpUrl, page: Int): MangasPage {
        if (url.host.removePrefix("www.") != baseUrl.toHttpUrl().host) return MangasPage(emptyList(), false)
        return when (url.pathSegments.first()) {
            "catalogo" -> getCatalog(page) {
                url.queryParameterNames.filter { it != "pagina" && it != "vista" }.forEach { name ->
                    url.queryParameterValues(name).forEach { addQueryParameter(name, it) }
                }
            }

            // Author and scan pages list all their works at once
            "autor" -> MangasPage(client.get(url, Fetch.DOCUMENT).asDocument().authorWorkCards(), false)

            "scan" -> MangasPage(client.get(url, Fetch.DOCUMENT).asJsoup().extractNextJs<ScanWorksDto>()!!.obras.toSMangas(), false)

            else -> super.getMangasByUrl(url, page)
        }
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val segments = url.pathSegments
        if (segments.size < 2 || segments[0] != "obra") return null
        val mangaUrl = "/obra/${segments[1]}"
        val document = client.get(baseUrl + mangaUrl, Fetch.DOCUMENT).asDocument()
        // A missing work answers 200 with an "Obra no encontrada" page
        if (document.selectFirst("h1#h1") == null || document.type() == NOVEL) return null
        return document.toSMangaDetails().apply {
            this.url = mangaUrl
            initialized = true
        }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asDocument()
        return SMangaUpdate(
            manga = document.toSMangaDetails(),
            chapters = document.extractNextJs<ChapterListDto>()!!
                .filas.flatMap { it.toSChapters() },
        )
    }

    private fun Document.toSMangaDetails(): SManga {
        val info = info()
        val type = type()
        return SManga(
            url = "",
            title = selectFirst("h1#h1")!!.text(),
            thumbnailUrl = selectFirst(".v-fi-d img.v-cov")?.absUrl("src"),
            author = info["Autor"],
            artist = info["Arte"],
            genres = listOfNotNull(type) + select(".v-fi-g a.v-tag").map { it.text() },
            status = when (info["Estado"]) {
                "En emisión" -> SManga.Status.ONGOING
                "Finalizado" -> SManga.Status.COMPLETED
                "Pausado" -> SManga.Status.ON_HIATUS
                "Cancelado" -> SManga.Status.CANCELLED
                else -> SManga.Status.UNKNOWN
            },
            description = MarkdownDescription.Builder()
                .rating(definitions(".v-fi-c")["nota media"]?.replace(',', '.')?.toDouble())
                .info(type, info["Publicada"])
                .description(selectFirst(".v-sino"))
                .field("Scan", select(".v-fi-sc .v-scans strong").map { it.text() })
                .altTitles(listOfNotNull(selectFirst(".v-fi-aut > .v-solo-e")?.text()?.removeSuffix("·")?.trim()?.ifEmpty { null }))
                .links(select(".v-fi-x a").mapNotNull { link -> link.selectFirst(".v-corta")?.let { it.text() to link.absUrl("href") } })
                .build(),
        )
    }

    override val supportsRelatedMangas = true

    override suspend fun getRelatedMangaList(manga: SManga): List<SManga> = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asDocument()
        .select(".v-sec-b a.v-obra")
        .filterNot { it.selectFirst(".v-sub")?.text()?.substringBefore(" ·") == NOVEL }
        .map { link ->
            SManga(
                url = getUrlWithoutDomain(link.absUrl("href")),
                title = link.selectFirst(".v-obra-t")!!.text(),
                thumbnailUrl = link.selectFirst("img")?.absUrl("src"),
            )
        }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val document = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()
        // Chapters a scan reserved for users with an account or for its followers
        if (document.selectFirst(".v-lec-puerta") != null) return emptyList()
        return document.extractNextJs<ReaderDto>()!!
            .servidores.first().paginas
            .mapIndexed { i, url -> Page(i, imageUrl = url) }
    }

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement = client.get("$baseUrl/catalogo", Fetch.DOCUMENT).asJsoup()
        .extractNextJs<FilterDataDto>()!!
        .toJsonElement()

    override fun getFilterList(data: JsonElement?) = getFilters(data?.parseAs<FilterDataDto>())

    // The "Ficha" card (Autor, Arte, Publicada, Estado, ...) and the metrics (nota media, lecturas, favoritos, ...)
    private fun Document.definitions(selector: String) = select("$selector > div").mapNotNull { row ->
        val term = row.selectFirst("dt") ?: return@mapNotNull null
        val definition = row.selectFirst("dd") ?: return@mapNotNull null
        term.text() to definition.text()
    }.toMap()

    private fun Document.info() = definitions(".v-fi-f dl")

    // The line above the title: "Manga · En emisión · 2006"
    private fun Document.type() = selectFirst(".v-fi-t > p")?.text()?.substringBefore(" ·")

    // Next.js streams late parts of the page as hidden chunks that client JS moves into <template> placeholders
    private fun Response.asDocument(): Document = asJsoup().apply {
        select("div[hidden][id^=S:]").forEach { chunk ->
            val placeholder = getElementById("P:${chunk.id().removePrefix("S:")}") ?: return@forEach
            placeholder.parent()!!.insertChildren(placeholder.siblingIndex(), chunk.childNodes())
            placeholder.remove()
            chunk.remove()
        }
    }

    companion object {
        // Text novels, listed with the comics on the site
        private const val NOVEL = "Novela"
    }
}
