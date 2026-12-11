package eu.kanade.tachiyomi.extension.tr.okutoon

import keiyoushi.source.model.SManga
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
class SeriesListResponse(
    val data: List<SeriesDto>,
    private val meta: ListMetaDto,
) {
    val hasNextPage get() = meta.page < meta.totalPages
}

@Serializable
class ListMetaDto(
    val page: Int,
    @SerialName("total_pages") val totalPages: Int,
)

@Serializable
class SeriesDto(
    private val slug: String,
    private val title: String,
    @SerialName("cover_url") private val coverUrl: String? = null,
) {
    fun toSManga() = SManga.create().apply {
        url = "/$slug"
        title = this@SeriesDto.title
        thumbnailUrl = coverUrl
    }
}

@Serializable
class CategoriesResponse(val data: List<CategoryDto>)

@Serializable
class CategoryDto(
    val name: String,
    val slug: String,
)
