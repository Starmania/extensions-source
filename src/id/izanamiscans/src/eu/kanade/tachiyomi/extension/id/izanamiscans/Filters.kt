package eu.kanade.tachiyomi.extension.id.izanamiscans

import eu.kanade.tachiyomi.source.model.Filter
import okhttp3.HttpUrl

interface UrlFilter {
    fun addToUrl(url: HttpUrl.Builder)
}

open class SelectFilter(
    name: String,
    private val parameter: String,
    private val options: List<Pair<String, String>>,
    state: Int = 0,
) : Filter.Select<String>(name, options.map { it.first }.toTypedArray(), state),
    UrlFilter {
    override fun addToUrl(url: HttpUrl.Builder) {
        val value = options[state].second
        if (value.isNotEmpty()) url.addQueryParameter(parameter, value)
    }
}

class SortFilter :
    SelectFilter(
        "Urutkan",
        "browse_sort",
        listOf(
            "Latest Update" to "latest_update",
            "New Series" to "new_series",
            "Populer" to "popular",
            "Rating" to "rating",
            "A-Z" to "az",
        ),
        state = 2,
    )

class StatusFilter :
    SelectFilter(
        "Status",
        "browse_status",
        listOf(
            "All Status" to "",
            "Ongoing" to "ongoing",
            "Completed" to "completed",
            "Hiatus" to "hiatus",
            "Cancelled" to "cancelled",
        ),
    )

class FormatFilter :
    SelectFilter(
        "Format",
        "browse_format",
        listOf(
            "All Format" to "",
            "Manga" to "manga",
            "Manhwa" to "manhwa",
            "Manhua" to "manhua",
            "Lainnya" to "other",
        ),
    )

class TypeFilter :
    SelectFilter(
        "Type",
        "browse_type",
        listOf(
            "All Type" to "",
            "Mirror" to "mirror",
            "Project" to "project",
        ),
    )

class GenreCheckBox(name: String, val value: String) : Filter.CheckBox(name)

class GenreFilter(genres: List<Pair<String, String>>) :
    Filter.Group<GenreCheckBox>("Genres", genres.map { GenreCheckBox(it.first, it.second) }),
    UrlFilter {
    override fun addToUrl(url: HttpUrl.Builder) {
        state.filter { it.state }.forEach { url.addQueryParameter("browse_genres[]", it.value) }
    }
}
