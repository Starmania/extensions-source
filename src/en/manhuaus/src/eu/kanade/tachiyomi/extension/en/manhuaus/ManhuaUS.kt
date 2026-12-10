package eu.kanade.tachiyomi.extension.en.manhuaus

import eu.kanade.tachiyomi.multisrc.madara.MadaraNoAjax
import keiyoushi.annotation.Source

@Source
abstract class ManhuaUS : MadaraNoAjax() {
    // Browse cards carry no post id, and madara_load_more answers 403 "forbidden"
    override val supportsPostId = false
    override val chapterMode = ChapterMode.MangaAjax

    override fun archiveSelector() = "a.acard, .c-tabs-item__content"
    override val archiveUrlSelector = "a.acard, .post-title a"
    override val archiveTitleSelector = ".ac-t"
    override val filterGenresSelector = "#gchips"

    override val mangaDetailsSelectorTitle = "h1.htitle"
    override val mangaDetailsSelectorThumbnail = ".hposter img"
    override val mangaDetailsSelectorStatus = ".sir:has(.l:matchesOwn(^Status$)) .v"
    override val mangaDetailsSelectorDescription = "#syn"
    override val mangaDetailsSelectorGenre = ".hchips a.chip"
    override val altNameSelector = ".sir:has(.l:matchesOwn(^Alternative$)) .v"
}
