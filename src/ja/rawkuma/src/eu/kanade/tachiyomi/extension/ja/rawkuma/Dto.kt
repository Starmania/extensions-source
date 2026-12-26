package eu.kanade.tachiyomi.extension.ja.rawkuma

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.comicTypeLanguage
import keiyoushi.utils.toJsonString
import keiyoushi.utils.toMarkdown
import keiyoushi.utils.tryParse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup
import kotlin.time.Instant

@Serializable
class DataDto<T>(
    val data: T,
)

@Serializable
class PagedDto<T>(
    val data: List<T>,
    private val pagination: PaginationDto,
) {
    val hasNextPage get() = pagination.nextCursor != null
}

@Serializable
class PaginationDto(
    val nextCursor: Int?,
)

// The WordPress site stored {"id":..,"slug":..}; the new site keeps both ids and slugs, so libraries carry over.
@Serializable
class MangaUrl(
    private val id: Int,
    val slug: String,
)

@Serializable
class SeriesCardDto(
    private val id: Int,
    private val slug: String,
    private val title: String,
    private val coverUrl: String?,
) {
    fun toSManga() = SManga(
        url = MangaUrl(id, slug).toJsonString(),
        title = title,
        thumbnailUrl = coverUrl,
    )
}

@Serializable
class SeriesDto(
    private val id: Int,
    private val muId: Long?,
    private val slug: String,
    private val title: String,
    private val altTitles: List<String>,
    private val synopsis: String?,
    private val serialization: String?,
    private val status: String,
    private val type: String,
    private val releasedYear: Int?,
    private val rating: String?,
    private val views: Long,
    private val coverUrl: String?,
    private val backdropUrl: String?,
    private val authors: List<NamedDto>,
    private val artists: List<NamedDto>,
    private val genres: List<NamedDto>,
) {
    fun toSManga() = SManga(
        url = MangaUrl(id, slug).toJsonString(),
        title = title,
        altTitles = altTitles.filterNot { it.equals(title, ignoreCase = true) },
        thumbnailUrl = coverUrl,
        banner = backdropUrl,
        author = authors.joinToString { it.name },
        artist = artists.joinToString { it.name },
        description = synopsis?.let { Jsoup.parseBodyFragment(it).body().toMarkdown(keepNewlines = true) },
        genres = genres.map { it.name } + type.replaceFirstChar { it.uppercase() },
        originalLanguage = comicTypeLanguage(type),
        status = when (status) {
            "ongoing" -> SManga.Status.ONGOING
            "completed" -> SManga.Status.COMPLETED
            "hiatus" -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        },
        rating = SManga.Rating.of(rating?.toDoubleOrNull(), 10),
        stats = SManga.Stats(views = views),
        extraInfo = listOfNotNull(
            releasedYear?.let { SManga.ExtraInfo("Released", it.toString()) },
            serialization?.let { SManga.ExtraInfo("Serialization", it) },
        ),
        trackers = SManga.Trackers(mangaUpdates = muId?.toString()),
    )
}

@Serializable
class NamedDto(
    val name: String,
)

@Serializable
class GenreDto(
    val name: String,
    val slug: String,
)

@Serializable
class ChapterDto(
    private val number: JsonPrimitive,
    private val title: String?,
    private val views: Long,
    private val publishedAt: String,
) {
    fun toSChapter(slug: String) = SChapter(
        // the site addresses chapters by number, so 32.2 has to stay "32.2" and 13 stay "13"
        url = "/series/$slug/chapter/${number.content}",
        name = title ?: "Chapter ${number.content}",
        number = number.content.toDouble(),
        dateUpload = Instant.tryParse(publishedAt),
        stats = SChapter.Stats(views = views),
    )
}

@Serializable
class ChapterPagesDto(
    val images: List<ImageDto>,
)

@Serializable
class ImageDto(
    val imageIndex: Int,
    val url: String,
)
