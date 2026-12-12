package eu.kanade.tachiyomi.extension.tr.hattoriscans

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import keiyoushi.utils.MarkdownDescription
import keiyoushi.utils.parseAs
import keiyoushi.utils.sha256
import keiyoushi.utils.tryParse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.ByteBuffer
import java.util.Base64
import kotlin.time.Instant

@Serializable
class MangaListItemDto(
    @SerialName("_id") val id: String,
    val slug: String,
    val title: String,
    val type: String,
    val status: String,
    val genres: List<GenreDto>,
    val bayesianRating: Float,
    val createdAt: String,
    private val coverImage: String,
) {
    fun toSManga(baseUrl: String) = SManga.create().apply {
        url = slug
        title = this@MangaListItemDto.title
        thumbnailUrl = baseUrl + coverImage
    }
}

@Serializable
class SearchItemDto(
    @SerialName("_id") val id: String,
)

@Serializable
class GenreDto(
    val name: String,
)

@Serializable
class PersonDto(
    val name: String,
)

@Serializable
class MangaDetailsDto(
    private val slug: String,
    private val title: String,
    private val coverImage: String? = null,
    private val description: String? = null,
    private val alternativeTitles: List<String> = emptyList(),
    private val author: String? = null,
    private val artist: String? = null,
    private val authors: List<PersonDto> = emptyList(),
    private val artists: List<PersonDto> = emptyList(),
    private val type: String? = null,
    private val status: String? = null,
    private val genres: List<GenreDto> = emptyList(),
    private val ratingAverage: Float? = null,
    private val ratingCount: Int? = null,
) {
    fun toSManga(baseUrl: String) = SManga.create().apply {
        url = slug
        title = this@MangaDetailsDto.title
        thumbnailUrl = coverImage?.let { baseUrl + it }
        author = authors.joinToString { it.name }.ifBlank { this@MangaDetailsDto.author }
        artist = artists.joinToString { it.name }.ifBlank { this@MangaDetailsDto.artist }
        genre = buildList {
            type?.let { add(it.replaceFirstChar(Char::uppercase)) }
            this@MangaDetailsDto.genres.mapTo(this) { it.name }
        }.joinToString().ifBlank { null }
        description = MarkdownDescription.Builder()
            .rating(ratingAverage?.takeIf { ratingCount != 0 }, max = 5, votes = ratingCount)
            .description(this@MangaDetailsDto.description)
            .altTitles(alternativeTitles, label = "Alternatif isimler")
            .build()
        status = this@MangaDetailsDto.status.toStatus()
    }
}

fun String?.toStatus() = when (this) {
    "ongoing", "current" -> SManga.Status.ONGOING
    "completed" -> SManga.Status.COMPLETED
    "hiatus" -> SManga.Status.ON_HIATUS
    "cancelled" -> SManga.Status.CANCELLED
    else -> SManga.Status.UNKNOWN
}

@Serializable
class ChapterListDto(
    val chapters: List<ChapterDto>,
)

@Serializable
class ChapterDto(
    private val slug: String,
    private val title: String,
    private val subtitle: String? = null,
    private val chapterNumber: Float,
    private val releaseDate: String? = null,
) {
    fun toSChapter(mangaSlug: String) = SChapter.create().apply {
        url = slug
        memo = buildJsonObject { put("manga", mangaSlug) }
        name = if (subtitle.isNullOrBlank()) title else "$title - $subtitle"
        chapterNumber = this@ChapterDto.chapterNumber
        dateUpload = Instant.tryParse(releaseDate)
    }
}

@Serializable
class ChapterPagesDto(
    @SerialName("_id") private val id: String,
    private val chapterImages: List<String>,
    @SerialName("_scPayload") private val scrambledImages: String?,
    @SerialName("_scV") private val scrambleVersion: Int = 1,
) {
    // The reader ships its pages XOR'd with a SHA-256 keystream: key = sha256("salt:version:chapterId"),
    // payload = nonce(8) + tag(8) + data, block i = sha256(key + nonce + i as big-endian u32),
    // tag = sha256(key + nonce + data)[0..8]. Mirrors the site's reader chunk.
    fun imagePaths(): List<String> {
        val payload = scrambledImages ?: return chapterImages
        val raw = Base64.getUrlDecoder().decode(payload.trim())
        val key = "$SCRAMBLE_SALT:$scrambleVersion:$id".sha256()
        val nonce = raw.copyOfRange(0, 8)
        val tag = raw.copyOfRange(8, 16)
        val data = raw.copyOfRange(16, raw.size)
        check((key + nonce + data).sha256().copyOf(8).contentEquals(tag)) { "Page list key mismatch" }
        val stream = (0 until (data.size + 31) / 32).fold(ByteArray(0)) { acc, block ->
            acc + (key + nonce + ByteBuffer.allocate(4).putInt(block).array()).sha256()
        }
        val plain = ByteArray(data.size) { i -> (data[i].toInt() xor stream[i].toInt()).toByte() }
        return plain.decodeToString().parseAs()
    }

    companion object {
        private const val SCRAMBLE_SALT = "hs_anti_scrape_v1_2026_salt_default"
    }
}
