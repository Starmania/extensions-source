package eu.kanade.tachiyomi.extension.tr.hayalistic

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.tryParse
import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import kotlin.time.Instant

@Serializable
class SeriesListDto(
    val items: List<SeriesDto>,
    val pagination: PaginationDto,
)

@Serializable
class PaginationDto(
    val page: Int,
    val pages: Int,
)

@Serializable
class SeriesDetailsDto(
    val item: SeriesDto,
)

@Serializable
class SeriesDto(
    private val slug: String,
    private val title: String,
    private val alternativeTitles: List<String>,
    private val description: String?,
    private val coverUrl: String?,
    private val status: String,
    private val type: String,
    private val rating: RatingDto,
    private val genres: List<NameDto>,
    private val authors: List<NameDto>,
    private val artists: List<NameDto>,
) {
    // Novels are text chapters with no page images.
    val isNovel get() = type == "novel"

    fun toSManga(baseUrl: String) = SManga(
        url = "/series/$slug",
        title = title,
        thumbnailUrl = coverUrl,
        author = authors.joinToString { it.name }.ifEmpty { null },
        artist = artists.joinToString { it.name }.ifEmpty { null },
        genre = genres.joinToString { it.name }.ifEmpty { null },
        status = when (status) {
            "ongoing" -> SManga.Status.ONGOING
            "completed" -> SManga.Status.COMPLETED
            "hiatus" -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        },
        description = MarkdownDescription.Builder()
            .rating(rating.average, votes = rating.count)
            .separator()
            .description(description?.let { Jsoup.parseBodyFragment(it, baseUrl).body() }, keepNewlines = true)
            .altTitles(alternativeTitles, "Alternatif Adlar")
            .build(),
    )
}

@Serializable
class RatingDto(
    val average: Double?,
    val count: Int,
)

@Serializable
class NameDto(
    val name: String,
)

@Serializable
class ChapterListDto(
    val items: List<ChapterDto>,
    val hasMore: Boolean,
)

@Serializable
class ChapterDto(
    private val id: String,
    private val number: Float,
    private val displayNumber: String,
    private val title: String?,
    private val publishedAt: String,
) {
    fun toSChapter(seriesSlug: String) = SChapter(
        url = "/series/$seriesSlug/chapter/id-$id",
        name = title?.takeIf { it != displayNumber }?.let { "$displayNumber - $it" } ?: displayNumber,
        chapterNumber = number,
        dateUpload = Instant.tryParse(publishedAt),
    )
}

@Serializable
class ChapterPagesDto(
    val item: ChapterContentDto,
)

@Serializable
class ChapterContentDto(
    val pages: List<PageDto>,
)

@Serializable
class PageDto(
    val imageUrl: String,
)
