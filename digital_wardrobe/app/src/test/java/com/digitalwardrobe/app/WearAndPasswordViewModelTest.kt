package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.WearEventDto
import com.digitalwardrobe.app.data.WearItemDto
import com.digitalwardrobe.app.data.WearStats
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class WearAndPasswordViewModelTest {
    @Test fun loggingWearAddsItToNewestFirstList() = runTest {
        val repo = FakeWearRepository()
        val vm = WearViewModel(repo)
        vm.load()
        assertTrue(vm.log(listOf("i1"), "2026-11-28"))
        assertEquals(listOf("new", "old"), vm.state.value.events.map { it.id })
    }

    @Test fun deletingWearRemovesItFromList() = runTest {
        val repo = FakeWearRepository().apply { existing = listOf(event("old", "2026-11-27"), event("new", "2026-11-28")) }
        val vm = WearViewModel(repo)
        vm.load()
        assertTrue(vm.delete("new"))
        assertEquals(listOf("old"), vm.state.value.events.map { it.id })
    }

    @Test fun passwordValidationRejectsShortOrMismatchedWithoutCallingRepository() = runTest {
        var calls = 0
        val vm = ChangePasswordViewModel { _, _ -> calls++ }
        assertFalse(vm.submit("current", "short", "short"))
        assertEquals("New password must be at least 10 characters.", vm.state.value.error)
        assertFalse(vm.submit("current", "long-enough-password", "does-not-match"))
        assertEquals("New passwords don't match.", vm.state.value.error)
        assertEquals(0, calls)
    }

    private class FakeWearRepository : WearRepository {
        var existing = listOf(event("old", "2026-11-27"))
        private var counter = 0
        override suspend fun list() = existing
        override suspend fun stats() = WearStats()
        override suspend fun log(itemIds: List<String>, wornOn: String): WearEventDto = event("new", wornOn).also { existing = listOf(it) + existing; counter++ }
        override suspend fun delete(id: String) { existing = existing.filterNot { it.id == id } }
    }

    companion object {
        private fun event(id: String, date: String) = WearEventDto(id, date, items = listOf(WearItemDto("i1", "Coat", true)))
    }
}
