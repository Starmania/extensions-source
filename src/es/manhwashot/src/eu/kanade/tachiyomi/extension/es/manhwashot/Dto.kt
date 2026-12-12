package eu.kanade.tachiyomi.extension.es.manhwashot

import keiyoushi.source.model.Page
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl

@Serializable
class GenreDto(
    val name: String,
    val slug: String,
)

@Serializable
class RankingDto(
    private val all: List<MangaDto>,
) {
    fun toSMangas() = all.map(MangaDto::toSManga)
}

@Serializable
class MangaListDto(
    private val n: Int,
    private val pages: Int,
    private val items: List<MangaDto>,
) {
    fun toSMangas() = items.map(MangaDto::toSManga)

    val hasNextPage get() = n < pages
}

@Serializable
class MangaDto(
    private val title: String,
    private val slug: String,
    private val cover: String,
) {
    fun toSManga() = SManga(
        url = "/manga/$slug/",
        title = title,
        thumbnailUrl = cover.toWebpCover(),
    )
}

@Serializable
class ExploreDto(
    val genreList: List<GenreDto>,
)

@Serializable
class SeriesDto(
    private val m: SeriesInfoDto,
    private val rating: RatingDto,
    // Chapter numbers as the site writes them in chapter urls: 884.5 stays 884.5
    val chapters: List<JsonPrimitive>,
    private val chDates: Map<String, Long>,
    private val chLevels: Map<String, String>,
) {
    fun toSManga() = m.toSManga(rating)

    fun dateOf(number: String) = chDates[number]?.times(1000) ?: 0L

    fun levelOf(number: String) = chLevels[number]
}

@Serializable
class SeriesInfoDto(
    private val slug: String,
    private val title: String,
    private val cover: String,
    private val status: String?,
    private val altTitles: String,
    private val description: String?,
    private val genres: List<GenreDto>,
) {
    fun toSManga(rating: RatingDto) = SManga(
        url = "/manga/$slug/",
        title = title,
        thumbnailUrl = cover.toWebpCover(),
        genres = genres.map { it.name },
        status = when (status) {
            "on-going" -> SManga.Status.ONGOING
            "end" -> SManga.Status.COMPLETED
            "on-hold" -> SManga.Status.ON_HIATUS
            "canceled" -> SManga.Status.CANCELLED
            else -> SManga.Status.UNKNOWN
        },
        description = MarkdownDescription.Builder()
            .rating(rating.avg.takeIf { rating.count > 0 }, max = 5, votes = rating.count)
            .description(description?.takeIf { it != NO_SYNOPSIS })
            .altTitles(altTitles.split(", ").filter(String::isNotBlank), "Títulos alternativos")
            .build(),
        initialized = true,
    )
}

@Serializable
class RatingDto(
    val avg: Double,
    val count: Int,
)

@Serializable
class ReaderDto(
    private val images: List<String>,
    val allowed: Boolean,
) {
    fun toPages() = images.mapIndexed { index, url -> Page(index, imageUrl = url) }
}

private const val NO_SYNOPSIS = "Esta serie todavia no tiene sinopsis."

// Some covers are animated GIFs of several MB: the site serves any of them as webp on request
private fun String.toWebpCover() = toHttpUrl().newBuilder()
    .setQueryParameter("f", "webp")
    .build()
    .toString()
