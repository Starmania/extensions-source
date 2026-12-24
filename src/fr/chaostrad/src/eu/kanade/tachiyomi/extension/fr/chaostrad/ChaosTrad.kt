package eu.kanade.tachiyomi.extension.fr.chaostrad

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
import keiyoushi.utils.escapeMarkdown
import keiyoushi.utils.tryParseDate
import okhttp3.HttpUrl
import java.time.format.DateTimeFormatter

private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

@Source
abstract class ChaosTrad : KeiSource() {

    override val supportsLatest = false

    // The whole catalogue is one page, grouped into series rows.
    private suspend fun parseCatalog(): List<SManga> {
        val document = client.get("$baseUrl/comics", Fetch.DOCUMENT).asJsoup()
        return document.select("div.series-row").mapNotNull { row ->
            val listUrl = row.selectFirst("a.btn-pill--series")?.attr("href") ?: return@mapNotNull null
            SManga(
                url = seriesPath(listUrl),
                title = row.selectFirst("h3.series-title")!!.text(),
                thumbnailUrl = row.select("img.chapter-thumb__image").lastOrNull()?.absUrl("src"),
            )
        }
    }

    override suspend fun getPopularMangaList(page: Int): MangasPage = MangasPage(parseCatalog(), false)

    override suspend fun getLatestMangaList(page: Int): MangasPage = throw UnsupportedOperationException()

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val trimmedQuery = query.trim()
        val all = parseCatalog()
        val results = if (trimmedQuery.isBlank()) all else all.filter { it.title.contains(trimmedQuery, ignoreCase = true) }
        return MangasPage(results, false)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val segments = url.pathSegments
        if (segments.getOrNull(0) != "comics") return null
        val slug = segments.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
        val manga = SManga(url = "/comics/$slug", title = "")
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        manga.title = document.selectFirst("h1.sl-hero__title")?.text() ?: return null
        return manga
    }

    // Stored as /comics/<slug>, the form earlier versions saved; the chapter list lives at /comics/<slug>/liste,
    // while /comics/<slug> alone redirects to the reader for single-chapter series.
    override fun getMangaUrl(manga: SManga): String = "$baseUrl${manga.url}/liste"

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        val cards = document.select("a.sl-card")

        manga.title = document.selectFirst("h1.sl-hero__title")!!.text()
        manga.description = document.selectFirst("p.sl-hero__desc")?.text()?.ifBlank { null }?.escapeMarkdown()
        manga.thumbnailUrl = cards.lastOrNull()?.selectFirst("img")?.absUrl("src")

        val chapterList = cards.map { card ->
            SChapter(
                url = card.attr("href"),
                name = card.selectFirst(".sl-card__number")!!.text(),
                dateUpload = dateFormat.tryParseDate(card.selectFirst(".sl-card__date")?.text()),
            )
        }

        return SMangaUpdate(manga, chapterList)
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val document = client.get("$baseUrl${chapter.url}", Fetch.DOCUMENT).asJsoup()
        return document.select("div.page-container[data-src]").mapIndexed { index, page ->
            Page(index, imageUrl = page.absUrl("data-src"))
        }
    }

    private fun seriesPath(listUrl: String): String = "/comics/" + listUrl.removePrefix("/comics/").substringBefore("/")
}
