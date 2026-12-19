package com.digitalwardrobe.app.data

import android.content.Context

sealed interface ProfilePhotoCheck {
    data object Missing : ProfilePhotoCheck
    data class Present(val url: String) : ProfilePhotoCheck
    data object Unknown : ProfilePhotoCheck
}

interface ProfilePhotoRepository {
    suspend fun check(userId: String, accessToken: String): ProfilePhotoCheck
    suspend fun upload(userId: String, jpeg: ByteArray, session: Session)
    suspend fun isSkipped(userId: String): Boolean
    suspend fun setSkipped(userId: String)
}

class StorageProfilePhotoRepository(
    private val storage: Storage,
    context: Context,
) : ProfilePhotoRepository {
    private val preferences = context.applicationContext.getSharedPreferences("profile_photo", Context.MODE_PRIVATE)

    override suspend fun check(userId: String, accessToken: String): ProfilePhotoCheck {
        return storage.checkProfilePhoto(path(userId), accessToken)
    }

    override suspend fun upload(userId: String, jpeg: ByteArray, session: Session) {
        val path = path(userId)
        storage.upload(path, jpeg, "image/jpeg", session, upsert = true)
        storage.dropSignedUrl(path)
    }

    override suspend fun isSkipped(userId: String): Boolean = preferences.getBoolean("skipped:$userId", false)
    override suspend fun setSkipped(userId: String) { preferences.edit().putBoolean("skipped:$userId", true).apply() }

    fun clearSkipped(userId: String) { preferences.edit().remove("skipped:$userId").apply() }

    private fun path(userId: String) = "$userId/profile/avatar.jpg"
}
