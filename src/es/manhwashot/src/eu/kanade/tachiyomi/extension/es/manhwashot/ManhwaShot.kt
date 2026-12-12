package eu.kanade.tachiyomi.extension.es.manhwashot

import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import eu.kanade.tachiyomi.source.ConfigurableSource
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
import keiyoushi.utils.firstInstanceOrNull
import keiyoushi.utils.getPreferencesLazy
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonElement
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Response

@Source
abstract class ManhwaShot :
    KeiSource(),
    ConfigurableSource {

    private val preferences by getPreferencesLazy()

    override suspend fun getPopularMangaList(page: Int): MangasPage {
        // The page holds the week, month and all time rankings
        val ranking = client.get("$baseUrl/ranking/", Fetch.DOCUMENT).initialData<RankingDto>()
        return MangasPage(ranking.toSMangas(), false)
    }

    override suspend fun getLatestMangaList(page: Int) = getMangaList("$baseUrl/ultimas-actualizaciones/".toHttpUrl(), page)

    override suspend fun getSearchMangaList(page: Int, query: String, filters: FilterList): MangasPage {
        val type = filters.firstInstanceOrNull<TypeFilter>()?.selected
        val status = filters.firstInstanceOrNull<StatusFilter>()?.selected
        val genres = filters.firstInstanceOrNull<GenreFilter>()?.checked
        val url = "$baseUrl/explorar/".toHttpUrl().newBuilder().apply {
            type?.let(::addPathSegment)
            if (query.isNotBlank()) addQueryParameter("q", query.trim())
            genres?.let { addQueryParameter("genero", it.joinToString(",")) }
            status?.let { addQueryParameter("estado", it) }
            // Without a type, text or filter, the catalogue only shows part of the series
            if (type == null && query.isBlank() && genres == null && status == null) addQueryParameter("ver", "todos")
        }.build()
        return getMangaList(url, page)
    }

    override suspend fun getMangasByUrl(url: HttpUrl, page: Int): MangasPage {
        if (!url.isSite()) return MangasPage(emptyList(), false)
        return when (url.pathSegments[0]) {
            "genero" -> getMangaList(url, page)
            // The novel tab lists text novels
            "explorar" -> if ("novela" in url.pathSegments) MangasPage(emptyList(), false) else getMangaList(url, page)
            else -> super.getMangasByUrl(url, page)
        }
    }

    override suspend fun getMangaByUrl(url: HttpUrl): SManga? {
        val slug = url.pathSegments.getOrNull(1)
        if (!url.isSite() || url.pathSegments[0] != "manga" || slug.isNullOrEmpty()) return null
        return client.get("$baseUrl/manga/$slug/", Fetch.DOCUMENT).initialData<SeriesDto>().toSManga()
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate {
        val series = client.get(getMangaUrl(manga), Fetch.DOCUMENT).initialData<SeriesDto>()
        return SMangaUpdate(series.toSManga(), series.toSChapters(manga.url))
    }

    private fun SeriesDto.toSChapters(mangaUrl: String): List<SChapter> {
        val showLocked = preferences.getBoolean(PREF_SHOW_LOCKED, false)
        return chapters.mapNotNull { chapter ->
            val number = chapter.content
            val level = levelOf(number)?.takeIf { it in LOCK_LEVELS }
            if (level != null && !showLocked) return@mapNotNull null
            val title = "Capítulo $number"
            SChapter(
                url = "${mangaUrl}capitulo-$number/",
                name = when (level) {
                    null -> title
                    "vip" -> "🔒 $title (VIP)"
                    "pago" -> "🔒 $title (VIP de pago)"
                    else -> "🔒 $title"
                },
                chapterNumber = number.toFloatOrNull() ?: -1f,
                dateUpload = dateOf(number),
            )
        }
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> {
        val reader = client.get(getChapterUrl(chapter), Fetch.DOCUMENT).initialData<ReaderDto>()
        if (!reader.allowed) return emptyList()
        return reader.toPages()
    }

    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        SwitchPreferenceCompat(screen.context).apply {
            key = PREF_SHOW_LOCKED
            title = "Mostrar capítulos bloqueados"
            summary = "Muestra con 🔒 los capítulos para usuarios registrados o VIP. Se abren tras iniciar sesión en WebView con una cuenta que pueda leerlos."
            setDefaultValue(false)
        }.also(screen::addPreference)
    }

    override val supportsFilterFetching = true

    override suspend fun fetchFilterData(): JsonElement = client.get("$baseUrl/explorar/", Fetch.DOCUMENT)
        .initialData<ExploreDto>().genreList.toJsonElement()

    override fun getFilterList(data: JsonElement?) = FilterList(
        listOfNotNull(
            TypeFilter(),
            StatusFilter(),
            data?.let { GenreFilter(it.parseAs()) },
        ),
    )

    private suspend fun getMangaList(url: HttpUrl, page: Int): MangasPage {
        val pageUrl = baseUrl.toHttpUrl().newBuilder().apply {
            url.pathSegments.takeWhile { it != "page" }.filter { it.isNotEmpty() }.forEach(::addPathSegment)
            if (page > 1) addPathSegments("page/$page")
            addPathSegment("")
            encodedQuery(url.encodedQuery)
        }.build()
        val list = client.get(pageUrl, Fetch.DOCUMENT).initialData<MangaListDto>()
        return MangasPage(list.toSMangas(), list.hasNextPage)
    }

    // The site renders in the browser, from the data the page ships in this script
    private inline fun <reified T> Response.initialData(): T = asJsoup().selectFirst("script#initial-data")!!.data().parseAs()

    private fun HttpUrl.isSite() = host.removePrefix("www.") == baseUrl.toHttpUrl().host

    private companion object {
        const val PREF_SHOW_LOCKED = "pref_show_locked"

        // Lock levels the site's chapter list shows a badge for
        val LOCK_LEVELS = setOf("login", "vip", "pago")
    }
}
