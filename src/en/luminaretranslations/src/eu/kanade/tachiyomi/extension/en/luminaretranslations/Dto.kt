package eu.kanade.tachiyomi.extension.en.luminaretranslations

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
class ChapterDate(
    val id: Int,
    @SerialName("date_gmt") val date: String,
)

@Serializable
class FilterResponse(
    val genres: List<Filters>,
    val tags: List<Filters>,
    val statuses: List<Filters>,
)

@Serializable
class Filters(
    val name: String,
    val slug: String,
)
