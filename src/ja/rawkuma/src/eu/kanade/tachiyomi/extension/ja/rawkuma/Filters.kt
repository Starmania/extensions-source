package eu.kanade.tachiyomi.extension.ja.rawkuma

import eu.kanade.tachiyomi.source.model.Filter

open class SelectFilter(name: String, private val options: List<Pair<String, String?>>) : Filter.Select<String>(name, options.map { it.first }.toTypedArray()) {
    val selected get() = options[state].second
}

class SortFilter :
    Filter.Sort(
        "Sort",
        SORTS.map { it.first }.toTypedArray(),
        Selection(0, false),
    ) {
    val sort get() = SORTS[state?.index ?: 0].second
    val order get() = if (state?.ascending == true) "asc" else "desc"

    companion object {
        private val SORTS = listOf(
            "Popular" to "views",
            "Latest update" to "updated",
            "Recently added" to "created",
            "Rating" to "rating",
            "Title" to "title",
            "Daily views" to "daily",
            "Weekly views" to "weekly",
            "Monthly views" to "monthly",
        )
    }
}

class TypeFilter :
    SelectFilter(
        "Type",
        listOf("All" to null, "Manga" to "manga", "Manhwa" to "manhwa", "Manhua" to "manhua"),
    )

class StatusFilter :
    SelectFilter(
        "Status",
        listOf("All" to null, "Ongoing" to "ongoing", "Completed" to "completed", "Hiatus" to "hiatus"),
    )

class GenreFilter(genres: List<GenreDto>) : SelectFilter("Genre", listOf("All" to null) + genres.map { it.name to it.slug })
