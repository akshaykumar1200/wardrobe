package com.digitalwardrobe.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.digitalwardrobe.app.data.AppApi
import com.digitalwardrobe.app.data.AiStatus
import com.digitalwardrobe.app.data.AuthCallback
import com.digitalwardrobe.app.data.ClosetItem
import com.digitalwardrobe.app.data.ManualItemInput
import com.digitalwardrobe.app.data.Session
import com.digitalwardrobe.app.data.Storage
import com.digitalwardrobe.app.data.UploadRepository
import com.digitalwardrobe.app.data.LaptopApi
import com.digitalwardrobe.app.data.SupabaseAuth
import com.digitalwardrobe.app.data.StorageProfilePhotoRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.security.SecureRandom
import android.util.Base64

data class WardrobeState(
    val loadingSession: Boolean = true,
    val session: Session? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val items: List<ClosetItem> = emptyList(),
    val loadingItems: Boolean = false,
    val aiStatus: AiStatus? = null,
    val notificationPermissionRequest: Boolean = false,
    // Kept apart from `error`, which the Closet shows in place of the grid.
    val deleteError: String? = null,
)

class WardrobeViewModel(application: Application) : AndroidViewModel(application) {
    private val client = OkHttpClient()
    private val auth = SupabaseAuth(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, client, application)
    private val api = AppApi(BuildConfig.SITE_URL, auth, client)
    val storage = Storage(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY, client, auth)
    fun createProfilePhotoViewModel() = ProfilePhotoViewModel(
        com.digitalwardrobe.app.data.StorageProfilePhotoRepository(storage, getApplication()),
    )
    fun createUploadRepository() = UploadRepository(
        LaptopApi(api, auth, { state.value.session ?: error("Please sign in again") }, getApplication()),
        api, storage, { state.value.session?.user?.id ?: error("Please sign in again") },
        { state.value.session ?: error("Please sign in again") },
    )
    fun downsizePhoto(bytes: ByteArray, maxSize: Int = 1280): ByteArray = createUploadRepository().downsizePhoto(bytes, maxSize)
    suspend fun uploadManualPhoto(jpeg: ByteArray): String {
        val session = state.value.session ?: error("Please sign in again")
        val path = "${session.user.id}/manual/${java.util.UUID.randomUUID()}.jpg"
        storage.upload(path, jpeg, "image/jpeg", session)
        return path
    }
    fun createSkinToneRepository() = com.digitalwardrobe.app.data.AppSkinToneRepository(
        api, { state.value.session ?: error("Please sign in again") },
        { updated -> mutable.value = mutable.value.copy(session = updated) },
    )
    fun createCalendarRepository() = AppCalendarRepository(api, { state.value.session ?: error("Please sign in again") },
        { fresh -> mutable.value = mutable.value.copy(session = fresh) })
    fun createOutfitsRepository(): OutfitsRepository = AppOutfitsRepository(api,
        { state.value.session ?: error("Please sign in again") },
        { fresh -> mutable.value = mutable.value.copy(session = fresh) })
    fun createClosetRepository(): ClosetRepository = object : ClosetRepository {
        override suspend fun update(id: String, name: String, category: String, color: String): ClosetItem {
            val (item, fresh) = api.updateItem(id, name, category, color, state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh, items = mutable.value.items.map { if (it.id == id) item else it })
            mutableCalendarItems.value = mutableCalendarItems.value.map { if (it.id == id) item else it }
            return item
        }
        override suspend fun delete(id: String) {
            val (_, fresh) = api.deleteItem(id, state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh, items = mutable.value.items.filterNot { it.id == id })
            mutableCalendarItems.value = mutableCalendarItems.value.filterNot { it.id == id }
        }
        override suspend fun create(input: ManualItemInput): ClosetItem {
            val (item, fresh) = api.createManualItem(input, state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh, items = mutable.value.items + item)
            return item
        }
    }
    fun createWearRepository(): WearRepository = object : WearRepository {
        override suspend fun list(): List<com.digitalwardrobe.app.data.WearEventDto> {
            val (events, fresh) = api.listWears(state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh)
            return events
        }
        override suspend fun stats(): com.digitalwardrobe.app.data.WearStats {
            val (stats, fresh) = api.wearStats(state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh)
            return stats
        }
        override suspend fun log(itemIds: List<String>, wornOn: String): com.digitalwardrobe.app.data.WearEventDto {
            val (event, fresh) = api.logWear(itemIds, wornOn, state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh)
            return event
        }
        override suspend fun delete(id: String) {
            val (_, fresh) = api.deleteWear(id, state.value.session ?: error("Please sign in again"))
            mutable.value = mutable.value.copy(session = fresh)
        }
    }
    fun createPasswordChangeViewModel() = ChangePasswordViewModel { password, current ->
        auth.changePassword(auth.freshSession(state.value.session ?: error("Please sign in again")), password, current)
    }
    private val mutable = MutableStateFlow(WardrobeState())
    val state = mutable.asStateFlow()
    private val mutableCalendarItems = MutableStateFlow<List<ClosetItem>>(emptyList())
    val calendarItems = mutableCalendarItems.asStateFlow()
    private var searchJob: Job? = null
    private var category = "all"
    private var query: String? = null

    init { viewModelScope.launch {
        val session = auth.restoreSession()
        mutable.value = mutable.value.copy(loadingSession = false, session = session,
            aiStatus = AiPictureStatusStore(getApplication()).current())
        if (session != null) {
            AiPictureWork.schedule(getApplication())
            OutfitReminderWork.schedule(getApplication())
            loadItems()
            refreshAiStatus(session)
            catchUpCleanPictures(session)
        }
    } }

    fun signIn(email: String, password: String) = viewModelScope.launch {
        mutable.value = mutable.value.copy(busy = true, error = null)
        runCatching { auth.signIn(email.trim(), password) }
            .onSuccess { session -> signedIn(session); requestNotificationPermission(); loadItems(); refreshAiStatus(session) }
            .onFailure { mutable.value = mutable.value.copy(busy = false, error = it.message ?: "Sign in failed") }
    }

    fun createGoogleAuthState(): String {
        val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
        val state = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        auth.savePendingAuthState(state)
        return state
    }

    fun showSignInError(message: String) {
        auth.clearPendingAuthState()
        mutable.value = mutable.value.copy(busy = false, error = message)
    }

    fun handleAuthCallback(uri: Uri?) {
        if (uri == null || uri.scheme != "digitalwardrobe" || uri.host != "auth") return
        val tokenHash = AuthCallback.consume(
            auth.pendingAuthState(), uri.getQueryParameter("state"), uri.getQueryParameter("token_hash"), auth::clearPendingAuthState,
        )
        if (tokenHash == null) {
            mutable.value = mutable.value.copy(loadingSession = false, busy = false, error = AuthCallback.INTERRUPTED_MESSAGE)
            return
        }
        viewModelScope.launch {
            mutable.value = mutable.value.copy(busy = true, error = null)
            runCatching { auth.verifyMagicLink(tokenHash) }
                .onSuccess { session -> signedIn(session); requestNotificationPermission(); mutable.value = mutable.value.copy(loadingSession = false, error = null); loadItems(); refreshAiStatus(session) }
                .onFailure { mutable.value = mutable.value.copy(loadingSession = false, busy = false, error = it.message ?: "Sign in failed") }
        }
    }

    fun signOut() = viewModelScope.launch {
        val session = mutable.value.session ?: return@launch
        mutable.value = mutable.value.copy(busy = true, error = null)
        runCatching { auth.signOut(session) }
        auth.clearSession()
        AiPictureWork.cancel(getApplication())
        androidx.work.WorkManager.getInstance(getApplication()).cancelUniqueWork("outfit_evening_reminder")
        mutable.value = WardrobeState(loadingSession = false)
    }

    fun clearDeleteError() { mutable.value = mutable.value.copy(deleteError = null) }

    fun deleteAccount() = viewModelScope.launch {
        val session = mutable.value.session ?: return@launch
        mutable.value = mutable.value.copy(busy = true, deleteError = null)
        runCatching {
            api.deleteAccount(session)
            auth.clearSession()
            StorageProfilePhotoRepository(storage, getApplication()).clearSkipped(session.user.id)
            AiPictureWork.cancel(getApplication())
            androidx.work.WorkManager.getInstance(getApplication()).cancelUniqueWork("outfit_evening_reminder")
        }
            .onSuccess {
                mutable.value = WardrobeState(loadingSession = false, error = "Your account has been deleted.")
            }
            .onFailure {
                mutable.value = mutable.value.copy(busy = false,
                    deleteError = "Couldn't delete your account. Check your connection and try again.")
            }
    }

    fun selectCategory(value: String) { category = value; loadItems() }
    fun search(value: String) {
        query = value
        searchJob?.cancel()
        searchJob = viewModelScope.launch { delay(250); loadItems() }
    }

    fun refresh() {
        loadItems()
        loadCalendarItems()
        mutable.value.session?.let(::refreshAiStatus)
        mutable.value.session?.let(::catchUpCleanPictures)
    }

    fun loadCalendarItems() = viewModelScope.launch {
        val session = mutable.value.session ?: return@launch
        runCatching { api.listItems("all", null, session) }.onSuccess { (items, fresh) ->
            mutableCalendarItems.value = items
            mutable.value = mutable.value.copy(session = fresh)
        }
    }

    fun consumeNotificationPermissionRequest() {
        getApplication<Application>().getSharedPreferences("ai_picture_status", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("notification_permission_asked", true).apply()
        mutable.value = mutable.value.copy(notificationPermissionRequest = false)
    }

    private fun requestNotificationPermission() {
        val preferences = getApplication<Application>().getSharedPreferences("ai_picture_status", android.content.Context.MODE_PRIVATE)
        if (!preferences.getBoolean("notification_permission_asked", false)) {
            mutable.value = mutable.value.copy(notificationPermissionRequest = true)
        }
    }

    private fun signedIn(session: com.digitalwardrobe.app.data.Session) {
        AiPictureWork.schedule(getApplication())
        OutfitReminderWork.schedule(getApplication())
        mutable.value = mutable.value.copy(busy = false, session = session)
    }

    private fun refreshAiStatus(session: com.digitalwardrobe.app.data.Session) = viewModelScope.launch {
        runCatching { checkAiPictureStatus(getApplication(), api, session) }
            .onSuccess { (status, updated) -> mutable.value = mutable.value.copy(aiStatus = status, session = updated) }
    }

    private fun catchUpCleanPictures(session: com.digitalwardrobe.app.data.Session) = viewModelScope.launch {
        val prefs = getApplication<Application>().getSharedPreferences("ai_picture_status", android.content.Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!catchUpDue(prefs.getLong("catch_up_at", 0L), now)) return@launch
        prefs.edit().putLong("catch_up_at", now).apply()
        runCatching { api.catchUpCleanPictures(session) }
            .onSuccess { (result, _) -> android.util.Log.i("Wardrobe", "clean-picture catch-up: $result") }
            .onFailure { android.util.Log.w("Wardrobe", "clean-picture catch-up failed: ${it.message}") }
    }

    private fun loadItems() = viewModelScope.launch {
        val session = mutable.value.session ?: return@launch
        mutable.value = mutable.value.copy(loadingItems = true, error = null)
        runCatching { api.listItems(category, query, session) }
            .onSuccess { (items, updated) -> mutable.value = mutable.value.copy(items = items, session = updated, loadingItems = false) }
            .onFailure { mutable.value = mutable.value.copy(error = it.message ?: "Could not load your closet", loadingItems = false) }
    }
}

// Same pace as the website (10 minutes), so the laptop is not asked again for pieces already on their way.
internal fun catchUpDue(lastMillis: Long, nowMillis: Long): Boolean = nowMillis - lastMillis >= 10 * 60_000L
