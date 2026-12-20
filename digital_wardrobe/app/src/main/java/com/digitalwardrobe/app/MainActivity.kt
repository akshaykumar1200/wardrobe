package com.digitalwardrobe.app

import android.os.Bundle
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.browser.customtabs.CustomTabsIntent
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import com.digitalwardrobe.app.data.ClosetItem
import com.digitalwardrobe.app.data.CalendarDay
import com.digitalwardrobe.app.data.ShopSuggestion
import com.digitalwardrobe.app.data.UploadDraft
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import android.app.TimePickerDialog

private val Paper = DwBackground
private val Ink = DwInk
private val Muted = DwMuted
private val Line = DwLine
private val Sage = DwAccent
private val DarkSage = DwAccent
private val Wash = DwWash
private val Danger = DwDanger

class MainActivity : ComponentActivity() {
    private lateinit var wardrobeViewModel: WardrobeViewModel
    private lateinit var uploadViewModel: UploadViewModel
    private lateinit var coloursViewModel: ColoursViewModel
    private lateinit var calendarViewModel: CalendarViewModel
    private lateinit var outfitsViewModel: OutfitsViewModel
    private lateinit var profilePhotoViewModel: ProfilePhotoViewModel
    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private lateinit var photoPicker: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.PickVisualMediaRequest>
    private lateinit var cameraCapture: androidx.activity.result.ActivityResultLauncher<Uri>
    private var cameraFile: File? = null
    private var photoForColours = false
    private var photoForManual = false
    private var photoForProfile = false
    private var manualPhotoBytes by mutableStateOf<ByteArray?>(null)
    private var pendingCalendarDate: String? = null
    private var previewUri by mutableStateOf<Uri?>(null)
    // An upload photo below UploadViewModel.SMALL_PHOTO_PX waits here until the user says to use it anyway.
    private var smallPhoto by mutableStateOf<Pair<ByteArray, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingCalendarDate = intent?.getStringExtra("open_calendar_date")
        wardrobeViewModel = androidx.lifecycle.ViewModelProvider(this)[WardrobeViewModel::class.java]
        uploadViewModel = androidx.lifecycle.ViewModelProvider(this, object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return UploadViewModel(wardrobeViewModel.createUploadRepository()) as T
            }
        })[UploadViewModel::class.java]
        coloursViewModel = androidx.lifecycle.ViewModelProvider(this, object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return ColoursViewModel(wardrobeViewModel.createSkinToneRepository()) as T
            }
        })[ColoursViewModel::class.java]
        calendarViewModel = androidx.lifecycle.ViewModelProvider(this, object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return CalendarViewModel(wardrobeViewModel.createCalendarRepository()) as T
            }
        })[CalendarViewModel::class.java]
        outfitsViewModel = androidx.lifecycle.ViewModelProvider(this, object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return OutfitsViewModel(wardrobeViewModel.createOutfitsRepository()) as T
            }
        })[OutfitsViewModel::class.java]
        profilePhotoViewModel = androidx.lifecycle.ViewModelProvider(this, object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return wardrobeViewModel.createProfilePhotoViewModel() as T
            }
        })[ProfilePhotoViewModel::class.java]
        photoPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) photoForProfile = false else processSelectedPhoto(uri)
        }
        cameraCapture = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            if (success) cameraFile?.let { processSelectedPhoto(Uri.fromFile(it), isFile = true) } else photoForProfile = false
        }
        wardrobeViewModel.handleAuthCallback(intent?.data)
        setContent {
            val vm = wardrobeViewModel
            val state by vm.state.collectAsState()
            val profilePhotoState by profilePhotoViewModel.state.collectAsState()
            LaunchedEffect(state.session?.user?.id) {
                val session = state.session
                if (session == null) profilePhotoViewModel.clear() else profilePhotoViewModel.check(session)
            }
            LaunchedEffect(state.session?.user?.id, pendingCalendarDate) {
                val date = pendingCalendarDate
                if (date != null && state.session != null) { pendingCalendarDate = null; calendarViewModel.select(date); calendarViewModel.loadMonth(date.take(7), date) }
            }
            LaunchedEffect(state.notificationPermissionRequest) {
                if (state.notificationPermissionRequest) {
                    vm.consumeNotificationPermissionRequest()
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
            MaterialTheme(colorScheme = DwColorScheme) {
                Surface(Modifier.fillMaxSize(), color = Paper) {
                    when {
                        state.loadingSession -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Sage) }
                        state.session == null -> SignInScreen(state, vm::signIn, ::openGoogleSignIn)
                        state.session != null && (profilePhotoState.userId != state.session?.user?.id || !profilePhotoState.checked) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Sage) }
                        profilePhotoState.prompt && state.session != null -> AddProfilePhotoScreen(profilePhotoState, profilePhotoViewModel,
                            onTake = { selectProfilePhoto(); takePhoto(false) },
                            onChoose = { selectProfilePhoto(); choosePhoto(false) })
                        else -> WardrobeHome(state, vm, uploadViewModel, coloursViewModel, calendarViewModel, outfitsViewModel, profilePhotoViewModel, profilePhotoState, previewUri, manualPhotoBytes,
                            { colours -> choosePhoto(colours) }, { colours -> takePhoto(colours) },
                            { manualPhotoBytes = null; photoForManual = true; choosePhoto(false) },
                            { manualPhotoBytes = null; photoForManual = true; takePhoto(false) },
                            { manualPhotoBytes = null }, ::openShopUrl, ::openReminderTimePicker)
                    }
                    smallPhoto?.let { (jpeg, size) ->
                        AlertDialog(onDismissRequest = { smallPhoto = null; previewUri = null },
                            title = { Text("This photo is small") },
                            text = { Text("It is only $size pixels, so your pieces will come out blurry and the AI pictures less accurate. A full camera photo or the original image works best.") },
                            confirmButton = { TextButton(onClick = { smallPhoto = null; uploadViewModel.prepare(jpeg) }) { Text("Use it anyway", color = DarkSage) } },
                            dismissButton = { TextButton(onClick = { smallPhoto = null; previewUri = null; choosePhoto(false) }) { Text("Choose another", color = DarkSage) } })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        wardrobeViewModel.handleAuthCallback(intent.data)
        intent.getStringExtra("open_calendar_date")?.let { date -> pendingCalendarDate = date; calendarViewModel.select(date); calendarViewModel.loadMonth(date.take(7), date) }
    }

    private fun openGoogleSignIn() {
        val state = wardrobeViewModel.createGoogleAuthState()
        val siteUrl = com.digitalwardrobe.app.BuildConfig.SITE_URL.trimEnd('/')
        if (siteUrl.isBlank()) {
            wardrobeViewModel.showSignInError("Unable to open sign-in. Please try again.")
            return
        }
        val uri = android.net.Uri.parse("$siteUrl/app-auth").buildUpon().appendQueryParameter("state", state).build()
        try {
            CustomTabsIntent.Builder()
                .setToolbarColor(AndroidColor.rgb(247, 247, 244))
                .build()
                .launchUrl(this, uri)
        } catch (_: ActivityNotFoundException) {
            wardrobeViewModel.showSignInError("No browser is available to open sign-in.")
        } catch (_: Exception) {
            wardrobeViewModel.showSignInError("Unable to open sign-in. Please try again.")
        }
    }

    private fun openShopUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    private fun openReminderTimePicker() {
        val settings = OutfitReminderSettings(this)
        TimePickerDialog(this, { _, hour, minute -> settings.hour = hour; settings.minute = minute; OutfitReminderWork.schedule(this) }, settings.hour, settings.minute, false).show()
    }

    private fun choosePhoto(forColours: Boolean = false) {
        photoForColours = forColours
        photoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    private fun takePhoto(forColours: Boolean = false) {
        photoForColours = forColours
        val file = File(cacheDir, "camera/${System.currentTimeMillis()}.jpg").apply { parentFile?.mkdirs() }
        cameraFile = file
        val uri = FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.files", file)
        cameraCapture.launch(uri)
    }

    private fun selectProfilePhoto() { photoForProfile = true; photoForColours = false; photoForManual = false }

    private fun processSelectedPhoto(uri: Uri, isFile: Boolean = false) {
        val forColours = photoForColours
        val forManual = photoForManual
        val forProfile = photoForProfile
        if (!forColours && !forManual && !forProfile) previewUri = uri
        lifecycleScope.launch {
            runCatching {
                val length = if (isFile) cameraFile?.length() ?: 0L else contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getLong(0) else -1L
                } ?: -1L
                if (!forColours && !forProfile && !UploadViewModel.isImageUnderLimit(length) && length >= 0) throw IllegalArgumentException(UploadViewModel.IMAGE_TOO_LARGE_MESSAGE)
                val bytes = withContext(Dispatchers.IO) {
                    try {
                        if (isFile) cameraFile?.readBytes() ?: error("Could not read this photo")
                        else contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read this photo")
                    } finally {
                        if ((forColours || forProfile) && isFile) cameraFile?.delete()
                    }
                }
                if (!forColours && !forProfile && !UploadViewModel.isImageUnderLimit(bytes.size.toLong())) throw IllegalArgumentException(UploadViewModel.IMAGE_TOO_LARGE_MESSAGE)
                val jpeg = withContext(Dispatchers.Default) { wardrobeViewModel.downsizePhoto(bytes, if (forProfile) 512 else if (forColours) 1024 else 1280) }
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val small = UploadViewModel.isPhotoTooSmall(bounds.outWidth, bounds.outHeight)
                if (forProfile) wardrobeViewModel.state.value.session?.let { profilePhotoViewModel.choosePhoto(it, jpeg) }
                else if (forColours) coloursViewModel.analyze(jpeg) else if (forManual) manualPhotoBytes = jpeg
                else if (small) smallPhoto = jpeg to "${bounds.outWidth}×${bounds.outHeight}" else uploadViewModel.prepare(jpeg)
            }.onFailure {
                val message = it.message ?: "Could not open this photo"
                if (forColours) coloursViewModel.showError(message) else if (!forManual && !forProfile) uploadViewModel.showError(message)
            }
        }
        photoForManual = false
        photoForProfile = false
    }
}

@Composable
private fun AddProfilePhotoScreen(state: ProfilePhotoState, vm: ProfilePhotoViewModel, onTake: () -> Unit, onChoose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(DwBackground).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Add your photo", fontFamily = FontFamily.Serif, fontSize = 30.sp, color = DwInk)
        Text("It becomes your profile picture. You can change it any time from Account.", Modifier.padding(top = 10.dp), color = DwMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 14.sp)
        val photo = state.localImage ?: state.imageUrl
        Box(Modifier.padding(top = 26.dp).size(160.dp).clip(CircleShape).background(DwCard), contentAlignment = Alignment.Center) {
            if (photo != null) AsyncImage(photo, "Profile photo preview", Modifier.fillMaxSize().clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Text("Photo", color = DwMuted)
        }
        Button(onClick = onTake, modifier = Modifier.fillMaxWidth().padding(top = 28.dp), colors = ButtonDefaults.buttonColors(containerColor = DwAccent), shape = RoundedCornerShape(13.dp)) {
            Text("Take a photo", color = DwOnAccent)
        }
        OutlinedButton(onClick = onChoose, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), border = BorderStroke(1.dp, DwLine), shape = RoundedCornerShape(13.dp)) {
            Text("Choose from gallery", color = DwInk)
        }
        TextButton(onClick = { if (state.changing) vm.cancelChange() else vm.skip() }, modifier = Modifier.padding(top = 4.dp)) {
            Text(if (state.changing) "Cancel" else "Skip for now", color = DwMuted)
        }
    }
}

@Composable
private fun WardrobeHome(
    state: WardrobeState,
    wardrobe: WardrobeViewModel,
    uploadVm: UploadViewModel,
    coloursVm: ColoursViewModel,
    calendarVm: CalendarViewModel,
    outfitsVm: OutfitsViewModel,
    profilePhotoVm: ProfilePhotoViewModel,
    profilePhotoState: ProfilePhotoState,
    previewUri: Uri?,
    manualPhoto: ByteArray?,
    choosePhoto: (Boolean) -> Unit,
    takePhoto: (Boolean) -> Unit,
    pickManualPhoto: () -> Unit,
    takeManualPhoto: () -> Unit,
    clearManualPhoto: () -> Unit,
    openShopUrl: (String) -> Unit,
    openTime: () -> Unit,
) {
    // Saveable: the phone may close the app while the photo picker or camera is open; it must come back on the same tab.
    var tab by rememberSaveable { mutableStateOf("closet") }
    // Back on any other tab returns to the closet instead of leaving the app. Screens with their own BackHandler still win.
    BackHandler(enabled = tab != "closet") { tab = "closet" }
    var selectedItem by remember { mutableStateOf<ClosetItem?>(null) }
    var addingManual by remember { mutableStateOf(false) }
    val uploadState by uploadVm.state.collectAsState()
    val coloursState by coloursVm.state.collectAsState()
    val calendarState by calendarVm.state.collectAsState()
    val wearVm = remember(wardrobe) { WearViewModel(wardrobe.createWearRepository()) }
    val passwordVm = remember(wardrobe) { wardrobe.createPasswordChangeViewModel() }
    LaunchedEffect(Unit) { coloursVm.load() }
    LaunchedEffect(tab) { if (tab == "colours" && coloursState is ColoursState.Loading) coloursVm.load() }
    LaunchedEffect(tab, state.session?.user?.id) { if ((tab == "calendar" || tab == "closet") && state.session != null) calendarVm.loadMonth(); if (tab == "calendar") wardrobe.loadCalendarItems() }
    LaunchedEffect(tab, state.session?.user?.id) { if (tab == "outfits" && state.session != null) outfitsVm.load() }
    LaunchedEffect(coloursState) {
        if (coloursState is ColoursState.Result || coloursState is ColoursState.Empty && tab == "colours") wardrobe.refresh()
    }
    LaunchedEffect(uploadState) {
        if (uploadState == UploadState.Saved) {
            wardrobe.refresh()
            tab = "closet"
            uploadVm.discard()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                "closet" -> if (selectedItem != null) ClosetItemDetailScreen(state.items.firstOrNull { it.id == selectedItem!!.id } ?: selectedItem!!, state, wardrobe,
                    onBack = { selectedItem = null }, onDeleted = { selectedItem = null },
                    onPickPhoto = pickManualPhoto,
                    onTakePhoto = takeManualPhoto,
                    manualPhoto = manualPhoto)
                else if (addingManual) ManualItemScreen(wardrobe, state, manualPhoto,
                    onPickPhoto = pickManualPhoto,
                    onTakePhoto = takeManualPhoto,
                    onCancel = { addingManual = false; clearManualPhoto() }, onAdded = { addingManual = false; clearManualPhoto() })
                else ClosetScreen(state, wardrobe, coloursState is ColoursState.Empty, calendarState, profilePhotoState,
                    onCalendar = { date -> calendarVm.select(date); tab = "calendar" }, onWorn = { calendarVm.markWorn(LocalDate.now().toString()) }, onUndoWorn = calendarVm::undoWorn,
                    onAdd = { addingManual = true }, onOpenItem = { selectedItem = it }, onColours = { tab = "colours" },
                    onWearLog = { tab = "wears" }, onPassword = { tab = "password" }, onChangeProfilePhoto = profilePhotoVm::changePhoto,
                    onRetryProfilePhoto = { state.session?.let(profilePhotoVm::retry) })
                "wears" -> WearLogScreen(state, wardrobe, wearVm) { tab = "closet" }
                "password" -> ChangePasswordScreen(passwordVm) { tab = "closet" }
                "calendar" -> CalendarScreen(calendarState, calendarVm, state, wardrobe,
                    onTime = openTime)
                "colours" -> ColoursScreen(coloursState, state, wardrobe, coloursVm,
                    onTake = { takePhoto(true) }, onChoose = { choosePhoto(true) },
                    onOpenUrl = openShopUrl)
                "outfits" -> { val outfitsState by outfitsVm.state.collectAsState(); OutfitsScreen(outfitsVm, outfitsState, state, wardrobe) }
                else -> UploadFlowScreen(state, wardrobe, uploadState, uploadVm, previewUri,
                    { choosePhoto(false) }, { takePhoto(false) }) { tab = "closet" }
            }
        }
        NavigationBar(containerColor = DwCard) {
            NavigationBarItem(selected = tab == "closet", onClick = { tab = "closet" }, icon = { Text("◻") }, label = { Text("Closet") })
            NavigationBarItem(selected = tab == "upload", onClick = { tab = "upload" }, icon = { Text("＋") }, label = { Text("Upload") })
            NavigationBarItem(selected = tab == "calendar", onClick = { tab = "calendar" }, icon = { Text("▦") }, label = { Text("Calendar") })
            NavigationBarItem(selected = tab == "colours", onClick = { tab = "colours" }, icon = { Text("◉") }, label = { Text("Colours") })
            NavigationBarItem(selected = tab == "outfits", onClick = { tab = "outfits" }, icon = { Text("◇") }, label = { Text("Outfits") })
        }
    }
}

@Composable
private fun UploadFlowScreen(
    wardrobe: WardrobeState,
    wardrobeVm: WardrobeViewModel,
    state: UploadState,
    vm: UploadViewModel,
    previewUri: Uri?,
    choosePhoto: () -> Unit,
    takePhoto: () -> Unit,
    backToCloset: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
        when (state) {
            is UploadState.Review -> ReviewScreen(state.draft, state.candidates, false, wardrobe, wardrobeVm, vm, backToCloset)
            is UploadState.Duplicate -> ReviewScreen(state.draft, state.draft.candidates, true, wardrobe, wardrobeVm, vm, backToCloset)
            is UploadState.Working -> {
                UploadHeading()
                if (previewUri != null) AsyncImage(previewUri, "Selected outfit photo", Modifier.fillMaxWidth().padding(top = 20.dp).height(260.dp).clip(RoundedCornerShape(18.dp)))
                Box(Modifier.fillMaxWidth().padding(top = 30.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Sage)
                        Spacer(Modifier.height(14.dp))
                        Text(if (state.saving) "Saving to your closet…" else "Cutting out your pieces… (about 30 seconds)", color = Muted)
                    }
                }
            }
            is UploadState.Error -> {
                UploadHeading()
                Text(state.message, Modifier.padding(top = 24.dp), color = Danger)
                Button(onClick = vm::retry, modifier = Modifier.fillMaxWidth().padding(top = 14.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Try again") }
            }
            UploadState.Saved -> UploadHeading()
            UploadState.Idle -> {
                UploadHeading()
                Spacer(Modifier.height(24.dp))
                OutlinedButton(onClick = choosePhoto, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line)) { Text("Choose photo", color = Ink) }
                Spacer(Modifier.height(12.dp))
                Button(onClick = takePhoto, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Use camera") }
            }
        }
    }
}

@Composable
private fun UploadHeading() {
    Text("AI DETECTION", color = Sage, fontSize = 10.sp, letterSpacing = 1.7.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(8.dp))
    Text("Add an Outfit Photo", color = Ink, fontFamily = FontFamily.Serif, fontSize = 30.sp)
    Spacer(Modifier.height(8.dp))
    Text("Upload a full outfit photo. Every piece is cut out automatically with a suggested name, category and color, and you review before anything is saved.", color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
}

@Composable
private fun ReviewScreen(draft: UploadDraft, candidates: List<JsonObject>, duplicate: Boolean, wardrobe: WardrobeState, wardrobeVm: WardrobeViewModel, vm: UploadViewModel, backToCloset: () -> Unit) {
    val token = wardrobe.session?.accessToken
    var photoUrl by remember(draft.photoPath) { mutableStateOf<String?>(null) }
    LaunchedEffect(draft.photoPath, token) { if (token != null) photoUrl = runCatching { wardrobeVm.storage.signedUrl(draft.photoPath, token) }.getOrNull() }
    UploadHeading()
    if (duplicate) {
        Text("You uploaded this photo before", Modifier.padding(top = 20.dp), color = DarkSage, fontWeight = FontWeight.SemiBold)
        if (photoUrl != null) AsyncImage(photoUrl, "Previously uploaded photo", Modifier.fillMaxWidth().padding(top = 12.dp).height(180.dp).clip(RoundedCornerShape(16.dp)))
        candidates.forEach { ExistingPieceCard(it, wardrobeVm, token) }
        Button(onClick = backToCloset, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Back to closet") }
    } else if (candidates.isEmpty()) {
        Text("No pieces found in this photo.", Modifier.padding(top = 24.dp), color = Muted)
        TextButton(onClick = vm::discard) { Text("Try another photo", color = DarkSage) }
    } else {
        if (photoUrl != null) AsyncImage(photoUrl, "Outfit photo", Modifier.fillMaxWidth().padding(top = 16.dp).height(160.dp).clip(RoundedCornerShape(16.dp)))
        Spacer(Modifier.height(12.dp))
        candidates.forEachIndexed { index, candidate -> CandidateCard(candidate, index, wardrobeVm, token, vm) }
        Button(onClick = vm::save, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Save to closet") }
        TextButton(onClick = vm::discard, modifier = Modifier.fillMaxWidth()) { Text("Discard", color = Muted) }
    }
}

@Composable
private fun CandidateCard(candidate: JsonObject, index: Int, wardrobeVm: WardrobeViewModel, token: String?, vm: UploadViewModel) {
    val path = candidate.stringValue("cutoutPath") ?: candidate.stringValue("imagePath").orEmpty()
    var imageUrl by remember(path) { mutableStateOf<String?>(null) }
    var categoryMenu by remember { mutableStateOf(false) }
    LaunchedEffect(path, token) { if (path.isNotBlank() && token != null) imageUrl = runCatching { wardrobeVm.storage.signedUrl(path, token) }.getOrNull() }
    Surface(Modifier.fillMaxWidth().padding(vertical = 7.dp), color = DwCard, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(12.dp)) {
            Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp)).background(Wash), contentAlignment = Alignment.Center) {
                if (imageUrl != null) AsyncImage(imageUrl, candidate.stringValue("name"), Modifier.fillMaxSize())
                else Text(candidate.stringValue("name")?.take(1) ?: "•", color = Sage, fontSize = 40.sp)
            }
            OutlinedTextField(candidate.stringValue("name").orEmpty(), { vm.editCandidate(index, name = it) }, modifier = Modifier.fillMaxWidth().padding(top = 9.dp), label = { Text("Name") }, singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors())
            Box {
                OutlinedButton(onClick = { categoryMenu = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), border = BorderStroke(1.dp, Line)) { Text(candidate.stringValue("category")?.replaceFirstChar(Char::uppercase) ?: "Choose category", color = Ink) }
                DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                    listOf("topwear", "bottomwear", "shoes", "accessories", "other").forEach { category -> DropdownMenuItem(text = { Text(category.replaceFirstChar(Char::uppercase)) }, onClick = { vm.editCandidate(index, category = category); categoryMenu = false }) }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(parseColor(candidate.stringValue("color") ?: candidateColor(candidate))))
                Spacer(Modifier.width(8.dp))
                Text(candidate.stringValue("color") ?: candidateColor(candidate) ?: "Suggested color", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.removeCandidate(index) }) { Text("Remove", color = Danger) }
            }
            if (candidate.stringValue("flatlayId") != null) Text("AI picture on its way", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ExistingPieceCard(candidate: JsonObject, wardrobeVm: WardrobeViewModel, token: String?) {
    val path = candidate.stringValue("completedPath") ?: candidate.stringValue("cutoutPath") ?: candidate.stringValue("imagePath").orEmpty()
    var imageUrl by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, token) { if (path.isNotBlank() && token != null) imageUrl = runCatching { wardrobeVm.storage.signedUrl(path, token) }.getOrNull() }
    Surface(Modifier.fillMaxWidth().padding(vertical = 6.dp), color = DwCard, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Line)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (imageUrl != null) AsyncImage(imageUrl, candidate.stringValue("name"), Modifier.size(68.dp).clip(RoundedCornerShape(10.dp)))
            Column(Modifier.padding(start = 12.dp)) {
                Text(candidate.stringValue("name") ?: "Saved piece", color = Ink, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(parseColor(candidate.stringValue("color") ?: candidateColor(candidate))))
                    Spacer(Modifier.width(6.dp))
                    Text(candidate.stringValue("category") ?: "", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

private fun JsonObject.stringValue(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
private fun candidateColor(candidate: JsonObject): String? = runCatching { candidate["colors"]?.let { (it as kotlinx.serialization.json.JsonArray).firstOrNull()?.jsonObject?.get("hex")?.jsonPrimitive?.contentOrNull } }.getOrNull()

@Composable
private fun SignInScreen(state: WardrobeState, onSignIn: (String, String) -> Unit, onGoogleSignIn: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    // Scrolls, and moves above the keyboard: in landscape the buttons sit below the fold.
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("PERSONAL COLLECTION", color = Sage, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Text("Nonsense Outfit", color = Ink, fontFamily = FontFamily.Serif, fontSize = 36.sp)
        Spacer(Modifier.height(8.dp))
        Text("A thoughtful home for everything you wear.", color = Muted, fontSize = 15.sp)
        Spacer(Modifier.height(32.dp))
        Label("EMAIL")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(email, { email = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("you@example.com", color = Muted) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = RoundedCornerShape(16.dp), colors = fieldColors())
        Spacer(Modifier.height(18.dp))
        Label("PASSWORD")
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Your password", color = Muted) },
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide" else "Show", color = DarkSage) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = RoundedCornerShape(16.dp), colors = fieldColors())
        state.error?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Danger, fontSize = 14.sp) }
        Spacer(Modifier.height(22.dp))
        Button(onClick = { onSignIn(email, password) }, enabled = !state.busy && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) {
            if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), color = DwOnAccent, strokeWidth = 2.dp) else Text("Sign in", fontSize = 16.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HorizontalDivider(Modifier.weight(1f), color = Line)
            Text("OR", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
            HorizontalDivider(Modifier.weight(1f), color = Line)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onGoogleSignIn, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line), colors = ButtonDefaults.outlinedButtonColors(containerColor = DwCard, contentColor = Ink)) {
            if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), color = Sage, strokeWidth = 2.dp) else Text("Continue with Google", color = Ink, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ColoursScreen(
    state: ColoursState,
    wardrobeState: WardrobeState,
    wardrobeVm: WardrobeViewModel,
    vm: ColoursViewModel,
    onTake: () -> Unit,
    onChoose: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
        Text("COLOUR ANALYSIS", color = Sage, fontSize = 10.sp, letterSpacing = 1.7.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text("My Colours", color = Ink, fontFamily = FontFamily.Serif, fontSize = 30.sp)
        Spacer(Modifier.height(8.dp))
        Text("Take a clear selfie in daylight. We find your skin tone and the colours that suit you. Your photo is analysed on your laptop and never saved.", color = Muted, fontSize = 14.sp, lineHeight = 21.sp)
        when (state) {
            ColoursState.Loading -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Sage) }
            ColoursState.Working -> Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Sage)
                    Spacer(Modifier.height(14.dp))
                    Text("Finding your colours… (about 10 seconds)", color = Muted)
                }
            }
            ColoursState.Empty -> ColourPhotoButtons(onTake, onChoose)
            is ColoursState.Error -> {
                Text(state.message, Modifier.padding(top = 24.dp), color = Danger)
                Button(onClick = vm::retry, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Try again") }
                ColourPhotoButtons(onTake, onChoose)
            }
            is ColoursState.Result -> {
                val profile = state.profile
                Surface(Modifier.fillMaxWidth().padding(top = 22.dp), color = DwCard, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(parseColor(profile.skinHex)))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(profile.toneLabel ?: "Your skin tone", color = Ink, fontWeight = FontWeight.SemiBold)
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                ProfileChip(profile.undertone.replaceFirstChar(Char::uppercase))
                                ProfileChip(profile.depth.replaceFirstChar(Char::uppercase))
                            }
                        }
                    }
                }
                Text(profile.summary, Modifier.padding(top = 16.dp), color = Ink, fontSize = 14.sp, lineHeight = 21.sp)
                ColourSwatchGrid("Wear these", profile.best)
                ColourSwatchGrid("Great neutrals", profile.neutrals)
                ColourSwatchGrid("Go easy on", profile.avoid)
                Text("Pieces in your closet that suit you", Modifier.padding(top = 24.dp, bottom = 10.dp), color = Ink, fontFamily = FontFamily.Serif, fontSize = 21.sp)
                val matchingItems = wardrobeState.items.filter { it.colourFit == "suits" }
                if (matchingItems.isEmpty()) Text("No matching pieces in your closet yet.", color = Muted, fontSize = 13.sp)
                else matchingItems.forEach { item -> ColourFitItem(item, wardrobeState, wardrobeVm) }
                if (state.shop.suggestions.isNotEmpty()) {
                    Text("Shop your colours", Modifier.padding(top = 26.dp), color = Ink, fontFamily = FontFamily.Serif, fontSize = 21.sp)
                    if (state.shop.disclosure.isNotBlank()) {
                        Text(state.shop.disclosure, Modifier.padding(top = 5.dp), color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    state.shop.suggestions.forEach { suggestion -> ShopSuggestionCard(suggestion, onOpenUrl) }
                    state.shop.general?.let { link ->
                        TextButton(onClick = { onOpenUrl(link.url) }, modifier = Modifier.align(Alignment.Start)) {
                            Text(link.label, color = Muted, fontSize = 13.sp)
                        }
                    }
                }
                OutlinedButton(onClick = vm::startOver, modifier = Modifier.fillMaxWidth().padding(top = 18.dp), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Line)) { Text("Check again", color = Ink) }
                TextButton(onClick = vm::clear, modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) { Text("Remove my result", color = Danger) }
            }
        }
    }
}

@Composable
private fun ShopSuggestionCard(suggestion: ShopSuggestion, onOpenUrl: (String) -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(top = 10.dp), color = DwCard, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(parseColor(suggestion.hex)))
                Column(Modifier.padding(start = 11.dp).weight(1f)) {
                    Text(suggestion.label, color = Ink, fontWeight = FontWeight.SemiBold)
                    Text(suggestion.reason, Modifier.padding(top = 3.dp), color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
            Button(onClick = { onOpenUrl(suggestion.url) }, modifier = Modifier.fillMaxWidth().padding(top = 11.dp), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) {
                Text("View on Myntra")
            }
        }
    }
}

@Composable
private fun ColourPhotoButtons(onTake: () -> Unit, onChoose: () -> Unit) {
    Spacer(Modifier.height(22.dp))
    Button(onClick = onTake, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Take a selfie") }
    Spacer(Modifier.height(12.dp))
    OutlinedButton(onClick = onChoose, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line)) { Text("Choose a photo", color = Ink) }
}

@Composable
private fun ProfileChip(label: String) {
    Surface(color = Wash, shape = CircleShape) { Text(label, Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = DarkSage, fontSize = 11.sp) }
}

@Composable
private fun ColourSwatchGrid(title: String, colours: List<com.digitalwardrobe.app.data.SkinToneColour>) {
    if (colours.isEmpty()) return
    Text(title, Modifier.padding(top = 22.dp, bottom = 10.dp), color = Ink, fontFamily = FontFamily.Serif, fontSize = 21.sp)
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(colours.size) { index ->
            val colour = colours[index]
            Column(Modifier.width(86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(58.dp).clip(CircleShape).background(parseColor(colour.hex)))
                Text(colour.name, Modifier.padding(top = 6.dp), color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ColourFitItem(item: ClosetItem, state: WardrobeState, vm: WardrobeViewModel) {
    val path = item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath
    var imageUrl by remember(item.id, path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, state.session?.accessToken) {
        val token = state.session?.accessToken
        if (path.isNotBlank() && token != null) imageUrl = runCatching { vm.storage.signedUrl(path, token) }.getOrNull()
    }
    Surface(Modifier.fillMaxWidth().padding(vertical = 5.dp), color = DwCard, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Line)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (imageUrl != null) AsyncImage(imageUrl, item.name, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
            else Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Wash), contentAlignment = Alignment.Center) { Text(item.name.take(1), color = Sage, fontSize = 24.sp) }
            Column(Modifier.padding(start = 12.dp)) {
                Text(item.name, color = Ink, fontWeight = FontWeight.Medium)
                Text(item.category.replaceFirstChar(Char::uppercase), color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ClosetScreen(state: WardrobeState, vm: WardrobeViewModel, hasNoColourProfile: Boolean, calendar: CalendarState, profilePhoto: ProfilePhotoState,
    onCalendar: (String) -> Unit, onWorn: () -> Unit, onUndoWorn: () -> Unit, onAdd: () -> Unit, onOpenItem: (ClosetItem) -> Unit, onColours: () -> Unit,
    onWearLog: () -> Unit, onPassword: () -> Unit, onChangeProfilePhoto: () -> Unit, onRetryProfilePhoto: () -> Unit) {
    var selected by remember { mutableStateOf("all") }
    var search by remember { mutableStateOf("") }
    val aiStatus = state.aiStatus?.takeIf { it.status == "down" || it.status == "unreachable" }
    val statusStore = AiPictureStatusStore(androidx.compose.ui.platform.LocalContext.current)
    var dismissed by remember(aiStatus?.status) { mutableStateOf(statusStore.isDismissed()) }
    var accountMenu by remember { mutableStateOf(false) }
    var deleteAccountDialog by remember { mutableStateOf(false) }
    // one scrolling grid, header as a full-width row, so landscape and small screens can reach the items
    LazyVerticalGrid(columns = GridCells.Adaptive(150.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    item(span = { GridItemSpan(maxLineSpan) }) { Column {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Image(painterResource(R.drawable.logo_wordmark), "Nonsense Outfit", Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)))
                Text("PERSONAL COLLECTION", color = Muted, fontSize = 10.sp, letterSpacing = 1.7.sp, fontWeight = FontWeight.Medium)
            }
            TextButton(onClick = vm::refresh, modifier = Modifier.heightIn(min = 48.dp)) { Text("Refresh", color = DarkSage) }
            Box {
                TextButton(onClick = { accountMenu = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val photo = profilePhoto.localImage ?: profilePhoto.imageUrl
                        if (photo != null) AsyncImage(photo, "Profile photo", Modifier.size(40.dp).clip(CircleShape), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        else Box(Modifier.size(40.dp).clip(CircleShape).background(DwWash), contentAlignment = Alignment.Center) {
                            Text(state.session?.user?.email?.firstOrNull()?.uppercase() ?: "?", color = DwInk, fontWeight = FontWeight.SemiBold)
                        }
                        Text("Account ▾", Modifier.padding(start = 8.dp), color = DarkSage)
                    }
                }
                DropdownMenu(expanded = accountMenu, onDismissRequest = { accountMenu = false }) {
                    DropdownMenuItem(text = { Text("Change profile photo") }, onClick = { accountMenu = false; onChangeProfilePhoto() })
                    DropdownMenuItem(text = { Text("Wear log") }, onClick = { accountMenu = false; onWearLog() })
                    DropdownMenuItem(text = { Text("Change password") }, onClick = { accountMenu = false; onPassword() })
                    val uriHandler = LocalUriHandler.current
                    DropdownMenuItem(text = { Text("Privacy policy") }, onClick = { accountMenu = false; runCatching { uriHandler.openUri("https://nonsenseoutfits.com/privacy") } })
                    DropdownMenuItem(text = { Text("Sign out") }, onClick = { accountMenu = false; vm.signOut() })
                    DropdownMenuItem(text = { Text("Delete account", color = DwDanger) }, onClick = { accountMenu = false; vm.clearDeleteError(); deleteAccountDialog = true })
                }
            }
        }
        HorizontalDivider(color = Line)
        if (profilePhoto.uploadError) Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Couldn't save your profile photo.", Modifier.weight(1f), color = DwDanger, fontSize = 12.sp)
            TextButton(onClick = onRetryProfilePhoto) { Text("Try again", color = DwAccent) }
        }
        val today = LocalDate.now().toString()
        val todayPlan = calendar.calendar?.days?.firstOrNull { it.date == today }
        if (todayPlan?.top != null && todayPlan.bottom != null) {
            Surface(Modifier.fillMaxWidth().padding(top = 12.dp), color = DwCard, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line)) {
                Column(Modifier.padding(14.dp)) {
                    Text("TODAY'S OUTFIT", color = Sage, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOfNotNull(todayPlan.top, todayPlan.bottom, todayPlan.shoes).forEach { CalendarThumb(it, state, vm, Modifier.weight(1f).height(76.dp)) }
                    }
                    if (calendar.wearId != null || todayPlan.worn) {
                        Text("Added to your Wear log", Modifier.padding(top = 8.dp), color = DarkSage, fontSize = 13.sp)
                        TextButton(onClick = onUndoWorn) { Text("Undo", color = Muted) }
                    } else Button(onClick = onWorn, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("I wore this") }
                }
            }
        }
        val tomorrow = LocalDate.now().plusDays(1).toString()
        Surface(onClick = { onCalendar(tomorrow) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = Wash, shape = RoundedCornerShape(12.dp)) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tomorrow", Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Medium)
                Text(calendar.calendar?.days?.firstOrNull { it.date == tomorrow }?.top?.name ?: "Plan an outfit  →", color = DarkSage, fontSize = 12.sp)
            }
        }
        if (aiStatus != null && !dismissed) {
            Surface(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                color = DwWarningWash,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DwWarning),
            ) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "AI pictures are paused. ${friendlyAiReason(aiStatus.reason)}",
                        Modifier.weight(1f), color = DwWarning, fontSize = 12.sp,
                    )
                    TextButton(onClick = { statusStore.dismiss(); dismissed = true }) {
                        Text("Dismiss", color = DwWarning, fontSize = 12.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(search, { search = it; vm.search(it) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search your pieces", color = Muted) }, shape = RoundedCornerShape(16.dp), colors = fieldColors())
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Add by hand") }
        if (hasNoColourProfile) TextButton(onClick = onColours, modifier = Modifier.padding(top = 2.dp)) {
            Text("Find the colours that suit you →", color = DarkSage, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        val categories = listOf("all" to "All pieces", "topwear" to "Topwear", "bottomwear" to "Bottomwear", "shoes" to "Shoes", "accessories" to "Accessories", "other" to "Other")
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories.size) { index ->
                val (key, label) = categories[index]
                val active = selected == key
                Surface(onClick = { selected = key; vm.selectCategory(key) }, shape = CircleShape,
                    color = if (active) Wash else DwCard, border = BorderStroke(1.dp, if (active) Sage else Line)) {
                    Text(label, Modifier.padding(horizontal = 14.dp, vertical = 9.dp), color = if (active) DarkSage else Muted, fontSize = 13.sp)
                }
            }
        }
    } }
        when {
            state.error != null -> item(span = { GridItemSpan(maxLineSpan) }) { Column(Modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.error, color = Danger)
                TextButton(onClick = vm::refresh) { Text("Try again", color = DarkSage) }
            } }
            state.loadingItems && state.items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                CircularProgressIndicator(Modifier.padding(top = 30.dp), color = Sage)
            } }
            state.items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Text("Your closet is waiting for its first piece.", Modifier.padding(top = 34.dp), color = Muted)
            } }
            else -> items(state.items, key = { it.id }) { item -> ClosetCard(item, state, vm) { onOpenItem(item) } }
        }
    }
    if (deleteAccountDialog) AlertDialog(
        onDismissRequest = { if (!state.busy) deleteAccountDialog = false },
        title = { Text("Delete your account?") },
        text = { Column {
            Text("This permanently deletes your closet, outfits, plans, wear log, photos and your login. You can't undo this.")
            state.deleteError?.let { Text(it, Modifier.padding(top = 10.dp), color = DwDanger) }
        } },
        confirmButton = { TextButton(onClick = vm::deleteAccount, enabled = !state.busy) {
            if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), color = DwDanger, strokeWidth = 2.dp)
            else Text("Delete forever", color = DwDanger)
        } },
        dismissButton = { TextButton(onClick = { deleteAccountDialog = false }, enabled = !state.busy) { Text("Cancel", color = DwMuted) } },
    )
}

@Composable
private fun ClosetCard(item: ClosetItem, state: WardrobeState, vm: WardrobeViewModel, onClick: () -> Unit) {
    val path = item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath
    var imageUrl by remember(item.id, path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, state.session?.accessToken) {
        val token = state.session?.accessToken
        if (path.isNotBlank() && token != null) imageUrl = runCatching { vm.storage.signedUrl(path, token) }.getOrNull()
    }
    Surface(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp), color = DwCard, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Line)) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(0.86f).background(Wash), contentAlignment = Alignment.Center) {
                if (imageUrl != null) AsyncImage(model = imageUrl, contentDescription = item.name, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)))
                else Text(item.name.firstOrNull()?.uppercase() ?: "?", color = Sage, fontFamily = FontFamily.Serif, fontSize = 42.sp)
                if (!item.completedPath.isNullOrBlank()) Surface(Modifier.align(Alignment.TopStart).padding(8.dp), color = DwCard.copy(alpha = 0.92f), shape = RoundedCornerShape(6.dp)) {
                    Text("AI-COMPLETED", Modifier.padding(horizontal = 7.dp, vertical = 4.dp), fontSize = 8.sp, letterSpacing = 1.sp, color = DarkSage, fontWeight = FontWeight.SemiBold)
                }
                if (item.colourFit == "suits") Surface(Modifier.align(Alignment.TopEnd).padding(8.dp), color = Wash.copy(alpha = 0.96f), shape = RoundedCornerShape(7.dp)) {
                    Text("Suits you", Modifier.padding(horizontal = 7.dp, vertical = 4.dp), fontSize = 9.sp, color = DarkSage, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.padding(12.dp)) {
                Text(item.name, color = Ink, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val colorHex = item.color ?: item.colors?.firstOrNull()?.hex
                    Box(Modifier.size(8.dp).clip(CircleShape).background(parseColor(colorHex)))
                    Spacer(Modifier.width(6.dp))
                    Text(item.category.uppercase(), color = Muted, fontSize = 9.sp, letterSpacing = 1.1.sp)
                }
            }
        }
    }
}

@Composable
private fun CalendarThumb(item: com.digitalwardrobe.app.data.CalendarItem, state: WardrobeState, vm: WardrobeViewModel, modifier: Modifier = Modifier) {
    val path = item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath
    var url by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, state.session?.accessToken) { val token = state.session?.accessToken; if (token != null && path.isNotBlank()) url = runCatching { vm.storage.signedUrl(path, token) }.getOrNull() }
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Wash), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(url, item.name, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))) else Text(item.name.take(1).uppercase(), color = Sage, fontFamily = FontFamily.Serif, fontSize = 22.sp)
    }
}

@Composable
private fun CalendarScreen(state: CalendarState, vm: CalendarViewModel, wardrobe: WardrobeState, wardrobeVm: WardrobeViewModel, onTime: () -> Unit) {
    var mode by remember { mutableStateOf("month") }
    var pickSlot by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("all") }
    val prefs = remember { OutfitReminderSettings(wardrobeVm.getApplication()) }
    val closetItems by wardrobeVm.calendarItems.collectAsState()
    var reminderEnabled by remember { mutableStateOf(prefs.enabled) }
    val month = runCatching { YearMonth.parse(state.month) }.getOrDefault(YearMonth.now())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Your Outfit Calendar", fontFamily = FontFamily.Serif, fontSize = 25.sp, color = Ink); Text("PLAN A LITTLE AHEAD", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp) }
            TextButton(onClick = { mode = "month"; vm.loadMonth(LocalDate.now().toString().take(7), LocalDate.now().toString()) }) { Text("Today", color = DarkSage) }
        }
        if (state.error != null) Text(state.error, Modifier.padding(top = 6.dp), color = Danger, fontSize = 13.sp)
        if (mode == "month") {
            Row(Modifier.fillMaxWidth().padding(top = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { val m = month.minusMonths(1); vm.loadMonth(m.toString(), state.selectedDate) }) { Text("‹", fontSize = 23.sp, color = Ink) }
                Text("${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = Ink)
                TextButton(onClick = { val m = month.plusMonths(1); vm.loadMonth(m.toString(), state.selectedDate) }) { Text("›", fontSize = 23.sp, color = Ink) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) { listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 5.dp)) } }
            val firstOffset = month.atDay(1).dayOfWeek.value - 1
            val cells: List<LocalDate?> = List(firstOffset) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
            LazyVerticalGrid(columns = GridCells.Fixed(7), modifier = Modifier.fillMaxWidth().height((((cells.size + 6) / 7) * 62).dp), userScrollEnabled = false) {
                items(cells.size) { index ->
                    val date = cells[index]
                    if (date == null) Spacer(Modifier.height(62.dp)) else {
                        val key = date.toString(); val plan = state.calendar?.days?.firstOrNull { it.date == key }; val active = state.selectedDate == key
                        Surface(onClick = { vm.select(key); mode = "day"; pickSlot = null; vm.suggest() }, modifier = Modifier.padding(2.dp).height(58.dp), shape = RoundedCornerShape(9.dp), color = if (active) Wash else Color.Transparent, border = if (active) BorderStroke(1.dp, Sage) else null) {
                            Column(Modifier.padding(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${date.dayOfMonth}", color = if (key == LocalDate.now().toString()) DarkSage else Ink, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { listOfNotNull(plan?.top, plan?.bottom).forEach { CalendarThumb(it, wardrobe, wardrobeVm, Modifier.size(18.dp)) } }
                            }
                        }
                    }
                }
            }
            Button(onClick = { mode = "week"; vm.loadWeek() }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage), shape = RoundedCornerShape(12.dp)) { Text("Plan my week") }
            val selected = state.calendar?.days?.firstOrNull { it.date == state.selectedDate }
            if (selected != null) Surface(Modifier.fillMaxWidth().padding(top = 12.dp), color = DwCard, shape = RoundedCornerShape(15.dp), border = BorderStroke(1.dp, Line)) {
                Column(Modifier.padding(14.dp)) {
                    Text(LocalDate.parse(selected.date).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).uppercase(), color = Sage, fontSize = 10.sp, letterSpacing = 1.3.sp)
                    Text(selected.date, color = Ink, fontFamily = FontFamily.Serif, fontSize = 19.sp)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOfNotNull(selected.top, selected.bottom, selected.shoes, selected.accessory).forEach { CalendarThumb(it, wardrobe, wardrobeVm, Modifier.weight(1f).height(74.dp)) } }
                    TextButton(onClick = { vm.select(selected.date); mode = "day"; vm.suggest() }) { Text("Plan this day →", color = DarkSage) }
                }
            }
        } else if (mode == "day") {
            TextButton(onClick = { mode = "month"; pickSlot = null }) { Text("‹ Calendar", color = DarkSage) }
            val day = state.selected ?: CalendarDay(state.selectedDate)
            Text(LocalDate.parse(day.date).format(java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())), fontFamily = FontFamily.Serif, fontSize = 23.sp, color = Ink)
            if (pickSlot == null) {
                PlannerSlot("Top", day.top, "top", state, wardrobe, wardrobeVm, { pickSlot = "top" }, vm)
                PlannerSlot("Bottom", day.bottom, "bottom", state, wardrobe, wardrobeVm, { pickSlot = "bottom" }, vm)
                listOf("shoes" to "Shoes", "accessory" to "Accessory").forEach { (slot, label) ->
                    PlannerSlot(label, if (slot == "shoes") day.shoes else day.accessory, slot, state, wardrobe, wardrobeVm, { }, vm, suggested = true)
                }
                day.score?.let { score -> Text("Colour score  ${runCatching { score.jsonObject["score"]?.jsonPrimitive?.content ?: score.jsonPrimitive.content }.getOrDefault("")}  ${runCatching { score.jsonObject["verdict"]?.jsonPrimitive?.content.orEmpty() }.getOrDefault("")}", Modifier.padding(top = 8.dp), color = DarkSage, fontSize = 13.sp) }
                state.suggestion?.let { suggestion ->
                    if (suggestion.score != null) Text("Colour score  ${suggestion.score}  ·  ${suggestion.reasons.joinToString(" · ")}", Modifier.padding(top = 9.dp), color = DarkSage, fontSize = 13.sp)
                    suggestion.warnings.forEach { Text("⚠ $it", Modifier.padding(top = 5.dp), color = Danger, fontSize = 12.sp) }
                }
                Button(onClick = vm::suggestOutfit, modifier = Modifier.fillMaxWidth().padding(top = 9.dp), colors = ButtonDefaults.buttonColors(containerColor = Wash), shape = RoundedCornerShape(12.dp)) { Text("Suggest outfit", color = DarkSage) }
                Button(onClick = { vm.planDay(); mode = "month" }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Save plan") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { TextButton(onClick = vm::clearDay) { Text("Clear", color = Danger) } }
            } else {
                Text("Choose a ${pickSlot?.replaceFirstChar(Char::uppercase)}", fontFamily = FontFamily.Serif, fontSize = 20.sp, color = Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) { listOf("all" to "All", "suits" to "Suits you", "not_worn" to "Not worn lately").forEach { (key, title) -> Surface(onClick = { filter = key }, shape = CircleShape, color = if (filter == key) Wash else DwCard, border = BorderStroke(1.dp, Line)) { Text(title, Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = DarkSage, fontSize = 11.sp) } } }
                val cat = when(pickSlot) { "top" -> "topwear"; "bottom" -> "bottomwear"; "shoes" -> "shoes"; else -> "accessories" }
                val availableClosetItems = closetItems.filter { item ->
                    val planned = state.calendar?.days?.any { it.date != day.date && listOf(it.top?.id, it.bottom?.id, it.shoes?.id, it.accessory?.id).contains(item.id) } == true
                    val wornRecently = state.calendar?.lastWorn?.get(item.id)?.let { runCatching { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(it), LocalDate.parse(day.date)) in 0..3 }.getOrDefault(false) } == true
                    item.category == cat && (filter != "suits" || item.colourFit == "suits") && (filter != "not_worn" || !planned && !wornRecently)
                }
                ClosetItemPicker(availableClosetItems, wardrobe, wardrobeVm,
                    subtitle = { item ->
                    val planned = state.calendar?.days?.any { it.date != day.date && listOf(it.top?.id, it.bottom?.id, it.shoes?.id, it.accessory?.id).contains(item.id) } == true
                    val wornRecently = state.calendar?.lastWorn?.get(item.id)?.let { runCatching { java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(it), LocalDate.parse(day.date)) in 0..3 }.getOrDefault(false) } == true
                    if (filter == "not_worn" && (wornRecently || planned)) "Planned recently" else if (planned) "Planned" else state.calendar?.lastWorn?.get(item.id)?.let { "Last worn $it" } ?: "Not worn lately"
                }, onSelect = { item ->
                    val chosen = com.digitalwardrobe.app.data.CalendarItem(item.id,item.name,item.category,item.color,item.imagePath,item.completedPath,item.colourFit)
                    val updated = when(pickSlot) { "top" -> day.copy(top = chosen); "bottom" -> day.copy(bottom = chosen); "shoes" -> day.copy(shoes = chosen); else -> day.copy(accessory = chosen) }
                    vm.updateSelection(updated); pickSlot = null
                })
            }
        } else {
            TextButton(onClick = { mode = "month" }) { Text("‹ Calendar", color = DarkSage) }
            Text("Plan your week", fontFamily = FontFamily.Serif, fontSize = 24.sp, color = Ink)
            val weekMode = state.weekMode
            Text(when (weekMode) {
                WeekMode.NEW -> "Fresh outfit ideas for each day of the week."
                WeekMode.REPEAT -> "The same outfit on each day as last week."
                WeekMode.SHUFFLE -> "Last week's pieces, mixed into new outfits."
            }, Modifier.padding(top = 2.dp), color = Muted, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(WeekMode.NEW to "New picks", WeekMode.REPEAT to "Repeat last week", WeekMode.SHUFFLE to "Shuffle last week").forEach { (choice, title) ->
                    val selected = weekMode == choice
                    Surface(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = { vm.setWeekMode(choice) }),
                        shape = RoundedCornerShape(12.dp), color = if (selected) DarkSage else DwCard,
                        border = BorderStroke(1.dp, if (selected) DarkSage else Line)
                    ) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text(title, color = if (selected) DwOnAccent else DarkSage, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 13.sp)
                        }
                    }
                }
            }
            state.notice?.let { Text(it, Modifier.padding(top = 8.dp), color = Muted, fontSize = 11.sp) }
            state.week.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(DwCard, RoundedCornerShape(12.dp)).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(LocalDate.parse(d.date).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.width(42.dp), color = DarkSage, fontSize = 12.sp)
                    listOfNotNull(d.top, d.bottom, d.shoes).take(2).forEach { CalendarThumb(it, wardrobe, wardrobeVm, Modifier.size(46.dp).padding(end = 4.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(d.top?.name ?: "Top", color = Ink, fontSize = 11.sp)
                        Text(d.bottom?.name ?: "Bottom", color = Muted, fontSize = 11.sp)
                        if (weekMode != WeekMode.NEW && d.from == "new") Text("New pick", color = Sage, fontSize = 10.sp)
                    }
                    TextButton(onClick = { vm.swapWeekDay(i) }) { Text("Swap", color = DarkSage, fontSize = 11.sp) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (weekMode != WeekMode.REPEAT) TextButton(onClick = vm::shuffleWeek) { Text("Shuffle all", color = DarkSage) }
                else Spacer(Modifier.width(8.dp))
                Button(onClick = { vm.saveWeek(); mode = "month" }, colors = ButtonDefaults.buttonColors(containerColor = DarkSage)) { Text("Save 7 days") }
            }
        }
        HorizontalDivider(Modifier.padding(top = 12.dp), color = Line)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Evening reminder · ${formatReminderTime(prefs.hour, prefs.minute)}", color = Ink, fontSize = 14.sp); Text("A nudge to lay out tomorrow's outfit", color = Muted, fontSize = 11.sp) }
            TextButton(onClick = onTime) { Text("Time", color = DarkSage) }
            Switch(checked = reminderEnabled, onCheckedChange = { reminderEnabled = it; prefs.enabled = it; OutfitReminderWork.schedule(wardrobeVm.getApplication()) })
        }
    }
}

private fun formatReminderTime(hour: Int, minute: Int): String {
    val twelveHour = hour % 12
    return "${if (twelveHour == 0) 12 else twelveHour}:${"%02d".format(minute)} ${if (hour < 12) "AM" else "PM"}"
}

@Composable
private fun PlannerSlot(label: String, item: com.digitalwardrobe.app.data.CalendarItem?, slot: String, state: CalendarState, wardrobe: WardrobeState, wardrobeVm: WardrobeViewModel, change: () -> Unit, vm: CalendarViewModel, suggested: Boolean = false) {
    val chosen = item ?: if (suggested) state.suggestion?.let { if (slot == "shoes") it.shoes else it.accessory } else null
    Surface(Modifier.fillMaxWidth().padding(top = 7.dp), color = DwCard, shape = RoundedCornerShape(13.dp), border = BorderStroke(1.dp, Line)) {
        Row(Modifier.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (chosen != null) CalendarThumb(chosen, wardrobe, wardrobeVm, Modifier.size(54.dp)) else Box(Modifier.size(54.dp).clip(RoundedCornerShape(9.dp)).background(Wash), contentAlignment = Alignment.Center) { Text(label.take(1), color = Sage) }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Text(label.uppercase(), color = Muted, fontSize = 9.sp, letterSpacing = 1.sp); Text(chosen?.name ?: "Choose ${label.lowercase()}", color = Ink, fontSize = 13.sp) }
            if (suggested) {
                TextButton(onClick = { vm.addSuggestion(slot) }) { Text("Add", color = DarkSage, fontSize = 11.sp) }
                TextButton(onClick = { vm.other(slot) }) { Text("Other", color = DarkSage, fontSize = 11.sp) }
                TextButton(onClick = { vm.skipSuggestion(slot) }) { Text("Skip", color = Muted, fontSize = 11.sp) }
            } else TextButton(onClick = change) { Text("Change", color = DarkSage, fontSize = 11.sp) }
        }
    }
}

@Composable private fun Label(value: String) { Text(value, color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold) }
@Composable private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = DwCard, unfocusedContainerColor = DwCard,
    focusedIndicatorColor = Sage, unfocusedIndicatorColor = Line,
    focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Sage,
)
private fun parseColor(hex: String?): Color = runCatching {
    val raw = hex?.removePrefix("#") ?: return@runCatching Line
    Color(android.graphics.Color.parseColor("#$raw"))
}.getOrDefault(Line)
