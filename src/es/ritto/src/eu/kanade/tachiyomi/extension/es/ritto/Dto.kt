package eu.kanade.tachiyomi.extension.es.ritto

import keiyoushi.source.model.SChapter
import keiyoushi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
class CatalogDto(
    val obras: List<WorkDto>,
    val total: Int,
    val porTanda: Int,
)

@Serializable
class ScanWorksDto(
    val obras: List<WorkDto>,
)

@Serializable
class WorkDto(
    private val titulo: String,
    private val href: String,
    private val portada: String?,
    private val tipo: String,
) {
    // Text novels, listed with the comics on the site; the catalogue spells it "NOVELA", scan pages "Novela"
    fun isNovel() = tipo.equals("Novela", ignoreCase = true)

    fun toSManga() = SManga(url = href, title = titulo, thumbnailUrl = portada)
}

fun List<WorkDto>.toSMangas() = filterNot { it.isNovel() }.map { it.toSManga() }

@Serializable
class ChapterListDto(
    val filas: List<ChapterRowDto>,
)

// One row per chapter number, one version per scan
@Serializable
class ChapterRowDto(
    private val numero: Double,
    private val etiqueta: String,
    private val titulo: String?,
    private val versiones: List<ChapterVersionDto>,
) {
    fun toSChapters() = versiones.map { version ->
        SChapter(
            url = version.href,
            name = listOfNotNull(etiqueta, titulo).joinToString(" - ")
                .let { if (version.bloqueo != null) "🔒 $it" else it },
            number = numero,
            scanlators = listOf(version.scan) + version.con,
            dateUpload = version.iso.toEpochMilliseconds(),
        )
    }
}

@Serializable
class ChapterVersionDto(
    val href: String,
    val scan: String,
    val con: List<String>,
    val iso: Instant,
    val bloqueo: String?,
)

@Serializable
class ReaderDto(
    val servidores: List<ServerDto>,
)

@Serializable
class ServerDto(
    val paginas: List<String>,
)

@Serializable
class FilterDataDto(
    val generos: List<FilterOptionDto>,
    val categorias: List<FilterOptionDto>,
    private val etiquetas: List<FilterOptionDto>,
) {
    // "Novela Original" lists only text novels
    fun labels() = etiquetas.filter { it.slug != "novela-original" }
}

@Serializable
class FilterOptionDto(
    val slug: String,
    private val nombre: String,
) {
    fun toOption() = nombre to slug
}
