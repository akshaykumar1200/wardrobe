package com.digitalwardrobe.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.digitalwardrobe.app.data.SkinToneProfile
import com.digitalwardrobe.app.data.SkinToneRepository
import com.digitalwardrobe.app.data.ShopSuggestions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ColoursState {
    data object Loading : ColoursState
    data object Empty : ColoursState
    data object Working : ColoursState
    data class Result(val profile: SkinToneProfile, val shop: ShopSuggestions = ShopSuggestions()) : ColoursState
    data class Error(val message: String) : ColoursState
}

class ColoursViewModel(
    private val repository: SkinToneRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutable = MutableStateFlow<ColoursState>(ColoursState.Loading)
    val state = mutable.asStateFlow()
    private var retryPhoto: ByteArray? = null

    fun load() {
        mutable.value = ColoursState.Loading
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { repository.getSkinTone() } }
                .onSuccess { profile ->
                    if (profile == null) mutable.value = ColoursState.Empty
                    else {
                        mutable.value = ColoursState.Result(profile)
                        loadShopSuggestions(profile)
                    }
                }
                .onFailure { mutable.value = ColoursState.Error(it.message ?: "Could not load your colour result") }
        }
    }

    fun analyze(jpeg: ByteArray) {
        retryPhoto = jpeg
        mutable.value = ColoursState.Working
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { repository.analyzeSkinTone(jpeg) } }
                .onSuccess {
                    retryPhoto = null
                    mutable.value = ColoursState.Result(it)
                    loadShopSuggestions(it)
                }
                .onFailure { mutable.value = ColoursState.Error(it.message ?: "Could not find your colours") }
        }
    }

    fun retry() { retryPhoto?.let(::analyze) ?: load() }

    fun startOver() { retryPhoto = null; mutable.value = ColoursState.Empty }

    private fun loadShopSuggestions(profile: SkinToneProfile) {
        viewModelScope.launch {
            val shop = runCatching { withContext(ioDispatcher) { repository.getShopSuggestions() } }
                .getOrDefault(ShopSuggestions())
            val current = mutable.value
            if (current is ColoursState.Result && current.profile == profile) {
                mutable.value = current.copy(shop = shop)
            }
        }
    }

    fun clear() {
        mutable.value = ColoursState.Working
        viewModelScope.launch {
            runCatching { withContext(ioDispatcher) { repository.clearSkinTone() } }
                .onSuccess { retryPhoto = null; mutable.value = ColoursState.Empty }
                .onFailure { mutable.value = ColoursState.Error(it.message ?: "Could not remove your result") }
        }
    }

    fun showError(message: String) { mutable.value = ColoursState.Error(message) }
}
