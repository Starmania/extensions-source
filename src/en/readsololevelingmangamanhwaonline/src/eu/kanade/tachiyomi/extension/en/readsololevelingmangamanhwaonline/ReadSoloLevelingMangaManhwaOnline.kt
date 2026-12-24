package eu.kanade.tachiyomi.extension.en.readsololevelingmangamanhwaonline

import eu.kanade.tachiyomi.multisrc.mangacatalog.MangaCatalog
import keiyoushi.annotation.Source
import keiyoushi.source.model.SManga

@Source
abstract class ReadSoloLevelingMangaManhwaOnline : MangaCatalog() {
    override val sourceList = listOf(
        Pair("Solo Leveling Manhwa", "solo-leveling"),
        Pair("Solo Leveling Light Novel", "solo-leveling-novel"),
        // Pair("Audio book", "solo-leveling-audiobook"), // Audio
        Pair("Solo Leveling : Ragnarok", "solo-leveling-ragnarok"),
        Pair("SL: Ragnarok Novel", "solo-leveling-ragnarok-novel"),
    )

    // Unlike the network's other sites, this one has no redirect from /manga/<slug>/:
    // a series page is only reachable with its id
    private val seriesIds = mapOf(
        "solo-leveling" to "SLorg72dcac4836cc453fb76",
        "solo-leveling-novel" to "zKg8ulFDA2yxKstH3RGsWEOb",
        // The light novel's slug before the move, still held by library entries
        "solo-leveling-light-novel" to "zKg8ulFDA2yxKstH3RGsWEOb",
        "solo-leveling-ragnarok" to "SLorg4bc753da1b92d602b39",
        "solo-leveling-ragnarok-novel" to "OnSYBIWKqQkHjInP8nUAwuy6",
    )

    // The site redirects /series/<id>/<any slug> to the series' current slug
    override fun getMangaUrl(manga: SManga): String {
        val slug = mangaSlug(manga.url)
        val id = seriesIds[slug] ?: return super.getMangaUrl(manga)
        return "$baseUrl/series/$id/$slug"
    }
}
