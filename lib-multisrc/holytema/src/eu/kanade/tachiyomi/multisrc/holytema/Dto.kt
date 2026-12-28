package eu.kanade.tachiyomi.multisrc.holytema

import keiyoushi.utils.aesDecrypt
import keiyoushi.utils.parseAs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64

@Serializable
class AjaxDto<T>(val data: T)

@Serializable
class ArchiveDto(
    val content: String,
    private val pagination: String?,
) {
    val hasNextPage get() = pagination?.contains("next page-numbers") == true
}

@Serializable
class GenreDto(val name: String, val slug: String)

@Serializable
class ReaderDto(
    @SerialName("chapter_id") val chapterId: Long,
    @SerialName("load_time") val loadTime: Long,
    @SerialName("page_token") val pageToken: String,
)

@Serializable
class AjaxVarsDto(val nonce: String)

@Serializable
class ImagesDto(
    @SerialName("l") private val links: List<String>,
    @SerialName("o") private val order: String,
    @SerialName("k") private val chapterKey: String,
) {
    /**
     * Page links, with [chapterKey] in the fragment for the page interceptor. The site shuffles them and mixes in decoys,
     * which [order] leaves out.
     */
    val pageUrls: List<String>
        get() = Base64.decode(order).aesDecrypt(readerCipher("sira", chapterKey)).decodeToString()
            .parseAs<List<Int>>()
            .map { "${links[it]}#$chapterKey" }
}
