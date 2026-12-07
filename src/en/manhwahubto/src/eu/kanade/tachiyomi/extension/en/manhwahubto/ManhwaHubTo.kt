package eu.kanade.tachiyomi.extension.en.manhwahubto

import eu.kanade.tachiyomi.multisrc.madara.Madara
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.post
import keiyoushi.source.model.SChapter
import keiyoushi.utils.parseAs
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

@Source
abstract class ManhwaHubTo : Madara() {
    override val mangaSubString = "manhwa"
    override val genreDirectory = "genre"

    // The manga page lists the newest 12 chapters; the site's "Show more" button loads the rest
    override suspend fun fetchChapters(mangaPath: String, id: String, mangaPage: Document?): List<SChapter> {
        val chapters = super.fetchChapters(mangaPath, id, mangaPage)
        val readMore = mangaPage?.selectFirst(".chapter-readmore[data-offset]") ?: return chapters
        val body = FormBody.Builder()
            .add("action", "wp-manga-get-chapters")
            .add("manga_id", id)
            .add("offset", readMore.attr("data-offset"))
            .build()
        val html = client.post("$baseUrl/wp-admin/admin-ajax.php", xhrHeaders, Fetch.XHR.from(mangaPath), body)
            .parseAs<ChaptersResponse>().data.html
        return chapters + parseChapterList(Jsoup.parseBodyFragment(html, baseUrl), mangaPath)
    }
}

@Serializable
class ChaptersResponse(val data: ChaptersData)

@Serializable
class ChaptersData(val html: String)
