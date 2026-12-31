package eu.kanade.tachiyomi.extension.ja.miuraw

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
import keiyoushi.source.model.getUrlWithoutDomain
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.asJsoup
import keiyoushi.utils.tryParseDate
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Document
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@Source
abstract class MiuRaw : KeiSource() {
    override suspend fun getPopularMangaList(page: Int): MangasPage = getMangaList(page, "views")

    override suspend fun getLatestMangaList(page: Int): MangasPage = getMangaList(page, "updated")

    private suspend fun getMangaList(page: Int, sort: String): MangasPage {
        val url = baseUrl.toHttpUrl().newBuilder().apply {
            addPathSegment("manga")
            if (page > 1) {
                addPathSegment("page")
                addPathSegment(page.toString())
            }
            addPathSegment("")
            addQueryParameter("sort", sort)
        }.build()

        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        return parseMangasPage(document)
    }

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val url = baseUrl.toHttpUrl().newBuilder().apply {
            if (page > 1) {
                addPathSegment("page")
                addPathSegment(page.toString())
                addPathSegment("")
            }
            addQueryParameter("s", query)
            addQueryParameter("post_type", "manga")
        }.build()

        val document = client.get(url, Fetch.DOCUMENT).asJsoup()
        return parseMangasPage(document)
    }

    private fun parseMangasPage(document: Document): MangasPage {
        val mangas = document.select(".manga-card").map { element ->
            SManga(
                url = getUrlWithoutDomain(element.selectFirst("a.manga-card-cover")!!.absUrl("href")),
                title = element.selectFirst(".manga-card-title")!!.text(),
                thumbnailUrl = element.selectFirst(".manga-card-img")?.absUrl("src"),
            )
        }

        val hasNextPage = document.selectFirst(".pagination a.next") != null
        return MangasPage(mangas, hasNextPage)
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        if (url.host != baseUrl.toHttpUrl().host || url.pathSegments[0] != "manga") return null
        val slug = url.pathSegments.getOrNull(1)?.takeIf { it.isNotEmpty() && it != "page" } ?: return null

        val mangaSlug = if (CHAPTER_SLUG.containsMatchIn(slug)) {
            val chapterPage = client.get(url, Fetch.DOCUMENT).asJsoup()
            chapterPage.selectFirst(".breadcrumb li:nth-last-child(2) a")!!.absUrl("href").toHttpUrl().pathSegments[1]
        } else {
            slug
        }

        val manga = SManga(url = "/manga/$mangaSlug/", title = "")
        return getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = false).manga()
            .apply { initialized = true }
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val document = client.get(getMangaUrl(manga), Fetch.DOCUMENT).asJsoup()
        return SMangaUpdate(parseDetails(manga, document), parseChapters(document))
    }

    private fun parseDetails(manga: SManga, document: Document) = SManga(
        url = manga.url,
        title = document.selectFirst(".detail-title")!!.text(),
        author = document.selectFirst(".detail-meta-row:has(dt:contains(作者)) dd")?.text()?.takeIf { it != "不明" },
        status = parseStatus(document.selectFirst(".detail-status")?.text()),
        genres = document.select(".detail-genres .genre-chip").map { it.text() },
        description = MarkdownDescription.Builder()
            .description(document.selectFirst(".synopsis-content"))
            .build(),
        thumbnailUrl = document.selectFirst(".detail-cover img")?.absUrl("src"),
    )

    private fun parseStatus(status: String?) = when (status) {
        "連載中" -> SManga.Status.ONGOING
        "完結" -> SManga.Status.COMPLETED
        "休載" -> SManga.Status.ON_HIATUS
        "打ち切り" -> SManga.Status.CANCELLED
        else -> SManga.Status.UNKNOWN
    }

    private fun parseChapters(document: Document): List<SChapter> = document.select(".chapter-row").map { element ->
        SChapter(
            url = getUrlWithoutDomain(element.selectFirst("a.chapter-row-link")!!.absUrl("href")),
            name = element.selectFirst(".chapter-row-title")!!.text(),
            dateUpload = DATE_FORMAT.tryParseDate(element.selectFirst(".chapter-row-date")?.text()),
        )
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        if (chapter.url.startsWith("http")) {
            throw Exception("この章のURLは古くなっています。マンガを更新してください。")
        }

        val document = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).asJsoup()

        return document.select(".reader-page img")
            .map { it.absUrl("src") }
            .filterNot(::isOldSiteImage)
            .mapIndexed { index, url -> Page(index, imageUrl = url) }
    }

    private fun isOldSiteImage(url: String): Boolean {
        val host = url.toHttpUrl().host
        return host in OLD_SITE_HOSTS || host == baseUrl.toHttpUrl().host
    }

    companion object {
        private val CHAPTER_SLUG = Regex("""-chapter-[\d-]+$""")

        private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT).withZone(ZoneOffset.UTC)

        // Notice banners, and dead links to the old domains and image proxy, left in chapter page lists
        private val OLD_SITE_HOSTS = setOf("rawnaver.com", "rawzo.net", "kissraw.com", "rawxz.cfd", "141195raw.shop")
    }
}
