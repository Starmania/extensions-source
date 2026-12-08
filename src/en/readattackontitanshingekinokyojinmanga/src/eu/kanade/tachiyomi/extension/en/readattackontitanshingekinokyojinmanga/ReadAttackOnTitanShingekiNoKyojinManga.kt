package eu.kanade.tachiyomi.extension.en.readattackontitanshingekinokyojinmanga

import eu.kanade.tachiyomi.multisrc.mangacatalog.MangaCatalog
import keiyoushi.annotation.Source
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.attrOrNull
import keiyoushi.utils.textOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

@Source
abstract class ReadAttackOnTitanShingekiNoKyojinManga : MangaCatalog() {
    override val sourceList = listOf(
        Pair("Shingeki No Kyojin", "$baseUrl/manga/shingeki-no-kyojin/"),
        Pair("Colored", "$baseUrl/manga/shingeki-no-kyojin-colored/"),
        Pair("Before the Fall", "$baseUrl/manga/shingeki-no-kyojin-before-the-fall/"),
        Pair("Lost Girls", "$baseUrl/manga/shingeki-no-kyojin-lost-girls/"),
        Pair("No Regrets", "$baseUrl/manga/attack-on-titan-no-regrets/"),
        Pair("Junior High", "$baseUrl/manga/attack-on-titan-junior-high/"),
        Pair("Guidebook", "$baseUrl/manga/attack-on-titan-guidebook-inside-outside/"),
        Pair("Harsh Mistress", "$baseUrl/manga/attack-on-titan-harsh-mistress-of-the-city/"),
        Pair("Anthology", "$baseUrl/manga/attack-on-titan-anthology/"),
        Pair("Art Book", "$baseUrl/manga/attack-on-titan-exclusive-art-book/"),
        Pair("Spoof", "$baseUrl/manga/spoof-on-titan/"),
        Pair("No Regrets Colored", "$baseUrl/manga/attack-on-titan-no-regrets-colored/"),
        Pair("BTF Light Novel", "$baseUrl/manga/attack-on-titan-before-the-fall-light-novel/"),
        Pair("Best of SNK", "$baseUrl/manga/the-best-of-attack-on-titan-in-color/"),
    )

    // The site moved to a new layout; the old /manga/ URLs redirect to it
    override fun mangaDetailsParse(document: Document): SManga = SManga.create().apply {
        title = document.selectFirst(".series-introduction h1")!!.text()
        description = document.selectFirst("p.series-description")?.textOrNull()
        thumbnailUrl = document.selectFirst(".series-cover img")?.attrOrNull("abs:src")
        genre = document.select("ul.genre-list a").joinToString { it.text() }.ifEmpty { null }
        status = when (document.selectFirst(".series-facts div:has(> dt:containsOwn(Status)) > dd")?.text()) {
            "publishing" -> SManga.Status.ONGOING
            "finished" -> SManga.Status.COMPLETED
            else -> SManga.Status.UNKNOWN
        }
    }

    override fun chapterListSelector(): String = "li[data-chapter-entry]"

    override fun chapterFromElement(element: Element): SChapter {
        val link = element.selectFirst("a")!!
        return SChapter(
            url = link.absUrl("href"),
            name = link.select(".chapter-row-copy > span").joinToString(" - ") { it.text() },
        )
    }

    override fun pageListParse(document: Document): List<Page> = document.select("figure.page-slot > img")
        .mapIndexed { index, img -> Page(index, imageUrl = img.absUrl("src")) }
}
