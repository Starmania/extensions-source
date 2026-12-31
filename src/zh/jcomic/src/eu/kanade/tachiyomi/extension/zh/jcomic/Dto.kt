package eu.kanade.tachiyomi.extension.zh.jcomic

import kotlinx.serialization.Serializable

@Serializable
class ReaderDto(val pages: List<PageDto>)

@Serializable
class PageDto(val image: ImageDto)

@Serializable
class ImageDto(val url: String)
