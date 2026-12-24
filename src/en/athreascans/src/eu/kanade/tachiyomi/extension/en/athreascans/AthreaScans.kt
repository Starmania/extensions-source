package eu.kanade.tachiyomi.extension.en.athreascans

import eu.kanade.tachiyomi.multisrc.mangathemesia.MangaThemesia
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import keiyoushi.annotation.Source
import keiyoushi.network.rateLimit
import keiyoushi.source.model.SManga
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document

@Source
abstract class AthreaScans : MangaThemesia() {

    override fun OkHttpClient.Builder.configureClient() = rateLimit(2)

    // The series directory ignores `title`, and once `s` is set WordPress serves its own search,
    // which ignores the directory's filters and only pages by path
    override fun searchMangaUrl(page: Int, query: String, filters: FilterList): HttpUrl.Builder {
        if (query.isEmpty()) return super.searchMangaUrl(page, query, filters)
        return baseUrl.toHttpUrl().newBuilder()
            .addPathSegments("page/$page/")
            .addQueryParameter("s", query)
    }

    // The site has no author or year filter
    override fun getFilterList(data: JsonElement?) = FilterList(
        listOf(Filter.Header("Filters are ignored when searching by title")) +
            super.getFilterList(data).filterNot { it is AuthorFilter || it is YearFilter },
    )

    // The site matches types in lower case only
    override val typeFilterOptions = arrayOf(
        Pair(intl["type_filter_option_all"], ""),
        Pair(intl["type_filter_option_manga"], "manga"),
        Pair(intl["type_filter_option_manhwa"], "manhwa"),
        Pair(intl["type_filter_option_manhua"], "manhua"),
        Pair(intl["type_filter_option_comic"], "comic"),
    )

    override fun mangaDetailsParse(document: Document) = super.mangaDetailsParse(document).apply {
        // Completed, with chapters still behind coins
        if (status == SManga.Status.COMPLETED && document.selectFirst("#chapterlist [data-athlc-amount]") != null) {
            status = SManga.Status.PUBLISHING_FINISHED
        }
    }

    override fun chapterListSelector() = "#chapterlist li:has(.eph-num a[href]):not(:has([data-athlc-amount]))"
}
