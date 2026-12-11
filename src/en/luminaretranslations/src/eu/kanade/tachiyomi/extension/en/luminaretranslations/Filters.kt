package eu.kanade.tachiyomi.extension.en.luminaretranslations

import eu.kanade.tachiyomi.source.model.Filter

class CheckBoxItem(name: String, val slug: String) : Filter.CheckBox(name)

abstract class SlugGroupFilter(name: String, entries: List<Filters>) : Filter.Group<CheckBoxItem>(name, entries.map { CheckBoxItem(it.name, it.slug) }) {
    val checked get() = state.filter { it.state }.map { it.slug }
}

class GenreFilter(genres: List<Filters>) : SlugGroupFilter("Genres", genres)

class TagFilter(tags: List<Filters>) : SlugGroupFilter("Tags", tags)

class StatusFilter(statuses: List<Filters>) : Filter.Select<String>("Status", arrayOf("Any") + statuses.map { it.name }) {
    private val slugs = listOf("") + statuses.map { it.slug }
    val selected get() = slugs[state]
}

class SortFilter(state: Int = 0) : Filter.Select<String>("Sort", arrayOf("Popular", "Latest", "Rating", "A-Z"), state) {
    companion object {
        const val POPULAR = 0
        const val LATEST = 1
        const val RATING = 2
    }
}
