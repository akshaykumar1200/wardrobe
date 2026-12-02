package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.ClosetItem
import com.digitalwardrobe.app.data.WearEventDto
import com.digitalwardrobe.app.data.WearStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

interface WearRepository {
    suspend fun list(): List<WearEventDto>
    suspend fun stats(): WearStats
    suspend fun log(itemIds: List<String>, wornOn: String): WearEventDto
    suspend fun delete(id: String)
}

data class WearState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val events: List<WearEventDto> = emptyList(),
    val stats: WearStats = WearStats(),
    val error: String? = null,
    val message: String? = null,
)

class WearViewModel(private val repository: WearRepository) {
    private val mutable = MutableStateFlow(WearState())
    val state = mutable.asStateFlow()

    suspend fun load() {
        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            val events = repository.list()
            val stats = repository.stats()
            mutable.value = mutable.value.copy(loading = false, events = newestFirst(events), stats = stats)
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(loading = false, error = e.message ?: "Failed to load wear history")
        }
    }

    suspend fun log(itemIds: List<String>, wornOn: String): Boolean {
        mutable.value = mutable.value.copy(saving = true, error = null, message = null)
        return try {
            val event = repository.log(itemIds, wornOn)
            val events = newestFirst(listOf(event) + mutable.value.events.filterNot { it.id == event.id })
            mutable.value = mutable.value.copy(saving = false, events = events, stats = repository.stats(), message = if (event.alreadyRecorded) "Already in your Wear log" else "Wear logged")
            true
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(saving = false, error = e.message ?: "Could not log this wear")
            false
        }
    }

    suspend fun delete(id: String): Boolean {
        return try {
            repository.delete(id)
            mutable.value = mutable.value.copy(events = mutable.value.events.filterNot { it.id == id }, stats = repository.stats(), error = null)
            true
        } catch (e: Exception) {
            mutable.value = mutable.value.copy(error = e.message ?: "Delete failed")
            false
        }
    }

    private fun newestFirst(events: List<WearEventDto>) = events.sortedWith(compareByDescending<WearEventDto> { it.wornOn }.thenByDescending { it.createdAt })
}

data class PasswordChangeState(val saving: Boolean = false, val error: String? = null, val success: Boolean = false)

class ChangePasswordViewModel(private val update: suspend (String, String) -> Unit) {
    private val mutable = MutableStateFlow(PasswordChangeState())
    val state = mutable.asStateFlow()

    suspend fun submit(current: String, next: String, confirmation: String): Boolean {
        if (next.length < 10) {
            mutable.value = PasswordChangeState(error = "New password must be at least 10 characters.")
            return false
        }
        if (next != confirmation) {
            mutable.value = PasswordChangeState(error = "New passwords don't match.")
            return false
        }
        mutable.value = PasswordChangeState(saving = true)
        return try {
            update(next, current)
            mutable.value = PasswordChangeState(success = true)
            true
        } catch (e: Exception) {
            mutable.value = PasswordChangeState(error = e.message ?: "Could not change the password")
            false
        }
    }
}

fun mostWornItems(stats: WearStats, items: List<ClosetItem>): List<Pair<ClosetItem, Int>> =
    stats.counts.entries.sortedByDescending { it.value }.mapNotNull { (id, count) -> items.find { it.id == id }?.let { it to count } }
