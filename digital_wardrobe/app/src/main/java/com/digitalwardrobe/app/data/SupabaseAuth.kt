package com.digitalwardrobe.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class SupabaseAuth(
    private val baseUrl: String,
    private val publishableKey: String,
    private val client: OkHttpClient = OkHttpClient(),
    context: Context? = null,
) {
    private val preferences = context?.applicationContext?.getSharedPreferences("digital_wardrobe_session", Context.MODE_PRIVATE)
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun signIn(email: String, password: String): Session = withContext(Dispatchers.IO) {
        requestSession("/auth/v1/token?grant_type=password", buildJsonObject {
            put("email", email); put("password", password)
        })
    }

    suspend fun verifyMagicLink(tokenHash: String): Session = withContext(Dispatchers.IO) {
        requestSession("/auth/v1/verify", buildJsonObject {
            put("type", "magiclink"); put("token_hash", tokenHash)
        })
    }

    fun savePendingAuthState(state: String) {
        preferences?.edit()?.putString("pending_auth_state", state)?.apply()
    }

    fun pendingAuthState(): String? = preferences?.getString("pending_auth_state", null)

    fun clearPendingAuthState() { preferences?.edit()?.remove("pending_auth_state")?.apply() }

    suspend fun refresh(refreshToken: String): Session = withContext(Dispatchers.IO) {
        requestSession("/auth/v1/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", refreshToken) })
    }

    suspend fun signOut(session: Session) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(baseUrl.trimEnd('/') + "/auth/v1/logout")
            .header("apikey", publishableKey).header("Authorization", "Bearer ${session.accessToken}")
            .post("{}".toRequestBody(jsonMedia)).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, response.errorText())
        }
        clearSession()
    }

    suspend fun changePassword(session: Session, password: String, currentPassword: String) = withContext(Dispatchers.IO) {
        val body = buildJsonObject { put("password", password); put("current_password", currentPassword) }
        val request = Request.Builder().url(baseUrl.trimEnd('/') + "/auth/v1/user")
            .header("apikey", publishableKey).header("Authorization", "Bearer ${session.accessToken}")
            .put(kotlinx.serialization.json.Json.encodeToString(JsonObject.serializer(), body).toRequestBody(jsonMedia)).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, response.errorText())
        }
    }

    suspend fun freshSession(session: Session): Session = withContext(Dispatchers.IO) {
        if (session.expiresAtMillis - System.currentTimeMillis() <= 60_000L) refresh(session.refreshToken).also(::saveSession) else session
    }

    suspend fun restoreSession(): Session? = withContext(Dispatchers.IO) {
        val encoded = preferences?.getString("session", null) ?: return@withContext null
        try {
            kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString<Session>(encoded)
                .let { freshSession(it).also(::saveSession) }
        } catch (_: Exception) { clearSession(); null }
    }

    fun saveSession(session: Session) {
        preferences?.edit()?.putString("session", kotlinx.serialization.json.Json.encodeToString(Session.serializer(), session))?.apply()
    }
    fun clearSession() { preferences?.edit()?.remove("session")?.apply() }

    private fun requestSession(path: String, body: JsonObject): Session {
        val request = Request.Builder().url(baseUrl.trimEnd('/') + path)
            .header("apikey", publishableKey)
            .post(kotlinx.serialization.json.Json.encodeToString(JsonObject.serializer(), body).toRequestBody(jsonMedia)).build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiException(response.code, errorMessage(text))
            val session = appJson.decodeFromString<Session>(text)
            saveSession(session)
            return session
        }
    }
}

internal fun okhttp3.Response.errorText(): String = body?.string()?.let(::errorMessage).orEmpty().ifBlank { "Request failed" }
internal fun errorMessage(body: String): String = try {
    val obj = appJson.parseToJsonElement(body).jsonObject
    obj["error_description"]?.toString()?.trim('"') ?: obj["msg"]?.toString()?.trim('"') ?: obj["message"]?.toString()?.trim('"') ?: obj["error"]?.toString()?.trim('"') ?: "Request failed"
} catch (_: Exception) { body.ifBlank { "Request failed" } }
