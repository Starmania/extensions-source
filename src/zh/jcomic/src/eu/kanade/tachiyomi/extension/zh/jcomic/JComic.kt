package eu.kanade.tachiyomi.extension.zh.jcomic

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
import keiyoushi.utils.asJsoup
import keiyoushi.utils.extractNextJs
import keiyoushi.utils.tryParseDateTime
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Response
import org.jsoup.nodes.Document
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Source
abstract class JComic : KeiSource() {

    private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

    private fun mangaPageParse(response: Response): MangasPage {
        val doc = response.asJsoup()
        val mangas = doc.select("article.comic-card").map {
            val cover = it.selectFirst("img")!!
            SManga(
                url = it.selectFirst("a")!!.attr("href"),
                title = cover.attr("alt"),
                thumbnailUrl = cover.absUrl("src"),
            )
        }
        return MangasPage(mangas, doc.selectFirst(".pagination a[rel=next]") != null)
    }

    // Popular
    override suspend fun getPopularMangaList(page: Int) = mangaPageParse(client.get("$baseUrl/cat/%E9%9A%A8%E6%A9%9F/$page", Fetch.DOCUMENT))

    // Updates
    override suspend fun getLatestMangaList(page: Int) = mangaPageParse(client.get("$baseUrl/cat/%E6%9C%80%E8%BF%91%E6%9B%B4%E6%96%B0/$page", Fetch.DOCUMENT))

    // Search
    override fun getFilterList(data: JsonElement?) = FilterList(
        object : Filter.Select<String>("搜索类型", arrayOf("默认", "作者")) {
            override fun toString(): String = arrayOf("search", "author", "cat")[state]
        },
        object : Filter.Select<String>(
            "分类（搜索关键字时无效）",
            arrayOf(
                "全彩", "長篇", "單行本", "同人", "短篇", "Cosplay", "歐美",
                "WEBTOON", "圓神領域", "碧藍幻想", "CG雜圖", "英語 ENG",
                "生肉", "純愛", "百合花園", "耽美花園", "偽娘哲學", "後宮閃光",
                "扶他樂園", "姐姐系", "妹妹系", "SM", "性轉換", "足の恋",
                "重口地帶", "人妻", "NTR", "強暴", "非人類", "艦隊收藏",
                "Love Live", "SAO 刀劍神域", "Fate", "東方", "禁書目錄",
            ),
        ) {
            override fun toString() = values[state]
        },
    )

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = baseUrl.toHttpUrl().newBuilder()
        val finalUrl = if (query.isNotBlank()) {
            url.addPathSegments("${filters.first()}/$query/$page").build()
        } else {
            url.addPathSegments("cat/${filters[1]}/$page").build()
        }
        return mangaPageParse(client.get(finalUrl, Fetch.DOCUMENT))
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host) return null
        val segments = url.encodedPathSegments.filter { it != "jp" }
        if (segments.size < 2 || segments[0] !in listOf("page", "eps")) return null
        val doc = client.get("$baseUrl/eps/${segments[1]}", Fetch.DOCUMENT).asJsoup()
        // Listings link single-chapter manga to /page and the others to /eps
        val type = if (doc.select(CHAPTER_SELECTOR).size == 1) "page" else "eps"
        return mangaDetailsParse(doc, "/$type/${segments[1]}").apply { initialized = true }
    }

    // Manga & Chapter
    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val doc = client.get(baseUrl + manga.url.replaceFirst("/page/", "/eps/"), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(mangaDetailsParse(doc, manga.url), chapterListParse(doc, manga.url))
    }

    private fun mangaDetailsParse(doc: Document, mangaUrl: String): SManga {
        val info = doc.selectFirst(".eps-info")!!
        val pageCount = info.selectFirst(".comic-date:contains(頁數)")!!.text()
        return SManga(
            url = mangaUrl,
            title = info.selectFirst(".comic-title")!!.text(),
            thumbnailUrl = info.selectFirst("img")!!.absUrl("src"),
            author = info.selectFirst("a[href^=/author/]")?.text(),
            genres = info.select("a[href^=/cat/]").map { it.text() },
            description = pageCount,
            status = if (pageCount.contains("已完結")) SManga.Status.COMPLETED else SManga.Status.UNKNOWN,
        )
    }

    private fun chapterListParse(doc: Document, mangaUrl: String): List<SChapter> {
        val updated = dateFormat.tryParseDateTime(doc.selectFirst(".eps-info .comic-date:contains(最後更新)")!!.text().substringAfter(": "), ZoneId.of("Asia/Shanghai"))
        val links = doc.select(CHAPTER_SELECTOR)
        // The only chapter of a /page manga is stored under the manga's own URL
        val isSingle = links.size == 1 && mangaUrl.startsWith("/page/")
        return links.reversed().mapIndexed { i, link ->
            SChapter(
                url = if (isSingle) mangaUrl else link.attr("href"),
                name = link.text(),
                dateUpload = if (i == 0) updated else 0L,
            )
        }
    }

    // Page
    override suspend fun getPageList(chapter: SChapter): List<Page> {
        // The HTML only carries the first images, the Next.js data has them all
        val reader = client.get(baseUrl + chapter.url, Fetch.DOCUMENT).asJsoup().extractNextJs<ReaderDto>()!!
        return reader.pages.mapIndexed { i, page -> Page(i, imageUrl = page.image.url) }
    }

    companion object {
        private const val CHAPTER_SELECTOR = ".eps-list a[href^=/page/]"
    }
}
