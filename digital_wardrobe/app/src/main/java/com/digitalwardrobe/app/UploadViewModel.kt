package com.digitalwardrobe.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.digitalwardrobe.app.data.UploadDraft
import com.digitalwardrobe.app.data.UploadRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface UploadState {
    data object Idle : UploadState
    data class Working(val saving: Boolean = false) : UploadState
    data class Review(val draft: UploadDraft, val candidates: List<JsonObject>) : UploadState
    data class Duplicate(val draft: UploadDraft) : UploadState
    data class Error(val message: String) : UploadState
    data object Saved : UploadState
}

/** Kept independent of Android UI so upload/review transitions can be tested with a fake repository. */
interface UploadOperations {
    suspend fun prepare(photoJpeg: ByteArray): UploadDraft
    suspend fun save(draft: UploadDraft, editedCandidates: List<JsonObject>)
}

class UploadViewModel(private val repository: UploadOperations, private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) : ViewModel() {
    private val mutable = MutableStateFlow<UploadState>(UploadState.Idle)
    val state = mutable.asStateFlow()
    private var currentDraft: UploadDraft? = null
    private var currentPhoto: ByteArray? = null
    private var pendingSave: Pair<UploadDraft, List<JsonObject>>? = null

    fun prepare(photoJpeg: ByteArray) {
        if (photoJpeg.size > MAX_UPLOAD_BYTES) {
            currentPhoto = null
            pendingSave = null
            mutable.value = UploadState.Error(IMAGE_TOO_LARGE_MESSAGE)
            return
        }
        currentPhoto = photoJpeg
        mutable.value = UploadState.Working()
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { repository.prepare(photoJpeg) } }
                .onSuccess { draft ->
                    currentDraft = draft
                    mutable.value = if (draft.duplicate) UploadState.Duplicate(draft)
                    else UploadState.Review(draft, draft.candidates)
                }
                .onFailure { mutable.value = UploadState.Error(it.message ?: "Unable to prepare this photo") }
        }
    }

    fun retry() {
        val retrySave = pendingSave
        if (retrySave != null) runSave(retrySave.first, retrySave.second)
        else currentPhoto?.let(::prepare) ?: run { mutable.value = UploadState.Idle }
    }

    fun editCandidate(index: Int, name: String? = null, category: String? = null) {
        val current = mutable.value as? UploadState.Review ?: return
        val updated = current.candidates.toMutableList()
        if (index !in updated.indices) return
        updated[index] = buildJsonObject {
            updated[index].forEach { (key, value) -> put(key, value) }
            if (name != null) put("name", name)
            if (category != null) put("category", category)
        }
        mutable.value = current.copy(candidates = updated)
    }

    fun removeCandidate(index: Int) {
        val current = mutable.value as? UploadState.Review ?: return
        if (index !in current.candidates.indices) return
        mutable.value = current.copy(candidates = current.candidates.toMutableList().also { it.removeAt(index) })
    }

    fun save() {
        val current = mutable.value as? UploadState.Review ?: return
        val draft = currentDraft ?: current.draft
        runSave(draft, current.candidates)
    }

    private fun runSave(draft: UploadDraft, candidates: List<JsonObject>) {
        mutable.value = UploadState.Working(saving = true)
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { repository.save(draft, candidates) } }
                .onSuccess { pendingSave = null; currentDraft = null; currentPhoto = null; mutable.value = UploadState.Saved }
                .onFailure { pendingSave = draft to candidates; mutable.value = UploadState.Error(it.message ?: "Could not save these pieces") }
        }
    }

    fun discard() { pendingSave = null; currentDraft = null; currentPhoto = null; mutable.value = UploadState.Idle }

    fun showError(message: String) { currentPhoto = null; pendingSave = null; mutable.value = UploadState.Error(message) }

    companion object {
        const val MAX_UPLOAD_BYTES = 10 * 1024 * 1024
        const val IMAGE_TOO_LARGE_MESSAGE = "Image must be under 10MB"
        fun isImageUnderLimit(sizeBytes: Long): Boolean = sizeBytes <= MAX_UPLOAD_BYTES
        // Below this on the long side cut-outs come out blocky (a 194×259 photo did, 2026-12-02); 960×1280 was fine.
        const val SMALL_PHOTO_PX = 800
        fun isPhotoTooSmall(width: Int, height: Int): Boolean = width > 0 && height > 0 && maxOf(width, height) < SMALL_PHOTO_PX
    }
}
