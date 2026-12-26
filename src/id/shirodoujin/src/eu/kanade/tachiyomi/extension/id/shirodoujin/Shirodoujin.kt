package eu.kanade.tachiyomi.extension.id.shirodoujin

import eu.kanade.tachiyomi.multisrc.zmanga.ZManga
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.comicTypeLanguage
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.ZonedDateTime

@Source
abstract class Shirodoujin : ZManga() {
    override val hasProjectPage = true

    override val typeFilterValues = arrayOf(
        Pair("All", ""),
        Pair("Manhwa", "Manhwa"),
        Pair("Doujinshi", "Doujinshi"),
    )

    override fun popularMangaSelector() = "div.flexbox4-item"

    override fun popularMangaFromElement(element: Element): SManga = SManga.create().apply {
        val link = element.selectFirst(".flexbox4-side .title a")!!
        setUrlWithoutDomain(link.attr("abs:href"))
        title = link.text()
        thumbnailUrl = element.selectFirst(".flexbox4-thumb img")?.attr("abs:src")
    }

    override fun mangaDetailsParse(document: Document): SManga = SManga.create().apply {
        val (type, statusText) = document.select(".series-subline span:not(.series-subline-divider)").eachText()
        title = document.selectFirst("h1.series-title")!!.text()
        thumbnailUrl = document.selectFirst(".series-cover-card img")?.attr("abs:src")
        author = document.selectFirst(".series-creators dt:contains(Author) + dd")?.text()
        status = when (statusText.lowercase()) {
            "ongoing" -> SManga.Status.ONGOING
            "completed" -> SManga.Status.COMPLETED
            else -> SManga.Status.UNKNOWN
        }
        genres = (document.select(".series-tags a").eachText() + type).distinctBy { it.lowercase() }
        originalLanguage = comicTypeLanguage(type)
        description = MarkdownDescription.Builder().description(document.selectFirst(".series-description-content")).build()
        altTitles = document.select(".series-alternative span").eachText()
        stats = SManga.Stats(views = document.selectFirst(".series-stat dt:contains(Views) + dd")?.attr("title")?.replace(",", "")?.toLongOrNull())
    }

    override fun chapterListSelector() = "ul[data-chapter-list] li a:not(.series-download)"

    override fun chapterFromElement(element: Element): SChapter = SChapter.create().apply {
        setUrlWithoutDomain(element.attr("abs:href"))
        name = element.selectFirst("strong")!!.text()
        dateUpload = parseDate(element.selectFirst("span")?.text().orEmpty())
    }

    // The site prints only how long ago a chapter came out: "8h ago", "10mo ago", "3y ago".
    override fun parseDate(dateString: String): Long {
        val match = RELATIVE_DATE_REGEX.find(dateString) ?: return 0L
        val amount = match.groupValues[1].toLong()
        val now = ZonedDateTime.now()
        val date = when (match.groupValues[2]) {
            "y" -> now.minusYears(amount)
            "mo" -> now.minusMonths(amount)
            "w" -> now.minusWeeks(amount)
            "d" -> now.minusDays(amount)
            "h" -> now.minusHours(amount)
            "m", "min" -> now.minusMinutes(amount)
            else -> now.minusSeconds(amount)
        }
        return date.toInstant().toEpochMilli()
    }

    override suspend fun fetchFilterData(): JsonElement {
        val document = client.get("$baseUrl/$searchPath/", Fetch.DOCUMENT).asJsoup()
        return buildJsonArray {
            document.select(".advanced-genre-options input[name=\"genre[]\"]").forEach { input ->
                val value = input.attr("value").ifEmpty { return@forEach }
                add(
                    buildJsonObject {
                        put("id", value)
                        put("name", input.nextElementSibling()?.text() ?: value)
                    },
                )
            }
        }
    }
}

private val RELATIVE_DATE_REGEX = Regex("""(\d+)\s*(mo|min|y|w|d|h|m|s)\b""")
