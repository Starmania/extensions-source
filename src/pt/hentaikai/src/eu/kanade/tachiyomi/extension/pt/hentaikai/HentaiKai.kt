package eu.kanade.tachiyomi.extension.pt.hentaikai

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.Fetch
import keiyoushi.network.get
import keiyoushi.source.KeiSource
import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.source.model.SMangaUpdate
import keiyoushi.source.model.UpdateStrategy
import keiyoushi.utils.asJsoup
import keiyoushi.utils.firstInstanceOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document

@Source
abstract class HentaiKai : KeiSource() {

    override suspend fun getPopularMangaList(page: Int): MangasPage {
        val url = if (page == 1) "$baseUrl/mangas-hentai/" else "$baseUrl/mangas-hentai/page/$page/"
        return typeList(url, page, "mangas-hentai")
    }

    override suspend fun getLatestMangaList(page: Int): MangasPage {
        val url = if (page == 1) "$baseUrl/mangas-e-hqs-recentes/" else "$baseUrl/mangas-e-hqs-recentes/page/$page/"
        return typeList(url, page, "mangas-e-hqs-recentes")
    }

    private suspend fun typeList(url: String, page: Int, typePath: String): MangasPage {
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        val mangas = listingParse(document)
        val hasNextPage = document.selectFirst("a[href*=\"/$typePath/page/${page + 1}/\"]") != null
        return MangasPage(mangas, hasNextPage)
    }

    // Listings mix in affiliate cards pointing off-site (games, Telegram, partner sites), and
    // some posts are published with no title and no gallery: neither is a readable entry.
    private fun listingParse(document: Document): List<SManga> = document.select("a:has(div.box-info-serie)").mapNotNull { element ->
        val href = element.attr("abs:href").toHttpUrlOrNull()
        if (href?.host != baseUrl.toHttpUrl().host) return@mapNotNull null
        val rawTitle = element.attr("title").ifBlank {
            element.selectFirst("img")?.attr("alt").orEmpty()
        }.trim()
        if (rawTitle.isBlank()) return@mapNotNull null

        SManga.create().apply {
            url = href.encodedPath.removePrefix("/")
            title = rawTitle
            thumbnailUrl = element.selectFirst("img")?.let {
                it.attr("data-lazy-src").ifEmpty { it.attr("src") }
            }?.takeUnless { it.startsWith("data:") }?.ifEmpty { null }
        }
    }

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        if (page > 1) return MangasPage(emptyList(), false)
        val type = filters.firstInstanceOrNull<TypeFilter>()?.toUriPart() ?: ""
        val base = if (type.isBlank()) baseUrl else "$baseUrl/$type"
        val url = base.toHttpUrl().newBuilder()
            .apply { if (query.isNotBlank()) addQueryParameter("s", query) }
            .build()
        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        return MangasPage(listingParse(document), false)
    }

    override fun getFilterList(data: JsonElement?): FilterList = FilterList(
        Filter.Header("Content type"),
        TypeFilter(),
    )

    private class TypeFilter :
        Filter.Select<String>(
            "Type",
            arrayOf(
                "All",
                "Hentais",
                "Mangás Hentai",
                "Doujinshis",
                "HQs Hentai",
                "Hentai 3D",
                "Imagens Hentai",
                "One-shots",
                "Animes Hentai",
                "Coloridos",
                "Exclusivo",
            ),
        ) {
        fun toUriPart(): String = when (state) {
            1 -> "hentais"
            2 -> "mangas-hentai"
            3 -> "doujinshis"
            4 -> "hqs-hentai"
            5 -> "hentai-3d"
            6 -> "imagens-hentai"
            7 -> "one-shots"
            8 -> "animes-hentai"
            9 -> "cor/colorido"
            10 -> "exclusivo"
            else -> ""
        }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get("$baseUrl/${manga.url}", Fetch.DOCUMENT).asJsoup()

        val updatedManga = manga.apply {
            val rawTitle = document.selectFirst("h1")?.text()?.trim().orEmpty()
            check(rawTitle.isNotBlank()) { "Empty title for ${manga.url}" }
            title = rawTitle
            thumbnailUrl = document.select("li img[data-src]")
                .firstOrNull()
                ?.attr("data-src")?.ifEmpty { null }
            updateStrategy = UpdateStrategy.ONLY_FETCH_ONCE
        }

        val updatedChapters = listOf(
            SChapter.create().apply {
                url = manga.url
                name = "Oneshot"
            },
        )

        return SMangaUpdate(updatedManga, updatedChapters)
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = client.get("$baseUrl/${chapter.url}", Fetch.DOCUMENT).asJsoup()
        .select("li img[data-src]")
        .map { it.attr("data-src").ifEmpty { it.attr("src") } }
        .filter { it.isNotBlank() && !it.startsWith("data:") }
        .distinct()
        .mapIndexed { index, url -> Page(index, imageUrl = url) }
}
