package eu.kanade.tachiyomi.extension.ar.arbxcomix

import eu.kanade.tachiyomi.multisrc.madara.MadaraNoAjax
import keiyoushi.annotation.Source

@Source
abstract class ArbxComix : MadaraNoAjax() {
    override val chapterMode = ChapterMode.MangaAjax
}
