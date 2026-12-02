package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.LaptopUnavailableException
import com.digitalwardrobe.app.data.UploadDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UploadViewModelTest {
    private lateinit var fake: FakeUploadRepository
    @Before fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        fake = FakeUploadRepository()
    }

    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun prepareSuccessMovesToReview() = runTest {
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(byteArrayOf(1))
        assertTrue(vm.state.value is UploadState.Review)
    }

    @Test fun duplicateMovesToReadOnlyDuplicateStateAndCannotSave() = runTest {
        fake.draft = draft(duplicate = true)
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(byteArrayOf(1))
        assertTrue(vm.state.value is UploadState.Duplicate)
        vm.save()
        assertEquals(0, fake.saveCalls)
    }

    @Test fun laptopOfflineMessageIsShown() = runTest {
        fake.prepareFailure = LaptopUnavailableException()
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(byteArrayOf(1))
        assertEquals(UploadState.Error(LaptopUnavailableException().message!!), vm.state.value)
    }

    @Test fun candidateCanBeEditedAndRemoved() = runTest {
        fake.draft = draft(candidates = listOf(candidate("Coat"), candidate("Boot")))
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(byteArrayOf(1))
        vm.editCandidate(0, name = "Rain coat", category = "other")
        vm.removeCandidate(1)
        val review = vm.state.value as UploadState.Review
        assertEquals("Rain coat", review.candidates.single()["name"]?.toString()?.trim('"'))
        assertEquals("other", review.candidates.single()["category"]?.toString()?.trim('"'))
    }

    @Test fun saveSuccessMovesToSaved() = runTest {
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(byteArrayOf(1)); vm.save()
        assertEquals(UploadState.Saved, vm.state.value)
        assertEquals(1, fake.saveCalls)
    }

    @Test fun saveFailureMovesToError() = runTest {
        fake.saveFailure = IllegalStateException("Save failed")
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(byteArrayOf(1)); vm.save()
        assertEquals(UploadState.Error("Save failed"), vm.state.value)
    }

    @Test fun tenMbBoundaryIsEnforcedAndOversizedPhotoNeverPrepares() = runTest {
        assertTrue(UploadViewModel.isImageUnderLimit(10L * 1024 * 1024))
        assertFalse(UploadViewModel.isImageUnderLimit(10L * 1024 * 1024 + 1))
        assertTrue(UploadViewModel.isPhotoTooSmall(194, 259))
        assertFalse(UploadViewModel.isPhotoTooSmall(960, 1280))
        assertFalse(UploadViewModel.isPhotoTooSmall(800, 600))
        assertFalse(UploadViewModel.isPhotoTooSmall(-1, -1))
        val vm = UploadViewModel(fake, Dispatchers.Unconfined)
        vm.prepare(ByteArray(UploadViewModel.MAX_UPLOAD_BYTES + 1))
        assertEquals(UploadState.Error(UploadViewModel.IMAGE_TOO_LARGE_MESSAGE), vm.state.value)
        assertEquals(0, fake.prepareCalls)
    }

    private fun candidate(name: String) = buildJsonObject { put("name", name); put("category", "topwear") }
    private fun draft(duplicate: Boolean = false, candidates: List<JsonObject> = listOf(candidate("Shirt"))) =
        UploadDraft("up-1", "photo.jpg", candidates, duplicate = duplicate)

    private class FakeUploadRepository : UploadOperations {
        var draft = UploadDraft("up-1", "photo.jpg", listOf(buildJsonObject { put("name", "Shirt"); put("category", "topwear") }))
        var prepareFailure: Throwable? = null
        var saveFailure: Throwable? = null
        var prepareCalls = 0
        var saveCalls = 0
        override suspend fun prepare(photoJpeg: ByteArray): UploadDraft {
            prepareCalls++
            prepareFailure?.let { throw it }
            return draft
        }
        override suspend fun save(draft: UploadDraft, editedCandidates: List<JsonObject>) {
            saveCalls++
            saveFailure?.let { throw it }
        }
    }
}
