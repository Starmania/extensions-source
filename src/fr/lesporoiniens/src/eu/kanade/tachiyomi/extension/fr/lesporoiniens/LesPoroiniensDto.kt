package eu.kanade.tachiyomi.extension.fr.lesporoiniens

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.tryParse
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
class WorksPage(
    val items: List<WorkDto>,
    private val total: Int,
    private val page: Int,
    private val limit: Int,
) {
    val hasNextPage get() = page * limit < total
}

@Serializable
class WorkDto(
    val slug: String,
    val title: String,
    private val coverUrl: String?,
    private val altTitles: List<String>?,
    private val author: String?,
    private val artist: String?,
    private val description: String?,
    private val tags: List<String>?,
    private val status: String,
) {
    fun toSManga() = SManga(
        url = slug,
        title = title,
        thumbnailUrl = coverUrl,
    )

    fun toDetailedSManga() = SManga(
        url = slug,
        title = title,
        altTitles = altTitles.orEmpty(),
        thumbnailUrl = coverUrl,
        author = author,
        artist = artist,
        description = description,
        genres = tags.orEmpty(),
        status = when (status) {
            "en_cours" -> SManga.Status.ONGOING
            "termine" -> SManga.Status.COMPLETED
            "en_pause" -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        },
    )
}

@Serializable
class ChaptersResponse(
    val groups: List<ChapterGroup>,
)

@Serializable
class ChapterGroup(
    private val volume: String?,
    private val chapters: List<ChapterDto>,
) {
    fun toSChapters(slug: String) = chapters.map { it.toSChapter(slug, volume) }
}

@Serializable
class ChapterDto(
    private val number: String,
    private val label: String?,
    private val title: String?,
    private val publishedAt: String,
    private val locked: Boolean,
    private val vipUntil: String?,
    private val views: Long?,
    private val teams: List<TeamDto>,
) {
    fun toSChapter(slug: String, volume: String?) = SChapter(
        url = "$slug/$number",
        name = buildString {
            if (volume != null) append("Vol. $volume ")
            append(label ?: "Ch. $number")
            if (!title.isNullOrBlank()) append(" – $title")
        },
        volume = volume?.toIntOrNull(),
        number = number.toDoubleOrNull(),
        scanlators = teams.map { it.name },
        dateUpload = Instant.tryParse(publishedAt),
        contentAccess = when {
            vipUntil != null -> SChapter.ContentAccess.Scheduled(Instant.parse(vipUntil))
            locked -> SChapter.ContentAccess.Locked
            else -> SChapter.ContentAccess.Open
        },
        stats = SChapter.Stats(views = views),
    )
}

@Serializable
class TeamDto(
    val name: String,
)

@Serializable
class ChapterPagesDto(
    val pages: List<String>,
)
