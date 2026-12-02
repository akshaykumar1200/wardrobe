package com.digitalwardrobe.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

class LaptopUnavailableException : Exception("Your laptop is offline. Make sure it is on and its services are running.")

class LaptopApi(
    private val api: AppApi,
    private val auth: SupabaseAuth,
    private val sessionProvider: suspend () -> Session,
    context: Context? = null,
    client: OkHttpClient = OkHttpClient.Builder().callTimeout(120, TimeUnit.SECONDS).build(),
    private val versionName: String = com.digitalwardrobe.app.BuildConfig.VERSION_NAME,
) {
    private val client = client.newBuilder().callTimeout(120, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build() // a cut-out takes ~30-60 s with no bytes sent meanwhile; the 10 s default read timeout would fail it
    private val preferences = context?.applicationContext?.getSharedPreferences("digital_wardrobe_laptop", Context.MODE_PRIVATE)
    @Volatile private var cachedUrl: String? = null
    @Volatile private var currentSession: Session? = null

    suspend fun cutout(photo: ByteArray): LaptopCutout = withContext(Dispatchers.IO) {
        request { url ->
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("image", "outfit.jpg", photo.toRequestBody("image/jpeg".toMediaType())).build()
            post(url, "/api/app/cutout", body) { text -> appJson.decodeFromString(LaptopCutout.serializer(), text) }
        }
    }

    suspend fun startPicture(png: ByteArray, name: String, cutoutPath: String): String = withContext(Dispatchers.IO) {
        request { url ->
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("image", "cutout.png", png.toRequestBody("image/png".toMediaType()))
                .addFormDataPart("name", name)
                .addFormDataPart("cutout_path", cutoutPath).build()
            post(url, "/api/app/flatlay", body) { text ->
                appJson.parseToJsonElement(text).jsonObject["flatlay_id"]?.toString()?.trim('"')
                    ?: throw IllegalArgumentException("Missing flatlay ID")
            }
        }
    }

    suspend fun pictureStatus(id: String): PictureStatus = withContext(Dispatchers.IO) {
        request { base ->
            val endpoint = base.toHttpUrl().newBuilder().addPathSegments("api/app/flatlay").addPathSegment(id).build()
            execute(endpoint, Request.Builder().url(endpoint).get(), allowNotFound = true) { response, text ->
                if (response.code == 404) return@execute PictureStatus.Failed
                val obj = appJson.parseToJsonElement(text).jsonObject
                when (obj["status"]?.toString()?.trim('"')) {
                    "pending" -> PictureStatus.Pending
                    "failed" -> PictureStatus.Failed
                    "ready" -> {
                        val data = obj["png_base64"]?.toString()?.trim('"') ?: throw IllegalArgumentException("Missing picture")
                        PictureStatus.Ready(Base64.getDecoder().decode(data))
                    }
                    else -> throw IllegalArgumentException("Unknown picture status")
                }
            }
        }
    }

    suspend fun deliverPicture(id: String, cutoutPath: String) = withContext(Dispatchers.IO) {
        request { base ->
            val endpoint = base.toHttpUrl().newBuilder().addPathSegments("api/app/flatlay").addPathSegment(id).addPathSegment("deliver").build()
            val body = MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("cutout_path", cutoutPath).build()
            execute(endpoint, Request.Builder().url(endpoint).post(body)) { _, _ -> Unit }
        }
    }

    private suspend fun <T> request(block: suspend (String) -> T): T {
        var last: Throwable? = null
        repeat(2) { attempt ->
            try {
                return block(laptopUrl(forceRefresh = attempt > 0))
            } catch (e: IOException) {
                last = e
            } catch (e: RetryWithNewUrl) {
                last = e.cause ?: e
            }
        }
        throw LaptopUnavailableException().also { last?.let(it::initCause) }
    }

    private suspend fun laptopUrl(forceRefresh: Boolean): String {
        if (!forceRefresh) (cachedUrl ?: preferences?.getString("url", null))?.let {
            cachedUrl = it
            return it
        }
        val session = auth.freshSession(currentSession ?: sessionProvider()).also { currentSession = it }
        val (result, updated) = api.call("laptopUrl", buildJsonObject {}, session) { element ->
            element.jsonObject["url"]?.let { if (it.toString() == "null") null else it.toString().trim('"') }
        }
        currentSession = updated
        if (result.isNullOrBlank()) throw LaptopUnavailableException()
        cachedUrl = result
        preferences?.edit()?.putString("url", result)?.apply()
        return result
    }

    private suspend fun <T> post(base: String, path: String, body: okhttp3.RequestBody, parse: (String) -> T): T {
        val url = base.toHttpUrl().newBuilder().addPathSegments(path.trimStart('/')).build()
        return execute(url, Request.Builder().url(url).post(body), parse = { _, text -> parse(text) })
    }

    private suspend fun <T> execute(url: HttpUrl, request: Request.Builder, allowNotFound: Boolean = false, parse: (okhttp3.Response, String) -> T): T {
        var session = auth.freshSession(currentSession ?: sessionProvider()).also { currentSession = it }
        var refreshed = false
        while (true) {
            val built = request.header("Authorization", "Bearer ${session.accessToken}")
                .header("ngrok-skip-browser-warning", "1")
                .header("User-Agent", "DigitalWardrobe-Android/$versionName").build()
            client.newCall(built).execute().use { response ->
                if (response.code == 401 && !refreshed) {
                    session = auth.refresh(session.refreshToken).also { auth.saveSession(it); currentSession = it }
                    refreshed = true
                    continue
                }
                val text = response.body?.string().orEmpty()
                if (response.code == 404 && !allowNotFound) throw ApiException(404, "Request failed")
                if (response.code in RETRY_CODES) throw RetryWithNewUrl()
                if (!response.isSuccessful && !(allowNotFound && response.code == 404)) throw ApiException(response.code, if (text.isBlank()) "Laptop request failed" else errorMessage(text))
                try { return parse(response, text) }
                catch (e: Exception) {
                    if (looksLikeJson(text)) throw e
                    throw RetryWithNewUrl(e)
                }
            }
        }
    }

    private fun looksLikeJson(text: String): Boolean = runCatching { appJson.parseToJsonElement(text) }.isSuccess

    private class RetryWithNewUrl(cause: Throwable? = null) : Exception(cause)

    companion object { private val RETRY_CODES = setOf(502, 503, 504, 530) }
}
