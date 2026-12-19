package com.digitalwardrobe.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64

class AppApi(
    private val siteUrl: String,
    private val auth: SupabaseAuth,
    private val client: OkHttpClient = OkHttpClient(),
) {
    suspend fun <T> call(functionName: String, input: JsonElement, session: Session, decode: (JsonElement) -> T): Pair<T, Session> = withContext(Dispatchers.IO) {
        var current = auth.freshSession(session)
        var retried = false
        while (true) {
            val envelope = buildJsonObject { put("data", input) }
            val request = Request.Builder().url(siteUrl.trimEnd('/') + "/api/app/$functionName")
                .header("Authorization", "Bearer ${current.accessToken}")
                .post(appJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), envelope)
                    .toRequestBody("application/json; charset=utf-8".toMediaType())).build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 && !retried) {
                    current = auth.refresh(current.refreshToken).also(auth::saveSession)
                    retried = true
                } else {
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw ApiException(response.code, appError(text))
                    val result = appJson.parseToJsonElement(text).jsonObject["result"] ?: throw ApiException(response.code, "Missing result")
                    return@withContext decode(result) to current
                }
            }
        }
        @Suppress("UNREACHABLE_CODE") throw IllegalStateException("Unreachable")
    }

    suspend fun listItems(category: String, query: String?, session: Session): Pair<List<ClosetItem>, Session> {
        val input = buildJsonObject { put("category", category); if (!query.isNullOrBlank()) put("q", query) }
        return call("listItems", input, session) { appJson.decodeFromJsonElement(ListSerializer(ClosetItem.serializer()), it) }
    }

    suspend fun updateItem(id: String, name: String, category: String, color: String, session: Session): Pair<ClosetItem, Session> =
        call("updateItem", buildJsonObject { put("id", id); put("name", name); put("category", category); put("color", color) }, session) {
            appJson.decodeFromJsonElement(ClosetItem.serializer(), it)
        }

    suspend fun deleteItem(id: String, session: Session): Pair<JsonElement, Session> =
        call("deleteItem", buildJsonObject { put("id", id) }, session) { it }

    suspend fun deleteAccount(session: Session): Pair<JsonElement, Session> =
        call("deleteAccount", buildJsonObject { put("confirm", "DELETE") }, session) { it }

    suspend fun createManualItem(input: ManualItemInput, session: Session): Pair<ClosetItem, Session> =
        call("createManualItem", buildJsonObject {
            put("name", input.name); put("category", input.category); put("color", input.color)
            putJsonArray("colors") { add(buildJsonObject { put("hex", input.color); put("share", 1) }) }
            input.imagePath?.let { put("imagePath", it) }
        }, session) { appJson.decodeFromJsonElement(ClosetItem.serializer(), it) }

    suspend fun aiStatus(session: Session): Pair<AiStatus, Session> =
        call("aiStatus", buildJsonObject {}, session) { appJson.decodeFromJsonElement(AiStatus.serializer(), it) }

    // Pieces without a clean AI picture get one requested again (the website does the same on each closet visit).
    suspend fun catchUpCleanPictures(session: Session): Pair<JsonElement, Session> = call("catchUpCleanPictures", buildJsonObject {}, session) { it }

    suspend fun analyzeSkinTone(jpeg: ByteArray, session: Session): Pair<SkinToneProfile, Session> =
        call("analyzeSkinTone", buildJsonObject {
            put("photoBase64", Base64.getEncoder().encodeToString(jpeg))
            put("mime", "image/jpeg")
        }, session) { appJson.decodeFromJsonElement(SkinToneProfile.serializer(), it) }

    suspend fun getSkinTone(session: Session): Pair<SkinToneProfile?, Session> =
        call("getSkinTone", buildJsonObject {}, session) {
            if (it is kotlinx.serialization.json.JsonNull) null else appJson.decodeFromJsonElement(SkinToneProfile.serializer(), it)
        }

    suspend fun shopSuggestions(session: Session): Pair<ShopSuggestions, Session> =
        call("shopSuggestions", buildJsonObject {}, session) {
            appJson.decodeFromJsonElement(ShopSuggestions.serializer(), it)
        }

    suspend fun clearSkinTone(session: Session): Pair<Boolean, Session> =
        call("clearSkinTone", buildJsonObject {}, session) { it.jsonObject["cleared"]?.toString()?.toBooleanStrictOrNull() ?: false }

    suspend fun beginAppUpload(photoPath: String, session: Session): Pair<BeginUploadResult, Session> =
        call("beginAppUpload", buildJsonObject { put("photoPath", photoPath) }, session) { result ->
            val obj = result.jsonObject
            BeginUploadResult(
                uploadId = obj["uploadId"]?.toString()?.trim('"') ?: throw ApiException(200, "Missing upload ID"),
                photoPath = obj["photoPath"]?.toString()?.trim('"') ?: photoPath,
                duplicate = obj["duplicate"]?.toString()?.toBooleanStrictOrNull() ?: false,
                candidates = obj["candidates"]?.let { appJson.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(JsonObject.serializer()), it) }.orEmpty(),
            )
        }

    suspend fun saveCandidates(uploadId: String, photoPath: String, items: List<JsonObject>, session: Session): Pair<JsonElement, Session> =
        call("saveCandidates", buildJsonObject {
            put("uploadId", uploadId)
            put("photoPath", photoPath)
            put("items", JsonArray(items))
        }, session) { it }

    suspend fun getCalendarMonth(month: String, session: Session): Pair<CalendarMonth, Session> = call("getCalendarMonth", buildJsonObject { put("month", month) }, session) {
        appJson.decodeFromJsonElement(CalendarMonth.serializer(), it)
    }
    suspend fun planDay(day: CalendarDay, session: Session): Pair<CalendarDay, Session> = call("planDay", planInput(day), session) {
        appJson.decodeFromJsonElement(CalendarDay.serializer(), it)
    }
    suspend fun clearDay(date: String, session: Session): Pair<Boolean, Session> = call("clearDay", buildJsonObject { put("date", date) }, session) { true }
    suspend fun suggestForDay(date: String, top: String? = null, bottom: String? = null, exclude: List<String> = emptyList(), session: Session): Pair<DaySuggestion, Session> = call("suggestForDay", buildJsonObject {
        put("date", date); top?.let { put("top", it) }; bottom?.let { put("bottom", it) }
        if (exclude.isNotEmpty()) putJsonArray("exclude") { exclude.forEach(::add) }
    }, session) { appJson.decodeFromJsonElement(DaySuggestion.serializer(), it) }
    suspend fun planWeek(start: String, seed: Int, mode: String, session: Session): Pair<WeekPlan, Session> = call("planWeek", buildJsonObject { put("start", start); put("seed", seed); put("mode", mode) }, session) {
        appJson.decodeFromJsonElement(WeekPlan.serializer(), it)
    }
    suspend fun savePlans(days: List<CalendarDay>, session: Session): Pair<JsonElement, Session> = call("savePlans", buildJsonObject {
        putJsonArray("days") { days.forEach { day -> add(planInput(day)) } }
    }, session) { it }
    suspend fun markWorn(date: String, today: String, session: Session): Pair<String, Session> = call("markWorn", buildJsonObject { put("date", date); put("today", today) }, session) {
        it.jsonObject["wearId"]?.toString()?.trim('"') ?: throw ApiException(200, "Missing wear ID")
    }
    suspend fun deleteWear(id: String, session: Session): Pair<JsonElement, Session> = call("deleteWear", buildJsonObject { put("id", id) }, session) { it }

    suspend fun listWears(session: Session): Pair<List<WearEventDto>, Session> = call("listWears", buildJsonObject {}, session) {
        appJson.decodeFromJsonElement(ListSerializer(WearEventDto.serializer()), it)
    }

    suspend fun logWear(itemIds: List<String>, wornOn: String, session: Session): Pair<WearEventDto, Session> = call("logWear", buildJsonObject {
        putJsonArray("itemIds") { itemIds.forEach(::add) }; put("wornOn", wornOn)
    }, session) { appJson.decodeFromJsonElement(WearEventDto.serializer(), it) }

    suspend fun wearStats(session: Session): Pair<WearStats, Session> = call("wearStats", buildJsonObject {}, session) {
        appJson.decodeFromJsonElement(WearStats.serializer(), it)
    }

    suspend fun listOutfits(session: Session): Pair<List<OutfitDto>, Session> =
        call("listOutfits", buildJsonObject {}, session) {
            appJson.decodeFromJsonElement(ListSerializer(OutfitDto.serializer()), it)
        }

    suspend fun createOutfit(name: String, itemIds: List<String>, session: Session): Pair<OutfitDto, Session> =
        call("createOutfit", buildJsonObject {
            put("name", name)
            putJsonArray("itemIds") { itemIds.forEach(::add) }
        }, session) { appJson.decodeFromJsonElement(OutfitDto.serializer(), it) }

    suspend fun deleteOutfit(id: String, session: Session): Pair<JsonElement, Session> =
        call("deleteOutfit", buildJsonObject { put("id", id) }, session) { it }

    suspend fun scoreCombo(itemIds: List<String>, session: Session): Pair<OutfitScoreResult, Session> =
        call("scoreCombo", buildJsonObject {
            putJsonArray("itemIds") { itemIds.forEach(::add) }
        }, session) { appJson.decodeFromJsonElement(OutfitScoreResult.serializer(), it) }

    suspend fun recommendOutfits(limit: Int = 5, session: Session): Pair<OutfitRecommendations, Session> =
        call("recommendOutfits", buildJsonObject { put("limit", limit) }, session) {
            appJson.decodeFromJsonElement(OutfitRecommendations.serializer(), it)
        }

    private fun planInput(day: CalendarDay) = buildJsonObject {
        put("date", day.date); day.top?.let { put("top", it.id) }; day.bottom?.let { put("bottom", it.id) }
        day.shoes?.let { put("shoes", it.id) }; day.accessory?.let { put("accessory", it.id) }
    }
}

data class BeginUploadResult(
    val uploadId: String,
    val photoPath: String,
    val duplicate: Boolean,
    val candidates: List<JsonObject>,
)

private fun appError(body: String): String = try {
    appJson.parseToJsonElement(body).jsonObject["error"]?.toString()?.trim('"') ?: "Request failed"
} catch (_: Exception) { body.ifBlank { "Request failed" } }
