package com.digitalwardrobe.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.digitalwardrobe.app.data.ProfilePhotoCheck
import com.digitalwardrobe.app.data.ProfilePhotoRepository
import com.digitalwardrobe.app.data.Session
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ProfilePhotoState(
    val userId: String? = null,
    val checked: Boolean = false,
    val prompt: Boolean = false,
    val changing: Boolean = false,
    val imageUrl: String? = null,
    val localImage: ByteArray? = null,
    val uploadError: Boolean = false,
    val uploading: Boolean = false,
)

class ProfilePhotoViewModel(
    private val repository: ProfilePhotoRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutable = MutableStateFlow(ProfilePhotoState())
    val state = mutable.asStateFlow()

    fun check(session: Session) {
        val userId = session.user.id
        if (mutable.value.userId == userId && mutable.value.checked) return
        mutable.value = ProfilePhotoState(userId = userId)
        viewModelScope.launch {
            val result = runCatching { withContext(ioDispatcher) { repository.check(userId, session.accessToken) } }
                .getOrDefault(ProfilePhotoCheck.Unknown)
            val skipped = if (result == ProfilePhotoCheck.Missing) runCatching {
                withContext(ioDispatcher) { repository.isSkipped(userId) }
            }.getOrDefault(false) else true
            if (mutable.value.userId != userId) return@launch
            mutable.value = when (result) {
                is ProfilePhotoCheck.Present -> mutable.value.copy(checked = true, imageUrl = result.url)
                ProfilePhotoCheck.Missing -> mutable.value.copy(checked = true, prompt = !skipped)
                ProfilePhotoCheck.Unknown -> mutable.value.copy(checked = true)
            }
        }
    }

    fun changePhoto() { mutable.value = mutable.value.copy(prompt = true, changing = true, uploadError = false) }

    fun choosePhoto(session: Session, jpeg: ByteArray) {
        if (session.user.id != mutable.value.userId) return
        mutable.value = mutable.value.copy(prompt = false, changing = false, localImage = jpeg, imageUrl = null, uploading = true, uploadError = false)
        upload(session, jpeg)
    }

    private fun upload(session: Session, jpeg: ByteArray) {
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { repository.upload(session.user.id, jpeg, session) } }
                .onSuccess { if (mutable.value.userId == session.user.id) mutable.value = mutable.value.copy(uploading = false, uploadError = false) }
                .onFailure { if (mutable.value.userId == session.user.id) mutable.value = mutable.value.copy(uploading = false, uploadError = true) }
        }
    }

    fun retry(session: Session) { mutable.value.localImage?.let { bytes -> upload(session, bytes) } }

    fun skip() {
        val userId = mutable.value.userId ?: return
        mutable.value = mutable.value.copy(prompt = false, changing = false)
        viewModelScope.launch { runCatching { withContext(ioDispatcher) { repository.setSkipped(userId) } } }
    }

    fun cancelChange() { mutable.value = mutable.value.copy(prompt = false, changing = false) }

    fun clear() { mutable.value = ProfilePhotoState() }
}
