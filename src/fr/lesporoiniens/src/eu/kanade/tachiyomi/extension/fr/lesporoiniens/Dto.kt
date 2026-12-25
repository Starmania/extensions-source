package eu.kanade.tachiyomi.extension.fr.lesporoiniens

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.tryParse
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.Normalizer
import kotlin.time.Instant

@Serializable
class WorksDto(
    val items: List<WorkDto>,
    val total: Int,
)

@Serializable
class WorkDto(
    val slug: String,
    private val title: String,
    private val coverUrl: String?,
) {
    // The extension's URLs come from the title since before the site's 2026 rewrite, which its own slugs don't follow
    val legacyUrl get() = "/" + title.toLegacySlug()

    fun toSManga() = SManga(
        url = legacyUrl,
        title = title,
        thumbnailUrl = coverUrl,
        memo = slugMemo(slug),
    )
}

@Serializable
class WorkDetailsDto(
    val slug: String,
    val type: String,
    private val title: String,
    private val altTitles: List<String>,
    private val coverUrl: String?,
    private val category: String,
    private val status: String,
    private val releaseDate: String?,
    private val author: String?,
    private val artist: String?,
    private val description: String?,
    private val tags: List<String>,
    private val defaultReadingMode: String?,
    private val rating: RatingDto,
    private val favorites: FavoritesDto,
) {
    fun toSManga() = SManga(
        url = "/" + title.toLegacySlug(),
        title = title,
        altTitles = altTitles,
        thumbnailUrl = coverUrl,
        author = author,
        artist = artist,
        status = when (status) {
            "en_cours" -> SManga.Status.ONGOING
            "termine" -> SManga.Status.COMPLETED
            "abandonne" -> SManga.Status.DROPPED
            "en_pause" -> SManga.Status.ON_HIATUS
            "a_venir" -> SManga.Status.UPCOMING
            else -> SManga.Status.UNKNOWN
        },
        rating = rating.toRating(),
        description = MarkdownDescription.Builder().description(description).build(),
        genres = listOf(category.replaceFirstChar(Char::uppercase)) + tags,
        extraInfo = listOf(SManga.ExtraInfo("Année de sortie", releaseDate)),
        stats = SManga.Stats(followers = favorites.count),
        readingMode = if (defaultReadingMode == "webtoon") SManga.ReadingMode.LongStrip else null,
        memo = slugMemo(slug),
    )
}

@Serializable
class RatingDto(
    private val average: Double?,
    private val count: Int,
) {
    fun toRating() = SManga.Rating.of(average, 5, count)
}

@Serializable
class FavoritesDto(
    val count: Long,
)

@Serializable
class ChaptersDto(
    val groups: List<VolumeDto>,
)

@Serializable
class VolumeDto(
    private val volume: String?,
    private val chapters: List<ChapterDto>,
) {
    fun toSChapters(mangaUrl: String, slug: String) = chapters.map { it.toSChapter(mangaUrl, slug, volume) }
}

@Serializable
class ChapterDto(
    private val number: String,
    private val label: String?,
    private val title: String,
    private val publishedAt: String?,
    private val locked: Boolean,
    private val views: Long,
    private val teams: List<TeamDto>,
) {
    fun toSChapter(mangaUrl: String, slug: String, volume: String?) = SChapter(
        url = "$mangaUrl/$number",
        name = buildString {
            if (volume != null) append("Vol. $volume ")
            append(label ?: "Chapitre $number")
            if (title.isNotBlank()) append(" – ${title.trim()}")
        },
        volume = volume?.toIntOrNull(),
        number = number.toDouble(),
        scanlators = teams.map { it.name },
        dateUpload = Instant.tryParse(publishedAt),
        contentAccess = if (locked) SChapter.ContentAccess.Locked else SChapter.ContentAccess.Open,
        stats = SChapter.Stats(views = views),
        memo = slugMemo(slug),
    )
}

@Serializable
class TeamDto(
    val name: String,
)

@Serializable
class PagesDto(
    val pages: List<String>,
)

@Serializable
class TagDto(
    val name: String,
)

internal const val MEMO_SLUG = "slug"

private fun slugMemo(slug: String): JsonObject = buildJsonObject { put(MEMO_SLUG, slug) }

private val diacritics = Regex("""\p{Mn}+""")
private val nonSlugChars = Regex("""[^a-z0-9\s-]""")
private val whitespace = Regex("""\s""")

private fun String.toLegacySlug() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(diacritics, "")
    .replace(nonSlugChars, "")
    .replace(whitespace, "-")
