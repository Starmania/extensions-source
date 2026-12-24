package eu.kanade.tachiyomi.extension.ar.mangahub

import eu.kanade.tachiyomi.multisrc.madara.MadaraNoAjax
import keiyoushi.annotation.Source
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

// The site left the Madara theme for its own, but kept WP Manga's post ids, URLs and query parameters
@Source
abstract class MangaHub : MadaraNoAjax() {
    override fun archiveSelector() = "article.tile"
    override val archiveUrlSelector = ".tile__t a"
    override fun Element.postId() = attr("data-tile")
    override fun nextPageSelector() = "a[rel=next]"

    override val mangaDetailsSelectorTitle = "h1.tt__t bdi"
    override val altNameSelector = "p.tt__alt bdi"
    override val mangaDetailsSelectorStatus = ".dl div:has(dt:contains(الحالة)) dd"
    override val seriesTypeSelector = ".dl div:has(dt:contains(النوع)) dd"
    override val mangaDetailsSelectorDescription = "#syn-body"
    override val mangaDetailsSelectorThumbnail = ".tt__cover img"
    override val mangaDetailsSelectorGenre = ".tt__genres a.chip"
    override val filterGenresSelector = ".fgroup--genres"

    override fun Document.mangaId(): String? = selectFirst("[data-title-id]")?.attr("data-title-id")?.takeIf(String::isNotBlank)

    override fun chapterListSelector() = "a.chr"
    override val chapterNameSelector = ".chr__l"
    override val chapterDateSelector = ".chr__d"

    override val pageListParseSelector = ".rd-pages figure.pg"
}
