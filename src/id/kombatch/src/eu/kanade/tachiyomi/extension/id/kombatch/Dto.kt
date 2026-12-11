package eu.kanade.tachiyomi.extension.id.kombatch

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.tryParse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.time.Instant

@Serializable
class SeriesListDto(
    val items: List<SeriesDto>,
    val totalPages: Int,
)

@Serializable
class SeriesDetailsDto(
    val series: SeriesDto,
    val chapters: List<ChapterDto>,
)

@Serializable
class SeriesDto(
    private val slug: String,
    private val title: String,
    @SerialName("alt_title") private val altTitle: String?,
    @SerialName("cover_image") private val coverImage: String?,
    private val status: String?,
    private val type: String?,
    private val author: String?,
    private val genres: String?,
    private val artist: String?,
    private val synopsis: String?,
) {
    fun toSManga(baseUrl: String) = SManga(
        url = slug,
        title = title,
        thumbnailUrl = coverImage?.let { baseUrl.toHttpUrl().resolve(it)?.toString() },
        author = author.known(),
        artist = artist.known(),
        status = when (status) {
            "Ongoing" -> SManga.Status.ONGOING
            "Completed" -> SManga.Status.COMPLETED
            "Hiatus" -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        },
        genre = (listOfNotNull(type) + genres?.split(",").orEmpty())
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString()
            .ifEmpty { null },
        description = buildString {
            synopsis?.takeIf(String::isNotBlank)?.let(::append)
            altTitle?.takeIf(String::isNotBlank)?.let {
                if (isNotEmpty()) append("\n\n")
                append("Judul alternatif: ", it)
            }
        }.ifEmpty { null },
    )

    // The site fills unknown credits with "-" or "N/A"
    private fun String?.known() = this?.takeUnless { it.isBlank() || it == "-" || it == "N/A" }
}

@Serializable
class ChapterDto(
    @SerialName("chapter_number") private val chapterNumber: String,
    private val title: String,
    @SerialName("published_at") private val publishedAt: String?,
) {
    fun toSChapter(seriesSlug: String) = SChapter(
        url = "$seriesSlug/$chapterNumber",
        name = title,
        chapterNumber = NUMBER_REGEX.find(chapterNumber)?.value?.toFloatOrNull() ?: -1f,
        dateUpload = Instant.tryParse(publishedAt),
    )

    companion object {
        private val NUMBER_REGEX = Regex("""\d+(?:\.\d+)?""")
    }
}

@Serializable
class ReaderDto(
    val chapter: ReaderChapterDto,
)

@Serializable
class ReaderChapterDto(
    val images: List<String>,
)

@Serializable
class BootstrapDto(
    val genres: List<GenreDto>,
)

@Serializable
class GenreDto(
    val name: String,
)
