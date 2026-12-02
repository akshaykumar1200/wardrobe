package com.digitalwardrobe.app

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import coil.compose.AsyncImage
import com.digitalwardrobe.app.data.ClosetItem
import java.time.LocalDate
import kotlinx.coroutines.launch

private val AccountInk = Color(0xFF1C1E1A)
private val AccountMuted = Color(0xFF6E7269)
private val AccountSage = Color(0xFF5C6B52)
private val AccountWash = Color(0xFFEDF0EA)
private val AccountLine = Color(0xFFE3E4DE)
private val AccountDanger = Color(0xFF9C5B4E)

@Composable
fun WearLogScreen(
    state: WardrobeState,
    wardrobe: WardrobeViewModel,
    vm: WearViewModel,
    onBack: () -> Unit,
) {
    val wear by vm.state.collectAsState()
    val allClosetItems by wardrobe.calendarItems.collectAsState()
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var logging by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var deleting by remember { mutableStateOf<com.digitalwardrobe.app.data.WearEventDto?>(null) }
    LaunchedEffect(Unit) { vm.load(); wardrobe.loadCalendarItems() }
    if (deleting != null) AlertDialog(
        onDismissRequest = { deleting = null }, title = { Text("Delete this wear entry?") },
        text = { Text("This will remove it from your Wear log.") },
        confirmButton = { TextButton(onClick = { val id = deleting!!.id; deleting = null; scope.launch { vm.delete(id) } }) { Text("Delete", color = AccountDanger) } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
    )
    if (logging) AlertDialog(
        onDismissRequest = { logging = false },
        title = { Text("Log a wear", fontFamily = FontFamily.Serif) },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
                Text("Choose 1–8 pieces and the day you wore them.", color = AccountMuted, fontSize = 13.sp)
                OutlinedButton(onClick = {
                    DatePickerDialog(context, { _, year, month, day -> date = LocalDate.of(year, month + 1, day) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp)) {
                    Text("▦  ${date}", color = AccountInk)
                }
                Spacer(Modifier.height(8.dp))
                ClosetItemPicker(
                    items = allClosetItems,
                    state = state,
                    wardrobe = wardrobe,
                    actionLabel = if (chosen.size >= 8) "Max 8" else if (chosen.isEmpty()) "Choose" else "Selected",
                    onSelect = { item -> if (item.id in chosen) chosen -= item.id else if (chosen.size < 8) chosen += item.id },
                )
                if (allClosetItems.isEmpty()) Text("No closet pieces available.", color = AccountMuted, modifier = Modifier.padding(12.dp))
                Text("${chosen.size} selected", color = AccountMuted, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = chosen.isNotEmpty() && !wear.saving, onClick = {
            scope.launch { if (vm.log(chosen.toList(), date.toString())) { logging = false; chosen = emptySet() } }
        }) { Text(if (wear.saving) "Saving…" else "Log wear", color = AccountSage) } },
        dismissButton = { TextButton(onClick = { logging = false }) { Text("Cancel") } },
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("← Closet", color = AccountSage) }
        Text("HISTORY", color = AccountMuted, fontSize = 10.sp, letterSpacing = 1.7.sp, fontWeight = FontWeight.Medium)
        Text("Wear Log", Modifier.padding(top = 2.dp), color = AccountInk, fontFamily = FontFamily.Serif, fontSize = 30.sp)
        Text("Every outfit you've logged, newest first.", Modifier.padding(top = 6.dp), color = AccountMuted, fontSize = 13.sp)
        Button(onClick = { chosen = emptySet(); date = LocalDate.now(); logging = true }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = AccountSage)) { Text("Log a wear") }
        val ranked = mostWornItems(wear.stats, allClosetItems)
        if (ranked.isNotEmpty()) {
            Text("Most Worn", Modifier.padding(top = 24.dp, bottom = 8.dp), color = AccountInk, fontFamily = FontFamily.Serif, fontSize = 21.sp)
            ranked.take(5).forEach { (item, count) -> WearStatRow(item, count, wear.stats.lastWorn[item.id], state, wardrobe) }
            val least = ranked.minByOrNull { it.second }
            if (least != null) {
                Text("Least Worn", Modifier.padding(top = 14.dp, bottom = 8.dp), color = AccountInk, fontFamily = FontFamily.Serif, fontSize = 21.sp)
                WearStatRow(least.first, least.second, wear.stats.lastWorn[least.first.id], state, wardrobe)
            }
        }
        wear.error?.let { Text(it, Modifier.padding(top = 12.dp), color = AccountDanger) }
        if (wear.loading) Box(Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccountSage) }
        else if (wear.events.isEmpty()) Text("Nothing logged yet. Save an outfit and hit ✓ to record a wear day.", Modifier.fillMaxWidth().padding(top = 22.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(18.dp), color = AccountMuted)
        else {
            Text("Recent wears", Modifier.padding(top = 24.dp, bottom = 8.dp), color = AccountInk, fontFamily = FontFamily.Serif, fontSize = 21.sp)
            wear.events.forEach { event ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Text("▦", color = AccountSage); Text("  ${event.wornOn}", color = AccountInk, fontWeight = FontWeight.Medium) }
                        FlowRowCompat(event.items.map { it.name to it.available })
                    }
                    IconButton(onClick = { deleting = event }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Delete wear entry from ${event.wornOn}" }) { Icon(Icons.Default.Delete, contentDescription = null, tint = AccountMuted) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun FlowRowCompat(items: List<Pair<String, Boolean>>) {
    Column(Modifier.padding(top = 8.dp)) {
        items.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 5.dp)) {
            row.forEach { (name, available) -> Surface(color = if (available) AccountWash else Color(0xFFF8ECE9), shape = RoundedCornerShape(50)) { Text(name, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = if (available) AccountMuted else AccountDanger, fontSize = 11.sp) } }
        } }
    }
}

@Composable
private fun WearStatRow(item: ClosetItem, count: Int, lastWorn: String?, state: WardrobeState, wardrobe: WardrobeViewModel) {
    val path = item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath
    var signedUrl by remember(path, state.session?.accessToken) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, state.session?.accessToken) {
        val token = state.session?.accessToken
        if (path.isNotBlank() && token != null) signedUrl = runCatching { wardrobe.storage.signedUrl(path, token) }.getOrNull()
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).background(Color.White, RoundedCornerShape(13.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(9.dp)).background(AccountWash), contentAlignment = Alignment.Center) {
            if (signedUrl != null) AsyncImage(signedUrl, item.name, Modifier.fillMaxSize()) else Text(item.name.take(1), color = AccountSage)
        }
        Text(item.name, Modifier.weight(1f).padding(horizontal = 10.dp), color = AccountInk, fontSize = 13.sp)
        Text("${count}× · last ${lastWorn ?: "—"}", color = AccountMuted, fontSize = 11.sp)
    }
}

@Composable
fun ChangePasswordScreen(vm: ChangePasswordViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("← Closet", color = AccountSage) }
        Text("ACCOUNT", color = AccountMuted, fontSize = 10.sp, letterSpacing = 1.7.sp, fontWeight = FontWeight.Medium)
        Text("Change your password", Modifier.padding(top = 3.dp, bottom = 18.dp), color = AccountInk, fontFamily = FontFamily.Serif, fontSize = 28.sp)
        PasswordField("Current password", current, { current = it })
        PasswordField("New password", next, { next = it }, "At least 10 characters")
        PasswordField("Confirm new password", confirmation, { confirmation = it })
        state.error?.let { Text(it, Modifier.fillMaxWidth().padding(top = 12.dp).background(Color(0xFFF8ECE9), RoundedCornerShape(10.dp)).padding(12.dp), color = AccountDanger, fontSize = 13.sp) }
        if (state.success) Text("Password updated", Modifier.padding(top = 12.dp), color = AccountSage, fontWeight = FontWeight.Medium)
        Button(onClick = { scope.launch { if (vm.submit(current, next, confirmation)) { current = ""; next = ""; confirmation = "" } } }, enabled = !state.saving && current.isNotBlank() && next.isNotBlank() && confirmation.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 18.dp).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = AccountSage)) { Text(if (state.saving) "Updating…" else "Update Password") }
    }
}

@Composable
private fun PasswordField(label: String, value: String, onChange: (String) -> Unit, hint: String? = null) {
    OutlinedTextField(value, onChange, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp), label = { Text(label) }, placeholder = hint?.let { { Text(it) } }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}
