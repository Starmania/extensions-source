@file:Suppress("ktlint:standard:package-name")

package eu.kanade.tachiyomi.extension.id.Luvyaa

import eu.kanade.tachiyomi.source.model.Filter

open class SelectFilter(name: String, private val options: List<Pair<String, String>>, default: String = "") : Filter.Select<String>(name, options.map { it.first }.toTypedArray(), options.indexOfFirst { it.second == default }) {
    val value get() = options[state].second
}

class SortFilter(default: String) :
    SelectFilter(
        "Urutkan",
        listOf(
            "Terbaru" to "latest",
            "Terpopuler" to "popular",
            "Rating Tertinggi" to "rating",
            "Chapter Terbanyak" to "chapters",
            "Abjad (A-Z)" to "title",
        ),
        default,
    )

class StatusFilter :
    SelectFilter(
        "Status",
        listOf(
            "Semua Status" to "",
            "Ongoing" to "ongoing",
            "Tamat" to "completed",
            "Hiatus" to "hiatus",
            "Dibatalkan" to "cancelled",
        ),
    )

class TypeFilter :
    SelectFilter(
        "Tipe",
        listOf(
            "Semua Tipe" to "",
            "Manga" to "manga",
            "Manhwa" to "manhwa",
            "Manhua" to "manhua",
        ),
    )

class Genre(name: String, val value: String) : Filter.CheckBox(name)

class GenreFilter :
    Filter.Group<Genre>(
        "Genre",
        listOf(
            "Action" to "action",
            "Adaptation" to "adaptation",
            "Adult" to "adult",
            "Adventure" to "adventure",
            "Age Gap" to "age-gap",
            "Childhood Friends" to "childhood-friends",
            "Comedy" to "comedy",
            "Cooking" to "cooking",
            "Crime" to "crime",
            "Demon" to "demon",
            "Demons" to "demons",
            "Drama" to "drama",
            "Ecchi" to "ecchi",
            "Fantasy" to "fantasy",
            "Full Color" to "full-color",
            "Game" to "game",
            "Gender Bender" to "gender-bender",
            "Gore" to "gore",
            "Harem" to "harem",
            "Historical" to "historical",
            "Horror" to "horror",
            "Isekai" to "isekai",
            "Josei" to "josei",
            "Josei(W)" to "joseiw",
            "Kids" to "kids",
            "Magic" to "magic",
            "Manga" to "manga",
            "Manhwa" to "manhwa",
            "Martial Arts" to "martial-arts",
            "Mature" to "mature",
            "Mecha" to "mecha",
            "Military" to "military",
            "Mystery" to "mystery",
            "Office Workers" to "office-workers",
            "Psychological" to "psychological",
            "Regression" to "regression",
            "Reincarnation" to "reincarnation",
            "Reverse Harem" to "reverse-harem",
            "Rofan" to "rofan",
            "Romance" to "romance",
            "Royal family" to "royal-family",
            "School" to "school",
            "School Life" to "school-life",
            "Sci-fi" to "sci-fi",
            "Seinen" to "seinen",
            "Shoujo" to "shoujo",
            "Shoujo Ai" to "shoujo-ai",
            "Shoujo(G)" to "shoujog",
            "Shounen" to "shounen",
            "Slice of Life" to "slice-of-life",
            "Smut" to "smut",
            "Sports" to "sports",
            "Super Power" to "super-power",
            "Supernatural" to "supernatural",
            "Thriler" to "thriler",
            "Thriller" to "thriller",
            "Time Travel" to "time-travel",
            "Tragedy" to "tragedy",
            "Transmigration" to "transmigration",
            "Villainess" to "villainess",
            "Web Comic" to "web-comic",
            "Webtoon" to "webtoon",
            "Webtoons" to "webtoons",
            "Yaoi" to "yaoi",
            "Yaoi(BL)" to "yaoibl",
            "Yuri" to "yuri",
        ).map { (name, value) -> Genre(name, value) },
    )
