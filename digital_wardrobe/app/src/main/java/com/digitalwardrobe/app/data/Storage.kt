package com.digitalwardrobe.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap

class Storage(
    private val supabaseUrl: String,
    private val publishableKey: String,
    private val client: OkHttpClient = OkHttpClient(),
    private val auth: SupabaseAuth? = null,
) {
    private data class Cached(val url: String, val expiresAt: Long)
    private val cache = ConcurrentHashMap<String, Cached>()

    suspend fun upload(path: String, bytes: ByteArray, contentType: String, session: Session, upsert: Boolean = false): Session = withContext(Dispatchers.IO) {
        var current = auth?.freshSession(session) ?: session
        var retried = false
        while (true) {
            val request = Request.Builder()
                .url(supabaseUrl.trimEnd('/') + "/storage/v1/object/garments/" + path.trimStart('/'))
                .header("apikey", publishableKey)
                .header("Authorization", "Bearer ${current.accessToken}")
                .header("Content-Type", contentType)
                .header("x-upsert", if (upsert) "true" else "false")
                .post(bytes.toRequestBody(contentType.toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 && !retried && auth != null) {
                    current = auth.refresh(current.refreshToken).also(auth::saveSession)
                    retried = true
                } else {
                    if (!response.isSuccessful) throw ApiException(response.code, response.errorText())
                    return@withContext current
                }
            }
        }
        @Suppress("UNREACHABLE_CODE") throw IllegalStateException("Unreachable")
    }

    fun dropSignedUrl(path: String) { cache.remove(path) }

    suspend fun signedUrl(path: String, accessToken: String): String = withContext(Dispatchers.IO) {
        cache[path]?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { return@withContext it.url }
        val body = buildJsonObject { put("expiresIn", 3600) }
        val request = Request.Builder().url(supabaseUrl.trimEnd('/') + "/storage/v1/object/sign/garments/" + path.trimStart('/'))
            .header("apikey", publishableKey).header("Authorization", "Bearer $accessToken")
            .post(appJson.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), body)
                .toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiException(response.code, errorMessage(text))
            val signed = appJson.parseToJsonElement(text).jsonObject["signedURL"]?.toString()?.trim('"')
                ?: throw ApiException(response.code, "Missing signed URL")
            val absolute = supabaseUrl.trimEnd('/') + "/storage/v1" + if (signed.startsWith("/")) signed else "/$signed"
            cache[path] = Cached(absolute, System.currentTimeMillis() + 50 * 60 * 1000L)
            absolute
        }
    }

    suspend fun checkProfilePhoto(path: String, accessToken: String): ProfilePhotoCheck = try {
        ProfilePhotoCheck.Present(signedUrl(path, accessToken))
    } catch (error: ApiException) {
        if ((error.statusCode == 400 || error.statusCode == 404) && error.message.contains("not found", ignoreCase = true)) {
            ProfilePhotoCheck.Missing
        } else ProfilePhotoCheck.Unknown
    } catch (_: Exception) {
        ProfilePhotoCheck.Unknown
    }
}
