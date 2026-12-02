package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OutfitsViewModelTest {
    private lateinit var repository: FakeOutfitsRepository

    @Before fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); repository = FakeOutfitsRepository() }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun pickingPiecesScoresCurrentIds() = runTest {
        val vm = OutfitsViewModel(repository)
        vm.pickPiece("a")
        vm.pickPiece("b")
        assertEquals(listOf("a", "b"), repository.scoredIds)
        assertEquals(77, vm.state.value.score?.score)
    }

    @Test fun saveAddsOutfitToList() = runTest {
        val vm = OutfitsViewModel(repository)
        vm.load()
        vm.pickPiece("a")
        vm.save("Weekend")
        assertEquals("Weekend", vm.state.value.outfits.first().name)
        assertEquals("a", vm.state.value.outfits.first().items.single().itemId)
        assertEquals(listOf("a"), repository.createdIds)
    }

    @Test fun deleteRemovesOutfitFromList() = runTest {
        repository.saved = listOf(OutfitDto("o1", "One"), OutfitDto("o2", "Two"))
        val vm = OutfitsViewModel(repository)
        vm.load()
        vm.delete("o1")
        assertEquals(listOf("o2"), vm.state.value.outfits.map { it.id })
    }

    @Test fun savedRecommendationBecomesSavedOutfit() = runTest {
        val vm = OutfitsViewModel(repository)
        vm.load()
        vm.saveSuggestion(repository.recommendation.suggestions.single())
        assertEquals("Recommended outfit", vm.state.value.outfits.first().name)
        assertEquals(88, vm.state.value.outfits.first().score)
        assertEquals(listOf("a", "b"), vm.state.value.outfits.first().items.mapNotNull { it.itemId })
        assertEquals(listOf("a", "b"), repository.createdIds)
    }

    private class FakeOutfitsRepository : OutfitsRepository {
        var saved: List<OutfitDto> = emptyList()
        val recommendation = OutfitRecommendations(listOf(OutfitSuggestion(
            items = listOf(OutfitSuggestionItem("a", "Top", "topwear"), OutfitSuggestionItem("b", "Skirt", "bottomwear")),
            score = 88, verdict = "strong", notes = listOf("Great harmony"),
        )))
        var scoredIds: List<String> = emptyList()
        var createdIds: List<String> = emptyList()
        var nextId = 0
        override suspend fun items() = listOf(ClosetItem("a", "Top", "topwear"), ClosetItem("b", "Skirt", "bottomwear"))
        override suspend fun outfits() = saved
        override suspend fun recommendations() = recommendation
        override suspend fun score(itemIds: List<String>): OutfitScoreResult { scoredIds = itemIds; return OutfitScoreResult(77, "solid", listOf("Balanced")) }
        override suspend fun create(name: String, itemIds: List<String>): OutfitDto {
            createdIds = itemIds
            nextId++
            return OutfitDto("new$nextId", name, "today", itemIds.map { OutfitItemDto(it, it) })
        }
        override suspend fun delete(id: String) { saved = saved.filterNot { it.id == id } }
    }
}
