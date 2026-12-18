package com.digitalwardrobe.app

import com.digitalwardrobe.app.data.ProfilePhotoCheck
import com.digitalwardrobe.app.data.ProfilePhotoRepository
import com.digitalwardrobe.app.data.Session
import com.digitalwardrobe.app.data.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfilePhotoViewModelTest {
    private lateinit var repository: FakeProfilePhotoRepository

    @Before fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); repository = FakeProfilePhotoRepository() }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun missingAndNotSkippedShowsPrompt() = runTest {
        val vm = ProfilePhotoViewModel(repository, Dispatchers.Unconfined)
        vm.check(session)
        assertTrue(vm.state.value.prompt)
    }

    @Test fun missingButSkippedDoesNotShowPrompt() = runTest {
        repository.skipped += "user-1"
        val vm = ProfilePhotoViewModel(repository, Dispatchers.Unconfined)
        vm.check(session)
        assertFalse(vm.state.value.prompt)
    }

    @Test fun presentPhotoExposesUrlWithoutPrompt() = runTest {
        repository.result = ProfilePhotoCheck.Present("https://signed/photo")
        val vm = ProfilePhotoViewModel(repository, Dispatchers.Unconfined)
        vm.check(session)
        assertFalse(vm.state.value.prompt)
        assertEquals("https://signed/photo", vm.state.value.imageUrl)
    }

    @Test fun unknownCheckDoesNotShowPrompt() = runTest {
        repository.result = ProfilePhotoCheck.Unknown
        val vm = ProfilePhotoViewModel(repository, Dispatchers.Unconfined)
        vm.check(session)
        assertFalse(vm.state.value.prompt)
    }

    @Test fun chosenPhotoIsImmediateAndUploadFailureKeepsLocalImageAndCanRetry() = runTest {
        repository.uploadFailure = true
        val uploadGate = CompletableDeferred<Unit>()
        repository.uploadGate = uploadGate
        val vm = ProfilePhotoViewModel(repository, Dispatchers.Unconfined)
        vm.check(session)
        val bytes = byteArrayOf(7, 8, 9)
        vm.choosePhoto(session, bytes)
        assertArrayEquals(bytes, vm.state.value.localImage)
        assertFalse(vm.state.value.prompt)
        assertEquals(1, repository.uploadCalls)
        assertFalse(vm.state.value.uploadError)
        uploadGate.complete(Unit)
        assertTrue(vm.state.value.uploadError)
        repository.uploadGate = null
        vm.retry(session)
        assertEquals(2, repository.uploadCalls)
        assertArrayEquals(bytes, vm.state.value.localImage)
    }

    @Test fun skipPersistsPerUserAndSignOutClearsImage() = runTest {
        val vm = ProfilePhotoViewModel(repository, Dispatchers.Unconfined)
        vm.check(session)
        vm.skip()
        assertFalse(vm.state.value.prompt)
        assertTrue("user-1" in repository.skipped)
        vm.choosePhoto(session, byteArrayOf(1))
        vm.clear()
        assertNull(vm.state.value.localImage)
        assertNull(vm.state.value.userId)
    }

    private class FakeProfilePhotoRepository : ProfilePhotoRepository {
        var result: ProfilePhotoCheck = ProfilePhotoCheck.Missing
        val skipped = mutableSetOf<String>()
        var uploadCalls = 0
        var uploadFailure = false
        var uploadGate: CompletableDeferred<Unit>? = null
        override suspend fun check(userId: String, accessToken: String) = result
        override suspend fun upload(userId: String, jpeg: ByteArray, session: Session) {
            uploadCalls++
            uploadGate?.await()
            if (uploadFailure) error("upload failed")
        }
        override suspend fun isSkipped(userId: String) = userId in skipped
        override suspend fun setSkipped(userId: String) { skipped += userId }
    }

    companion object {
        private val session = Session("access", "refresh", 3600, User("user-1", "person@example.com"))
        private fun assertArrayEquals(expected: ByteArray, actual: ByteArray?) {
            assertTrue(actual != null && expected.contentEquals(actual))
        }
    }
}
