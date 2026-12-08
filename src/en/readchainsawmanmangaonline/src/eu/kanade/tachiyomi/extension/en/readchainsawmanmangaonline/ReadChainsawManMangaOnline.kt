package eu.kanade.tachiyomi.extension.en.readchainsawmanmangaonline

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

@Source
abstract class ReadChainsawManMangaOnline : MangaCatalog() {
    override val sourceList = listOf(
        Pair("Chainsaw Man", "$baseUrl/manga/chainsaw-man/"),
        Pair("17-21", "$baseUrl/manga/17-21-fujimoto-tatsuki-tanpenshuu/"),
        Pair("Fire Punch", "$baseUrl/manga/fire-punch/"),
        Pair("Nayuta", "$baseUrl/manga/yogen-no-nayuta/"),
        Pair("Look Back", "$baseUrl/manga/look-back/"),
        Pair("Light Novel", "$baseUrl/manga/chainsaw-man-buddy-stories/"),
        Pair("Colored", "$baseUrl/manga/chainsaw-man-colored/"),
        Pair("Listen to Song", "$baseUrl/manga/futsuu-ni-kiite-kure/"),
        Pair("Goodbye, Eri", "$baseUrl/manga/sayonara-eri-goodbye-eri/"),
        Pair("22-26", "$baseUrl/manga/22-26-fujimoto-tatsuki-tanpenshuu/"),
        Pair("Chainsaw Man Colored", "$baseUrl/manga/chainsaw-man-colored/"),
        Pair("Chainsaw Man: Buddy Stories", "$baseUrl/manga/chainsaw-man-buddy-stories/"),
    )

    // The site left the MangaCatalog layout; /manga/<slug>/ redirects to /series/<id>/<slug>
    override fun mangaDetailsParse(document: Document): SManga = SManga.create().apply {
        title = document.selectFirst(".series-overview h1")!!.text()
        description = document.selectFirst(".series-description")?.textOrNull()
        genre = document.select(".genre-list a").joinToString { it.text() }
        thumbnailUrl = document.selectFirst(".series-cover img")?.attrOrNull("abs:src")
    }

    override fun chapterListSelector(): String = "li[data-chapter-entry] > a"

    override fun chapterFromElement(element: Element): SChapter = SChapter.create().apply {
        name = element.selectFirst(".chapter-row-copy")!!.text()
        url = element.absUrl("href")
        dateUpload = Instant.tryParse(element.selectFirst("time")?.attr("datetime"))
    }

    override fun pageListParse(document: Document): List<Page> = document.select("figure.page-slot img")
        .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("src")) }
}
