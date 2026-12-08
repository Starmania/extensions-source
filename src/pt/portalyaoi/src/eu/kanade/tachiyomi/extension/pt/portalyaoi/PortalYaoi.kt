package eu.kanade.tachiyomi.extension.pt.portalyaoi

import android.util.Base64
import eu.kanade.tachiyomi.multisrc.madara.MadaraNoAjax
import keiyoushi.annotation.Source
import keiyoushi.network.rateLimit
import keiyoushi.source.model.SManga
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

@Source
abstract class PortalYaoi : MadaraNoAjax() {
    override val chapterDateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale("pt", "BR"))

    override fun OkHttpClient.Builder.configureClient() = rateLimit(1, 2.seconds) {
        !it.encodedPath.startsWith("/wp-content/uploads/")
    }

    override fun archiveSelector() = "div.manga-item"
    override val archiveUrlSelector = "h3.manga-title a"
    override fun nextPageSelector() = ".manga-archive-pagination a.next"

    // Archive cards carry no post id, so they keep the path; the id is read from the details page
    override fun parseArchive(document: Document): List<SManga> = document.select(archiveSelector()).mapNotNull { archiveManga(it, "") }

    override fun Document.mangaId(): String? = selectFirst("link[rel=shortlink]")?.attr("href")?.toHttpUrlOrNull()?.queryParameter("p")

    override val mangaDetailsSelectorTitle = "h1.manga-hero-title"
    override val mangaDetailsSelectorAuthor = ".manga-hero-author a"
    override val mangaDetailsSelectorArtist = ".badge-artist a"
    override val mangaDetailsSelectorStatus = ".badge-status"
    override val mangaDetailsSelectorDescription = ".synopsis-scrollable-content"
    override val mangaDetailsSelectorThumbnail = "img.hero-cover-img"
    override val mangaDetailsSelectorGenre = ".manga-hero-genres a"
    override val seriesTypeSelector = ".badge-type"
    override val altNameSelector = ".manga-hero-alt-titles"

    override fun chapterListSelector() = "li.c-manga-chapter"
    override val chapterUrlSelector = "a.chapter-item-link"

    override fun imageFromElement(element: Element): String? = when {
        element.hasAttr("data-stream-token") -> decodeStreamToken(element)
        else -> super.imageFromElement(element)
    }

    // The reader script XORs each page URL with a key split across its _t0.._t3 variables, after shifting every byte by 23
    private fun decodeStreamToken(element: Element): String {
        val script = element.ownerDocument()!!.selectFirst("script#lbl-shield-decrypt")!!.data()
        val key = STREAM_KEY_REGEX.findAll(script)
            .sortedBy { it.groupValues[1] }
            .joinToString("") { it.groupValues[2] }
        val raw = Base64.decode(element.attr("data-stream-token"), Base64.DEFAULT)
        return String(ByteArray(raw.size) { i -> (((raw[i] - 23) and 0xFF) xor key[i % key.length].code).toByte() })
    }

    companion object {
        private val STREAM_KEY_REGEX = Regex("""var _t(\d+) = "(\w+)";""")
    }
}
