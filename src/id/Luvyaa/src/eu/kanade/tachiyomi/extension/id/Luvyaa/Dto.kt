@file:Suppress("ktlint:standard:package-name")

package eu.kanade.tachiyomi.extension.id.Luvyaa

import keiyoushi.source.model.SChapter
import kotlinx.serialization.Serializable
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@Serializable
class ResultDto<T>(
    val data: T,
)

@Serializable
class ChapterListDto(
    val items: List<ChapterDto>,
    val hasMore: Boolean,
)

@Serializable
class ChapterDto(
    private val publicId: String,
    private val chapterNumber: String,
    private val title: String?,
    private val createdAt: String,
    private val isPremium: Boolean,
    private val freeAt: String?,
) {
    fun toSChapter(): SChapter {
        val number = chapterNumber.toDouble().toString().removeSuffix(".0")
        val created = Instant.parse(createdAt)
        // The site's reader frees a premium chapter three days after release unless it says otherwise
        val unlockAt = if (isPremium) freeAt?.let(Instant::parse) ?: (created + 3.days) else null
        return SChapter(
            url = publicId,
            name = if (title.isNullOrBlank()) "Chapter $number" else "Chapter $number - $title",
            number = chapterNumber.toDouble(),
            dateUpload = created.toEpochMilliseconds(),
            contentAccess = if (unlockAt != null && unlockAt > Clock.System.now()) {
                SChapter.ContentAccess.Scheduled(unlockAt)
            } else {
                SChapter.ContentAccess.Open
            },
        )
    }
}

// The reader API answers an error with a 4xx and this body
@Serializable
class ReaderResultDto(
    val data: ImageListDto?,
    val error: ErrorDto?,
)

@Serializable
class ErrorDto(
    val code: String,
    val message: String,
)

@Serializable
class ImageListDto(
    val images: List<ImageDto>,
)

@Serializable
class ImageDto(
    val pageNumber: Int,
    val url: String,
)
