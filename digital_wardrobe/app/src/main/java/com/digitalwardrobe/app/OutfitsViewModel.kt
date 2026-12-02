package com.digitalwardrobe.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.digitalwardrobe.app.data.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface OutfitsRepository {
    suspend fun items(): List<ClosetItem>
    suspend fun outfits(): List<OutfitDto>
    suspend fun recommendations(): OutfitRecommendations
    suspend fun score(itemIds: List<String>): OutfitScoreResult
    suspend fun create(name: String, itemIds: List<String>): OutfitDto
    suspend fun delete(id: String)
}

class AppOutfitsRepository(
    private val api: AppApi,
    private val session: () -> Session,
    private val updated: (Session) -> Unit = {},
) : OutfitsRepository {
    private suspend fun <T> call(block: suspend (Session) -> Pair<T, Session>): T {
        val (result, fresh) = block(session())
        updated(fresh)
        return result
    }
    override suspend fun items() = call { api.listItems("all", null, it) }
    override suspend fun outfits() = call { api.listOutfits(it) }
    override suspend fun recommendations() = call { api.recommendOutfits(5, it) }
    override suspend fun score(itemIds: List<String>) = call { api.scoreCombo(itemIds, it) }
    override suspend fun create(name: String, itemIds: List<String>) = call { api.createOutfit(name, itemIds, it) }
    override suspend fun delete(id: String) { call { api.deleteOutfit(id, it) } }
}

data class OutfitsState(
    val loading: Boolean = true,
    val outfits: List<OutfitDto> = emptyList(),
    val items: List<ClosetItem> = emptyList(),
    val recommendations: List<OutfitSuggestion> = emptyList(),
    val guidance: String? = null,
    val selectedIds: List<String> = emptyList(),
    val score: OutfitScoreResult? = null,
    val scoring: Boolean = false,
    val saving: Boolean = false,
    val deletingId: String? = null,
    val error: String? = null,
)

class OutfitsViewModel(private val repository: OutfitsRepository) : ViewModel() {
    private val mutable = MutableStateFlow(OutfitsState())
    val state = mutable.asStateFlow()

    fun load() {
        mutable.value = mutable.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching {
                val items = repository.items()
                val outfits = repository.outfits()
                val recs = repository.recommendations()
                val scoredOutfits = outfits.map { outfit ->
                    val ids = outfit.items.mapNotNull { if (it.available) it.itemId else null }.distinct()
                    val score = if (ids.size in 2..8) runCatching { repository.score(ids).score }.getOrNull() else null
                    outfit.copy(score = score)
                }
                Triple(items, scoredOutfits, recs)
            }.onSuccess { (items, outfits, recs) ->
                mutable.value = mutable.value.copy(loading = false, items = items, outfits = outfits,
                    recommendations = recs.suggestions, guidance = recs.guidance, error = null)
            }.onFailure { mutable.value = mutable.value.copy(loading = false, error = it.message ?: "Could not load outfits") }
        }
    }

    fun retry() = load()

    fun pickPiece(id: String) {
        val old = mutable.value
        val next = if (id in old.selectedIds) old.selectedIds - id
        else if (old.selectedIds.size < 8) old.selectedIds + id else old.selectedIds
        if (next == old.selectedIds) return
        mutable.value = old.copy(selectedIds = next, score = null, scoring = next.size >= 2, error = null)
        if (next.size >= 2) viewModelScope.launch {
            runCatching { repository.score(next) }.onSuccess { result ->
                if (mutable.value.selectedIds == next) mutable.value = mutable.value.copy(score = result, scoring = false)
            }.onFailure {
                if (mutable.value.selectedIds == next) mutable.value = mutable.value.copy(scoring = false)
            }
        }
    }

    fun openSuggestion(suggestion: OutfitSuggestion) {
        val ids = suggestion.items.map { it.id }.distinct().take(8)
        mutable.value = mutable.value.copy(selectedIds = ids, score = OutfitScoreResult(suggestion.score, suggestion.verdict, suggestion.notes), error = null)
        if (ids.size >= 2) viewModelScope.launch {
            runCatching { repository.score(ids) }.onSuccess { result ->
                if (mutable.value.selectedIds == ids) mutable.value = mutable.value.copy(score = result)
            }
        }
    }

    fun save(name: String) {
        val current = mutable.value
        if (current.selectedIds.isEmpty()) return
        val finalName = name.trim().ifBlank { "My outfit" }.take(120)
        mutable.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            runCatching { repository.create(finalName, current.selectedIds) }
                .onSuccess { outfit ->
                    val savedItems = current.items.filter { it.id in current.selectedIds }.map { item ->
                        val imagePath = item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath.takeIf(String::isNotBlank)
                        OutfitItemDto(itemId = item.id, name = item.name, available = imagePath != null, imagePath = imagePath)
                    }
                    val saved = outfit.copy(items = savedItems, score = current.score?.score)
                    mutable.value = mutable.value.copy(saving = false, outfits = listOf(saved) + mutable.value.outfits,
                        selectedIds = emptyList(), score = null, error = null)
                }.onFailure { mutable.value = mutable.value.copy(saving = false, error = it.message ?: "Could not save outfit") }
        }
    }

    fun saveSuggestion(suggestion: OutfitSuggestion) {
        val ids = suggestion.items.map { it.id }.distinct().take(8)
        if (ids.isEmpty()) return
        mutable.value = mutable.value.copy(saving = true, error = null)
        viewModelScope.launch {
            runCatching { repository.create("Recommended outfit", ids) }
                .onSuccess { outfit ->
                    val savedItems = suggestion.items.map { item ->
                        OutfitItemDto(itemId = item.id, name = item.name, available = !item.imagePath.isNullOrBlank(), imagePath = item.imagePath)
                    }
                    mutable.value = mutable.value.copy(saving = false,
                        outfits = listOf(outfit.copy(items = savedItems, score = suggestion.score)) + mutable.value.outfits, error = null)
                }.onFailure { mutable.value = mutable.value.copy(saving = false, error = it.message ?: "Could not save outfit") }
        }
    }

    fun delete(id: String) {
        mutable.value = mutable.value.copy(deletingId = id, error = null)
        viewModelScope.launch {
            runCatching { repository.delete(id) }
                .onSuccess { mutable.value = mutable.value.copy(deletingId = null, outfits = mutable.value.outfits.filterNot { it.id == id }) }
                .onFailure { mutable.value = mutable.value.copy(deletingId = null, error = it.message ?: "Could not delete outfit") }
        }
    }
}
