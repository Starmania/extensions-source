package eu.kanade.tachiyomi.extension.es.lmtoonline

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.comicTypeLanguage
import keiyoushi.utils.tryParse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

@Serializable
class CatalogDto(
    val mangas: List<MangaDto>,
    private val total: Int,
    private val page: Int,
    private val pageSize: Int,
) {
    val hasNextPage get() = page * pageSize < total
}

@Serializable
class ScanDto(
    val slug: String,
    val name: String,
)

@Serializable
class ScanPageDto(
    val projects: List<ProjectDto>,
)

@Serializable
class ProjectDto(
    private val slug: String,
    private val title: String,
    private val coverImage: String?,
) {
    fun toSManga() = SManga(
        url = slug,
        title = title,
        thumbnailUrl = coverImage,
    )
}

@Serializable
class MangaPageDto(
    val description: String,
    val chapters: List<ChapterDto>,
)

@Serializable
class MangaDto(
    private val slug: String,
    private val title: String,
    private val description: String?,
    private val coverImage: String?,
    private val isAdult: Boolean,
    private val type: String,
    private val status: String,
    private val genres: List<String>,
    private val rating: Double?,
) {
    fun toSManga() = SManga(
        url = slug,
        title = title,
        thumbnailUrl = coverImage,
        status = when (status) {
            "ongoing" -> SManga.Status.ONGOING
            "completed" -> SManga.Status.COMPLETED
            "paused" -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        },
        originalLanguage = comicTypeLanguage(type),
        contentRating = if (isAdult) SManga.ContentRating.Adults else null,
        rating = SManga.Rating.of(rating, max = 10),
        description = MarkdownDescription.Builder().description(description?.takeIf { it != "Sin descripción." }).build(),
        genres = listOfNotNull(
            TYPES.find { it.second == type }?.first,
            "+18".takeIf { isAdult },
        ) + genres,
    )
}

@Serializable
class ChapterDto(
    private val slug: String,
    private val number: Double,
    private val title: String?,
    private val image: String?,
    private val publishedAt: String?,
    private val versions: List<VersionDto>,
) {
    fun toSChapters(mangaSlug: String) = versions.mapIndexed { index, version ->
        SChapter(
            url = "$mangaSlug/$slug" + if (index == 0) "" else "?scan=${version.id}",
            name = buildString {
                append("Capítulo ", number.toString().removeSuffix(".0"))
                if (!title.isNullOrEmpty()) append(": ", title)
            },
            number = number,
            scanlators = listOf(version.scan),
            dateUpload = Instant.tryParse(publishedAt),
            thumbnail = image?.let { SChapter.Thumbnail(it) },
            // Chapters with several versions redirect to the series without scan
            memo = buildJsonObject { if (index == 0) put("scan", version.id) },
        )
    }
}

@Serializable
class VersionDto(
    val id: String,
    val scan: String,
)

@Serializable
class ReaderDto(
    val pages: List<String>,
)
