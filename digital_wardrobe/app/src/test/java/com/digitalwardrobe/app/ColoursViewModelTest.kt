package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.SkinToneColour
import com.digitalwardrobe.app.data.SkinToneProfile
import com.digitalwardrobe.app.data.SkinToneRepository
import com.digitalwardrobe.app.data.ShopLink
import com.digitalwardrobe.app.data.ShopSuggestion
import com.digitalwardrobe.app.data.ShopSuggestions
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
class ColoursViewModelTest {
    private lateinit var fake: FakeSkinToneRepository

    @Before fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); fake = FakeSkinToneRepository() }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun loadWithProfileGoesToResult() = runTest {
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.load()
        assertEquals(ColoursState.Result(profile), vm.state.value)
    }

    @Test fun loadWithNullGoesToEmpty() = runTest {
        fake.saved = null
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.load()
        assertEquals(ColoursState.Empty, vm.state.value)
    }

    @Test fun profileResultIncludesShopSuggestions() = runTest {
        val shop = ShopSuggestions(
            suggestions = listOf(ShopSuggestion("1", "Berry", "tops", "#aabbcc", "https://myntra.example/1", true, "Works with your undertone")),
            general = ShopLink("Shop more", "https://myntra.example"),
            disclosure = "Affiliate links",
        )
        fake.shop = shop
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.load()
        assertEquals(ColoursState.Result(profile, shop), vm.state.value)
    }

    @Test fun suggestionsFailureKeepsResultAndEmptyList() = runTest {
        fake.shopFailure = IllegalStateException("Unavailable")
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.load()
        assertEquals(ColoursState.Result(profile), vm.state.value)
    }

    @Test fun analyseSuccessGoesToResult() = runTest {
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.analyze(byteArrayOf(1))
        assertEquals(ColoursState.Result(profile), vm.state.value)
    }

    @Test fun analyseFailureShowsServerMessage() = runTest {
        fake.failure = IllegalStateException("No face found. Use a clear, front-facing photo in daylight.")
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.analyze(byteArrayOf(1))
        assertEquals(ColoursState.Error(fake.failure!!.message!!), vm.state.value)
    }

    @Test fun clearGoesToEmpty() = runTest {
        fake.shop = ShopSuggestions(suggestions = listOf(
            ShopSuggestion("1", "Berry", "tops", "#aabbcc", "https://myntra.example/1", true, "Works with your undertone"),
        ))
        val vm = ColoursViewModel(fake, Dispatchers.Unconfined)
        vm.load()
        assertEquals(1, (vm.state.value as ColoursState.Result).shop.suggestions.size)
        vm.clear()
        assertEquals(ColoursState.Empty, vm.state.value)
        assertEquals(1, fake.clearCalls)
    }

    private class FakeSkinToneRepository : SkinToneRepository {
        var saved: SkinToneProfile? = profile
        var failure: Throwable? = null
        var clearCalls = 0
        var shop = ShopSuggestions()
        var shopFailure: Throwable? = null
        override suspend fun getSkinTone(): SkinToneProfile? = saved
        override suspend fun getShopSuggestions(): ShopSuggestions {
            shopFailure?.let { throw it }
            return shop
        }
        override suspend fun analyzeSkinTone(jpeg: ByteArray): SkinToneProfile {
            failure?.let { throw it }
            return profile
        }
        override suspend fun clearSkinTone() { clearCalls++; saved = null }
    }

    companion object {
        private val profile = SkinToneProfile(
            skinHex = "#c68642", toneLabel = "Warm medium", depth = "medium", undertone = "warm",
            best = listOf(SkinToneColour("#aabbcc", "Blue")), summary = "Warm tones suit you.", analyzedAt = "2026-11-27T10:00:00Z",
        )
    }
}
