package eu.kanade.tachiyomi.extension.tr.mangatr

import kotlinx.serialization.Serializable

@Serializable
class ChallengeRequestDto(val challenge: String)

@Serializable
class UiSyncInitDto(val c: String, val s: String, val b: Int)

@Serializable
class UiSyncVerifyRequestDto(val a: String, val p: String, val g: String)

@Serializable
class UiSyncVerifyDto(val k: String, val st: Long)

@Serializable
class UiSyncRequestDto(val r: String, val o: Int, val p: Int)

@Serializable
class PanelsDto(val pages: List<PanelDto>)

@Serializable
class PanelDto(val i: Int, val c: List<Int>, val m: Int, val k: Long, val u: String)
