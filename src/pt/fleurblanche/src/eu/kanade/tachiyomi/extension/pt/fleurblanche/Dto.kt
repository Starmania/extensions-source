package eu.kanade.tachiyomi.extension.pt.fleurblanche

import keiyoushi.source.model.MangasPage
import keiyoushi.source.model.Page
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
class WorksDto(
    private val items: List<WorkSummaryDto>,
    private val page: Int,
    private val totalPages: Int,
) {
    fun toMangasPage() = MangasPage(items.map { it.toSManga() }, page < totalPages)
}

@Serializable
class WorkSummaryDto(
    private val slug: String,
    private val title: String,
    private val cover: String?,
) {
    fun toSManga() = SManga(url = slug, title = title, thumbnailUrl = cover)
}

@Serializable
class WorkDto(
    private val slug: String,
    private val title: String,
    private val cover: String?,
    private val banner: String?,
    private val type: String,
    private val status: String,
    private val scan: String?,
    private val genres: List<String>,
    private val synopsis: String,
    private val rating: Double,
    private val ratingCount: Int,
    private val views: Long,
    private val author: String,
    private val artist: String,
    private val year: Int,
    private val chapters: List<ChapterDto>,
) {
    fun toSManga() = SManga(
        url = slug,
        title = title,
        thumbnailUrl = cover,
        banner = banner,
        author = author.ifEmpty { null },
        artist = artist.ifEmpty { null },
        status = when (status) {
            "Em andamento" -> SManga.Status.ONGOING
            "Completo" -> SManga.Status.COMPLETED
            "Hiato" -> SManga.Status.ON_HIATUS
            else -> SManga.Status.UNKNOWN
        },
        originalLanguage = comicTypeLanguage(type),
        rating = if (ratingCount > 0) SManga.Rating.of(rating, 5, ratingCount) else null,
        stats = SManga.Stats(views = views),
        description = MarkdownDescription.Builder().description(synopsis).build(),
        genres = genres + type,
        extraInfo = if (year > 0) listOf(SManga.ExtraInfo("Ano", year.toString())) else emptyList(),
    )

    fun toSChapters() = chapters.map { it.toSChapter(slug, scan) }
}

@Serializable
class ChapterDto(
    private val number: Double,
    private val slug: String,
    private val label: String?,
    private val title: String?,
    private val publishedAt: String?,
) {
    fun toSChapter(mangaSlug: String, scan: String?) = SChapter(
        url = slug,
        name = listOfNotNull(label ?: "Capítulo ${number.toString().removeSuffix(".0")}", title).distinct().joinToString(" - "),
        number = number,
        scanlators = listOfNotNull(scan),
        dateUpload = Instant.tryParse(publishedAt),
        memo = buildJsonObject { put("mangaPath", "/manga/$mangaSlug/") },
    )
}

@Serializable
class ChapterPagesDto(private val pages: List<PageDto>) {
    fun toPages() = pages.mapIndexed { index, page -> Page(index, imageUrl = page.src) }
}

@Serializable
class PageDto(val src: String)

@Serializable
class GenreDto(val name: String, val slug: String)
