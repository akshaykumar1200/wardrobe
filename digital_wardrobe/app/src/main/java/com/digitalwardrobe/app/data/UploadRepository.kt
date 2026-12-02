package com.digitalwardrobe.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.UUID

class UploadRepository(
    private val laptopApi: LaptopApi,
    private val appApi: AppApi,
    private val storage: Storage,
    private val userIdProvider: suspend () -> String,
    private val sessionProvider: suspend () -> Session,
    private val uuidProvider: () -> String = { UUID.randomUUID().toString() },
) : com.digitalwardrobe.app.UploadOperations {
    override suspend fun prepare(photoJpeg: ByteArray): UploadDraft {
        val userId = userIdProvider()
        var session = sessionProvider()
        val photoPath = "$userId/originals/${uuidProvider()}.jpg"
        session = storage.upload(photoPath, photoJpeg, "image/jpeg", session)
        val (begin, updatedSession) = appApi.beginAppUpload(photoPath, session)
        session = updatedSession
        if (begin.duplicate) return UploadDraft(begin.uploadId, begin.photoPath, begin.candidates, duplicate = true)

        val cutout = laptopApi.cutout(photoJpeg)
        val candidates = cutout.items.map { item ->
            val png = Base64.getDecoder().decode(item.pngBase64)
            val cutoutPath = "$userId/flats/${uuidProvider()}.png"
            session = storage.upload(cutoutPath, png, "image/png", session)
            item.flatlayId?.let { id -> runCatching { laptopApi.deliverPicture(id, cutoutPath) } }
            buildJsonObject {
                put("name", item.name)
                put("category", item.category)
                put("color", item.color)
                put("colors", JsonArray(listOf(buildJsonObject { put("hex", item.color); put("share", 1) })))
                put("cutoutPath", cutoutPath)
                item.flatlayId?.let { put("flatlayId", it) }
            }
        }
        return UploadDraft(begin.uploadId, begin.photoPath, candidates, cutout.notice)
    }

    override suspend fun save(draft: UploadDraft, editedCandidates: List<JsonObject>) {
        appApi.saveCandidates(draft.uploadId, draft.photoPath, editedCandidates, sessionProvider())
    }

    fun downsizePhoto(bytes: ByteArray, maxSize: Int = 1280): ByteArray {
        require(maxSize > 0) { "Maximum image size must be positive" }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Invalid image" }
        val scale = minOf(1.0, maxSize.toDouble() / maxOf(bounds.outWidth, bounds.outHeight))
        val options = BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit((1.0 / scale).toInt().coerceAtLeast(1)).coerceAtLeast(1)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw IllegalArgumentException("Invalid image")
        val resized = if (maxOf(decoded.width, decoded.height) > maxSize) {
            val ratio = maxSize.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(decoded, (decoded.width * ratio).toInt().coerceAtLeast(1), (decoded.height * ratio).toInt().coerceAtLeast(1), true)
        } else decoded
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(-90f); postScale(-1f, 1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
        }
        val oriented = if (orientation == ExifInterface.ORIENTATION_NORMAL || orientation == ExifInterface.ORIENTATION_UNDEFINED) resized
        else Bitmap.createBitmap(resized, 0, 0, resized.width, resized.height, matrix, true)
        return ByteArrayOutputStream().use { out ->
            oriented.compress(Bitmap.CompressFormat.JPEG, 85, out)
            if (oriented !== resized) oriented.recycle()
            if (resized !== decoded) resized.recycle()
            decoded.recycle()
            out.toByteArray()
        }
    }
}
