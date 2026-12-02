package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.ClosetItem
import com.digitalwardrobe.app.data.ManualItemInput
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ClosetViewModelTest {
    @Test fun saveReplacesItemInList() = runTest {
        val original = ClosetItem("i1", "Old", "topwear")
        val vm = ClosetViewModel(FakeRepository(), listOf(original))
        assertTrue(vm.save("i1", "New", "bottomwear", "#123456"))
        assertEquals(ClosetItem("i1", "New", "bottomwear", color = "#123456"), vm.items.value.single())
    }

    @Test fun deleteRemovesItemFromList() = runTest {
        val vm = ClosetViewModel(FakeRepository(), listOf(ClosetItem("i1", "Shirt", "topwear")))
        assertTrue(vm.delete(vm.items.value.single()))
        assertTrue(vm.items.value.isEmpty())
    }

    @Test fun failedSaveKeepsEditedValuesAndSetsError() = runTest {
        val repo = FakeRepository().apply { failure = IllegalStateException("Offline") }
        val vm = ClosetViewModel(repo, listOf(ClosetItem("i1", "Old", "topwear")))
        val typedName = "My changed shirt"
        assertFalse(vm.save("i1", typedName, "bottomwear", "#123456"))
        assertEquals("Old", vm.items.value.single().name)
        assertEquals("Offline", vm.edit.value.error)
        assertEquals(typedName, repo.lastName)
    }

    @Test fun manualAddRejectsEmptyName() = runTest {
        val repo = FakeRepository()
        val vm = ClosetViewModel(repo)
        assertNull(vm.add(ManualItemInput("  ", "topwear", "#7d8c71")))
        assertEquals("Name must be 1-120 characters", vm.edit.value.error)
        assertNull(repo.created)
    }

    private class FakeRepository : ClosetRepository {
        var failure: Throwable? = null
        var lastName: String? = null
        var created: ManualItemInput? = null
        override suspend fun update(id: String, name: String, category: String, color: String): ClosetItem {
            lastName = name
            failure?.let { throw it }
            return ClosetItem(id, name, category, color = color)
        }
        override suspend fun delete(id: String) { failure?.let { throw it } }
        override suspend fun create(input: ManualItemInput): ClosetItem {
            created = input
            return ClosetItem("new", input.name, input.category, imagePath = input.imagePath.orEmpty(), color = input.color, isManual = true)
        }
    }
}
