package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.ClosetItem
import com.digitalwardrobe.app.data.ManualItemInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

interface ClosetRepository {
    suspend fun update(id: String, name: String, category: String, color: String): ClosetItem
    suspend fun delete(id: String)
    suspend fun create(input: ManualItemInput): ClosetItem
}

data class ClosetEditState(val saving: Boolean = false, val error: String? = null)

class ClosetViewModel(private val repository: ClosetRepository, initial: List<ClosetItem> = emptyList()) {
    private val mutableItems = MutableStateFlow(initial)
    val items = mutableItems.asStateFlow()
    private val mutableEdit = MutableStateFlow(ClosetEditState())
    val edit = mutableEdit.asStateFlow()

    fun setItems(value: List<ClosetItem>) { mutableItems.value = value }
    fun setError(message: String) { mutableEdit.value = ClosetEditState(error = message) }

    suspend fun save(id: String, name: String, category: String, color: String): Boolean {
        mutableEdit.value = ClosetEditState(saving = true)
        return try {
            val updated = repository.update(id, name.trim(), category, color)
            mutableItems.value = mutableItems.value.map { if (it.id == id) updated else it }
            mutableEdit.value = ClosetEditState()
            true
        } catch (error: Exception) {
            mutableEdit.value = ClosetEditState(error = error.message ?: "Update failed")
            false
        }
    }

    suspend fun delete(item: ClosetItem): Boolean = try {
        repository.delete(item.id)
        mutableItems.value = mutableItems.value.filterNot { it.id == item.id }
        true
    } catch (error: Exception) {
        mutableEdit.value = ClosetEditState(error = error.message ?: "Delete failed")
        false
    }

    suspend fun add(input: ManualItemInput): ClosetItem? {
        val name = input.name.trim()
        if (name.isEmpty() || name.length > 120) {
            mutableEdit.value = ClosetEditState(error = "Name must be 1-120 characters")
            return null
        }
        mutableEdit.value = ClosetEditState(saving = true)
        return try {
            val created = repository.create(input.copy(name = name))
            mutableItems.value = mutableItems.value + created
            mutableEdit.value = ClosetEditState()
            created
        } catch (error: Exception) {
            mutableEdit.value = ClosetEditState(error = error.message ?: "Could not save the piece")
            null
        }
    }
}
