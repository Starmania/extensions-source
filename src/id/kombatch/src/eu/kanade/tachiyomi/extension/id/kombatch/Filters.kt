package eu.kanade.tachiyomi.extension.id.kombatch

import eu.kanade.tachiyomi.source.model.Filter
import okhttp3.HttpUrl

interface QueryFilter {
    fun addToUrl(url: HttpUrl.Builder)
}

open class SelectFilter(
    name: String,
    private val param: String,
    private val options: List<String>,
) : Filter.Select<String>(name, (listOf("Semua") + options).toTypedArray()),
    QueryFilter {
    override fun addToUrl(url: HttpUrl.Builder) {
        if (state > 0) url.addQueryParameter(param, options[state - 1])
    }
}

class TypeFilter : SelectFilter("Tipe", "type", listOf("Manhwa", "Manga", "Manhua", "Doujinshi"))

class StatusFilter : SelectFilter("Status", "status", listOf("Ongoing", "Completed", "Hiatus"))

class GenreFilter(genres: List<String>) : SelectFilter("Genre", "genre", genres)
