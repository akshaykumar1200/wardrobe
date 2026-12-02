package com.digitalwardrobe.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import coil.compose.AsyncImage
import com.digitalwardrobe.app.data.ClosetItem
import com.digitalwardrobe.app.data.ManualItemInput
import kotlinx.coroutines.launch

private val closetCategories = listOf("topwear", "bottomwear", "shoes", "accessories", "other")
private val closetInk = Color(0xFF1C1E1A)
private val closetMuted = Color(0xFF6E7269)
private val closetSage = Color(0xFF5C6B52)
private val closetWash = Color(0xFFEDF0EA)
private val closetDanger = Color(0xFF9C5B4E)
private val colorChoices = listOf("#7d8c71", "#202124", "#ffffff", "#808080", "#c62828", "#ef6c00", "#f9a825", "#2e7d32", "#00897b", "#1565c0", "#6a1b9a", "#8d6e63", "#f8bbd0", "#90caf9", "#d7ccc8")

@Composable
private fun ClosetPhoto(path: String, name: String, vm: WardrobeViewModel, state: WardrobeState, modifier: Modifier = Modifier) {
    var url by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, state.session?.accessToken) {
        val token = state.session?.accessToken
        if (path.isNotBlank() && token != null) url = runCatching { vm.storage.signedUrl(path, token) }.getOrNull()
    }
    Box(modifier.background(closetWash), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(url, name, Modifier.fillMaxSize())
        else Text(name.firstOrNull()?.uppercase() ?: "?", color = closetSage, fontFamily = FontFamily.Serif, fontSize = 48.sp)
    }
}

@Composable
fun ClosetItemPicker(
    items: List<ClosetItem>,
    state: WardrobeState,
    wardrobe: WardrobeViewModel,
    subtitle: (ClosetItem) -> String = { it.category.replaceFirstChar(Char::uppercase) },
    actionLabel: String = "Choose",
    onSelect: (ClosetItem) -> Unit,
) {
    items.forEach { item ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            ClosetPhoto(item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath, item.name, wardrobe, state,
                Modifier.size(54.dp).clip(RoundedCornerShape(9.dp)))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(item.name, color = closetInk)
                Text(subtitle(item), color = closetMuted, fontSize = 11.sp)
            }
            TextButton(onClick = { onSelect(item) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(actionLabel, color = closetSage) }
        }
    }
}

@Composable
fun ClosetItemDetailScreen(item: ClosetItem, state: WardrobeState, wardrobe: WardrobeViewModel, onBack: () -> Unit,
    onDeleted: () -> Unit, onPickPhoto: () -> Unit, onTakePhoto: () -> Unit, manualPhoto: ByteArray?) {
    val editor = remember { ClosetViewModel(wardrobe.createClosetRepository()) }
    val editState by editor.edit.collectAsState()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var name by remember(item.id) { mutableStateOf(item.name) }
    var category by remember(item.id) { mutableStateOf(item.category) }
    var color by remember(item.id) { mutableStateOf(item.color ?: item.colors?.firstOrNull()?.hex ?: "#7d8c71") }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val dirty = editing && (name != item.name || category != item.category || color != (item.color ?: item.colors?.firstOrNull()?.hex ?: "#7d8c71"))
    BackHandler { if (dirty) confirmLeave = true else onBack() }
    if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false }, title = { Text("Discard changes?") },
        text = { Text("Your edits to ${item.name} will be lost.") }, confirmButton = { TextButton(onClick = { confirmLeave = false; onBack() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") } })
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete ${item.name}?") },
        text = { Text("This will remove this piece from your closet.") },
        confirmButton = { TextButton(enabled = !deleting, onClick = { deleting = true; scope.launch { if (editor.delete(item)) onDeleted(); deleting = false; confirmDelete = false } }) { Text(if (deleting) "Deleting…" else "Delete", color = closetDanger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = { if (dirty) confirmLeave = true else onBack() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("← Back", color = closetSage) }
        ClosetPhoto(item.completedPath?.takeIf(String::isNotBlank) ?: item.imagePath, item.name, wardrobe, state,
            Modifier.fillMaxWidth().height(290.dp).clip(RoundedCornerShape(18.dp)))
        Text(item.name, Modifier.padding(top = 16.dp), color = closetInk, fontFamily = FontFamily.Serif, fontSize = 28.sp)
        if (editing) {
            OutlinedTextField(name, { name = it.take(120) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Name") }, singleLine = true)
            CategoryField(category) { category = it }
            ColorField(color, onSelect = { color = it })
            editState.error?.let { Text(it, Modifier.padding(top = 8.dp), color = closetDanger) }
            Button(onClick = { scope.launch { if (editor.save(item.id, name, category, color)) editing = false } }, enabled = !editState.saving,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = closetSage)) { Text(if (editState.saving) "Saving…" else "Save Changes") }
            TextButton(onClick = { name = item.name; category = item.category; color = item.color ?: "#7d8c71"; editing = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Cancel", color = closetMuted) }
        } else {
            Text(item.category.replaceFirstChar(Char::uppercase), Modifier.padding(top = 8.dp), color = closetMuted)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).background(runCatching { Color(android.graphics.Color.parseColor(color)) }.getOrDefault(closetWash)))
                Text("  $color", color = closetMuted)
            }
            Button(onClick = { editing = true }, modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = closetSage)) { Text("Edit") }
            OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp)) { Text("Delete", color = closetDanger) }
        }
        editState.error?.let { Text(it, Modifier.padding(top = 8.dp), color = closetDanger) }
    }
}

@Composable
fun ManualItemScreen(wardrobe: WardrobeViewModel, state: WardrobeState, photo: ByteArray?, onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit, onCancel: () -> Unit, onAdded: () -> Unit) {
    val editor = remember { ClosetViewModel(wardrobe.createClosetRepository()) }
    val editState by editor.edit.collectAsState()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("topwear") }
    var color by remember { mutableStateOf("#7d8c71") }
    var confirmLeave by remember { mutableStateOf(false) }
    val hasInput = name.isNotBlank() || photo != null || category != "topwear" || color != "#7d8c71"
    BackHandler { if (hasInput) confirmLeave = true else onCancel() }
    if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false }, title = { Text("Discard this piece?") },
        text = { Text("Your new piece details will be lost.") },
        confirmButton = { TextButton(onClick = { confirmLeave = false; onCancel() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Keep editing") } })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        TextButton(onClick = { if (hasInput) confirmLeave = true else onCancel() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("← Closet", color = closetSage) }
        Text("Add a Piece", color = closetInk, fontFamily = FontFamily.Serif, fontSize = 28.sp)
        OutlinedTextField(name, { name = it.take(120) }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), label = { Text("Name") }, singleLine = true, supportingText = { Text("1–120 characters") })
        CategoryField(category) { category = it }
        ColorField(color, onSelect = { color = it })
        Text("Photo (optional)", Modifier.padding(top = 14.dp), color = closetMuted, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Gallery") }
            OutlinedButton(onClick = onTakePhoto, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Camera") }
        }
        if (photo != null) Text("Photo selected", Modifier.padding(top = 5.dp), color = closetSage)
        editState.error?.let { Text(it, Modifier.padding(top = 8.dp), color = closetDanger) }
        Button(onClick = { scope.launch {
            if (name.trim().isEmpty() || name.trim().length > 120) { editor.add(ManualItemInput(name, category, color)); return@launch }
            val imagePath = try { photo?.let { wardrobe.uploadManualPhoto(it) } } catch (e: Exception) { editor.setError(e.message ?: "Could not upload the photo"); return@launch }
            if (editor.add(ManualItemInput(name, category, color, imagePath)) != null) onAdded()
        } }, enabled = !editState.saving, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = closetSage)) { Text(if (editState.saving) "Saving…" else "Add to closet") }
    }
}

@Composable
private fun CategoryField(value: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Category: ${value.replaceFirstChar(Char::uppercase)}", color = closetInk) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            closetCategories.forEach { category -> DropdownMenuItem(text = { Text(category.replaceFirstChar(Char::uppercase)) }, onClick = { onSelect(category); expanded = false }) }
        }
    }
}

@Composable
private fun ColorField(value: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Color Accent", color = closetMuted, fontSize = 12.sp)
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Box(Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).background(runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(closetWash)))
            Text("  $value", color = closetInk)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            colorChoices.forEach { hex -> DropdownMenuItem(
                text = { Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(20.dp).clip(RoundedCornerShape(10.dp)).background(Color(android.graphics.Color.parseColor(hex))))
                    Text("  $hex", color = closetInk)
                } }, onClick = { onSelect(hex); expanded = false }) }
        }
    }
}
