package com.digitalwardrobe.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

val appJson = Json { ignoreUnknownKeys = true; isLenient = true }

@Serializable
data class User(val id: String, val email: String? = null)

@Serializable
data class Session(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    val user: User,
    val expiresAtMillis: Long = System.currentTimeMillis() + expiresIn * 1000,
)

@Serializable
data class ClosetColor(val hex: String, val share: Double? = null)

@Serializable
data class ManualItemInput(val name: String, val category: String, val color: String, val imagePath: String? = null)

@Serializable
data class ClosetItem(
    val id: String,
    val name: String,
    val category: String,
    val imagePath: String = "",
    val completedPath: String? = null,
    val color: String? = null,
    val colors: List<ClosetColor>? = null,
    val bytes: Long? = null,
    val uploadId: String? = null,
    val isManual: Boolean = false,
    val createdAt: String? = null,
    val colourFit: String? = null,
)

@Serializable
data class SkinToneColour(val hex: String, val name: String)

@Serializable
data class SkinToneProfile(
    @SerialName("skin_hex") val skinHex: String,
    @SerialName("tone_label") val toneLabel: String? = null,
    val depth: String,
    val undertone: String,
    val best: List<SkinToneColour> = emptyList(),
    val avoid: List<SkinToneColour> = emptyList(),
    val neutrals: List<SkinToneColour> = emptyList(),
    val summary: String,
    @SerialName("analyzedAt") val analyzedAt: String,
)

@Serializable
data class ShopSuggestion(
    val id: String,
    val label: String,
    val category: String,
    val hex: String,
    val url: String,
    val isAffiliate: Boolean,
    val reason: String,
)

@Serializable
data class ShopLink(
    val label: String,
    val url: String,
)

@Serializable
data class ShopSuggestions(
    val suggestions: List<ShopSuggestion> = emptyList(),
    val general: ShopLink? = null,
    val disclosure: String = "",
)

@Serializable
data class CalendarItem(val id: String, val name: String, val category: String, val color: String? = null,
    val imagePath: String = "", val completedPath: String? = null, val colourFit: String? = null)
@Serializable
data class OutfitScore(val score: Int, val verdict: String? = null, val notes: List<String> = emptyList())
@Serializable
data class CalendarDay(val date: String, val top: CalendarItem? = null, val bottom: CalendarItem? = null,
    val shoes: CalendarItem? = null, val accessory: CalendarItem? = null, val worn: Boolean = false,
    val score: kotlinx.serialization.json.JsonElement? = null, val from: String = "new")
@Serializable
data class CalendarMonth(val month: String, val days: List<CalendarDay> = emptyList(), val lastWorn: Map<String, String> = emptyMap())
@Serializable
data class DaySuggestion(val top: CalendarItem? = null, val bottom: CalendarItem? = null,
    val shoes: CalendarItem? = null, val accessory: CalendarItem? = null, val score: Int? = null,
    val reasons: List<String> = emptyList(), val warnings: List<String> = emptyList())
@Serializable
data class WeekPlan(val days: List<CalendarDay> = emptyList(), val notice: String? = null)

@Serializable
data class OutfitItemDto(
    val itemId: String? = null,
    val name: String = "Piece",
    val available: Boolean = false,
    val imagePath: String? = null,
)

@Serializable
data class OutfitDto(
    val id: String,
    val name: String,
    val createdAt: String = "",
    val items: List<OutfitItemDto> = emptyList(),
    val score: Int? = null,
)

@Serializable
data class OutfitSuggestionItem(
    val id: String,
    val name: String = "Piece",
    val category: String = "other",
    val imagePath: String? = null,
)

@Serializable
data class OutfitSuggestion(
    val items: List<OutfitSuggestionItem> = emptyList(),
    val score: Int = 0,
    val verdict: String = "workable",
    val notes: List<String> = emptyList(),
)

@Serializable
data class OutfitRecommendations(
    val suggestions: List<OutfitSuggestion> = emptyList(),
    val guidance: String? = null,
)

@Serializable
data class OutfitScoreResult(
    val score: Int = 0,
    val verdict: String = "workable",
    val notes: List<String> = emptyList(),
)

@Serializable
data class WearItemDto(
    val itemId: String? = null,
    val name: String,
    val available: Boolean = false,
    val imagePath: String? = null,
)

@Serializable
data class WearEventDto(
    val id: String,
    val wornOn: String,
    val outfitId: String? = null,
    val createdAt: String = "",
    val items: List<WearItemDto> = emptyList(),
    val alreadyRecorded: Boolean = false,
)

@Serializable
data class WearStats(val counts: Map<String, Int> = emptyMap(), val lastWorn: Map<String, String> = emptyMap())

class ApiException(val statusCode: Int, override val message: String) : Exception(message)

@Serializable
data class AiStatus(
    val status: String,
    val reason: String? = null,
    val since: String? = null,
)

@Serializable
data class LaptopCutout(
    val items: List<CutoutItem>,
    val notice: String? = null,
    val seconds: Double? = null,
)

@Serializable
data class CutoutItem(
    val name: String,
    val category: String,
    val color: String,
    val confidence: Double? = null,
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("png_base64") val pngBase64: String,
    @SerialName("flatlay_id") val flatlayId: String? = null,
    @SerialName("is_flatlay") val isFlatlay: Boolean = false,
)

sealed interface PictureStatus {
    data object Pending : PictureStatus
    data class Ready(val png: ByteArray) : PictureStatus
    data object Failed : PictureStatus
}

@Serializable
data class UploadCandidate(
    val name: String,
    val category: String,
    val color: String,
    val colors: List<ClosetColor>,
    val cutoutPath: String,
    val flatlayId: String? = null,
)

data class UploadDraft(
    val uploadId: String,
    val photoPath: String,
    val candidates: List<JsonObject>,
    val notice: String? = null,
    val duplicate: Boolean = false,
)
