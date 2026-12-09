package eu.kanade.tachiyomi.extension.en.readtokyoghoulretokyoghoulmangaonline

import eu.kanade.tachiyomi.multisrc.mangacatalog.MangaCatalog
import keiyoushi.annotation.Source
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.attrOrNull
import keiyoushi.utils.textOrNull
import keiyoushi.utils.tryParse
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import kotlin.time.Instant

// The site left the MangaCatalog layout: /manga/<slug>/ now redirects to /series/<id>/<slug>
@Source
abstract class ReadTokyoGhoulReTokyoGhoulMangaOnline : MangaCatalog() {
    override val sourceList = listOf(
        Pair("Tokyo Ghoul", "$baseUrl/manga/tokyo-ghoul/"),
        Pair("Tokyo Ghoul Jack", "$baseUrl/manga/tokyo-ghoul-jack/"),
        Pair("Gorilla", "$baseUrl/manga/this-gorilla-will-die-in-1-day/"),
        Pair("Zakki", "$baseUrl/manga/tokyo-ghoul-zakki/"),
        Pair("Light Novel", "$baseUrl/manga/tokyo-ghoul-re-light-novels/"),
        Pair("Choujin X", "$baseUrl/manga/choujin-x/"),
        Pair("Tokyo Ghoul re", "$baseUrl/manga/tokyo-ghoulre/"),
    )

    override fun mangaDetailsParse(document: Document): SManga = SManga.create().apply {
        val overview = document.selectFirst("section.series-overview")!!
        title = overview.selectFirst("h1")!!.text()
        description = overview.selectFirst(".series-description")?.textOrNull()
        thumbnailUrl = overview.selectFirst(".series-cover img")?.attrOrNull("abs:src")
        genre = overview.select(".genre-list a").joinToString { it.text() }.ifEmpty { null }
        status = when (overview.selectFirst(".series-facts dt:contains(Status) + dd")?.text()) {
            "publishing" -> SManga.Status.ONGOING
            "finished" -> SManga.Status.COMPLETED
            else -> SManga.Status.UNKNOWN
        }
    }

    override fun chapterListSelector(): String = "#chapter-entries li[data-chapter-entry] > a"

    override fun chapterFromElement(element: Element): SChapter = SChapter.create().apply {
        name = element.selectFirst(".chapter-row-copy")!!.text()
        url = element.absUrl("href")
        dateUpload = Instant.tryParse(element.selectFirst("time")?.attr("datetime"))
    }

    override fun pageListParse(document: Document): List<Page> = document.select("figure.page-slot > img")
        .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("src")) }
}
