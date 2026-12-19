package com.digitalwardrobe.app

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.digitalwardrobe.app.data.*

private val OutfitInk = DwInk
private val OutfitMuted = DwMuted
private val OutfitLine = DwLine
private val OutfitSage = DwAccent
private val OutfitWash = DwWash
private val OutfitDanger = DwDanger
private val builderSlots = listOf("topwear" to "Top", "bottomwear" to "Bottom", "shoes" to "Shoes", "accessories" to "Accessory")

@Composable
fun OutfitsScreen(vm: OutfitsViewModel, state: OutfitsState, wardrobeState: WardrobeState, wardrobe: WardrobeViewModel) {
    var activeSlot by remember { mutableStateOf("topwear") }
    var outfitName by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<OutfitDto?>(null) }
    var wasSaving by remember { mutableStateOf(false) }
    LaunchedEffect(state.saving, state.selectedIds) {
        if (wasSaving && !state.saving && state.selectedIds.isEmpty()) outfitName = ""
        wasSaving = state.saving
    }
    if (deleteTarget != null) AlertDialog(
        onDismissRequest = { deleteTarget = null },
        title = { Text("Delete this outfit?") },
        text = { Text("${deleteTarget?.name} will be removed from your saved outfits.") },
        confirmButton = { TextButton(onClick = { deleteTarget?.let { vm.delete(it.id) }; deleteTarget = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete", color = OutfitDanger) } },
        dismissButton = { TextButton(onClick = { deleteTarget = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp)) {
        Text("STYLE LAB", color = OutfitMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.5.sp)
        Text("Outfits", Modifier.padding(top = 2.dp), color = OutfitInk, fontFamily = FontFamily.Serif, fontSize = 30.sp)
        Text("Recommendations are scored out of 100 on color harmony: accents, contrast, warm/cool balance and whether your shoes pick up a color already in the outfit.", Modifier.padding(top = 5.dp), color = OutfitMuted, fontSize = 13.sp, lineHeight = 19.sp)

        Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Recommended Today", Modifier.weight(1f), color = OutfitInk, fontFamily = FontFamily.Serif, fontSize = 22.sp)
            TextButton(onClick = vm::retry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Refresh", color = OutfitSage) }
        }
        state.error?.let { ErrorCard(it, vm::retry) }
        when {
            state.loading -> Box(Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = OutfitSage) }
            state.recommendations.isEmpty() -> EmptyCard(state.guidance ?: "No scorable combinations yet.", "✦")
            else -> state.recommendations.forEachIndexed { index, suggestion -> RecommendationCard(
                suggestion = suggestion, state = wardrobeState, wardrobe = wardrobe,
                saving = state.saving,
                onOpen = { vm.openSuggestion(suggestion); activeSlot = "topwear" },
                onSave = { vm.saveSuggestion(suggestion) },
            ) }
        }

        Text("Build an Outfit", Modifier.padding(top = 22.dp, bottom = 10.dp), color = OutfitInk, fontFamily = FontFamily.Serif, fontSize = 22.sp)
        Card(colors = CardDefaults.cardColors(containerColor = DwCard), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, OutfitLine)) {
            Column(Modifier.padding(14.dp)) {
                Text(if (state.selectedIds.isEmpty()) "Choose pieces from your closet. 2–8 garments score live." else "Selected pieces", color = OutfitMuted, fontSize = 12.sp)
                val selectedItems = state.items.filter { it.id in state.selectedIds }
                selectedItems.forEach { item ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutfitThumb(item.id, item.imagePath, item.name, wardrobeState, wardrobe, Modifier.size(38.dp))
                        Text(item.name, Modifier.weight(1f).padding(horizontal = 9.dp), color = OutfitInk, fontSize = 13.sp)
                        TextButton(onClick = { vm.pickPiece(item.id) }, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Remove ${item.name}" }) { Text("Remove", color = OutfitDanger, fontSize = 12.sp) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    builderSlots.forEach { (category, label) ->
                        FilterChip(selected = activeSlot == category, onClick = { activeSlot = category }, label = { Text(label, fontSize = 11.sp) })
                    }
                }
                val candidates = state.items.filter { it.category == activeSlot }
                if (candidates.isEmpty()) Text("No ${builderSlots.first { it.first == activeSlot }.second.lowercase()} pieces in your closet yet.", Modifier.padding(vertical = 12.dp), color = OutfitMuted, fontSize = 12.sp)
                else ClosetItemPicker(
                    items = candidates, state = wardrobeState, wardrobe = wardrobe,
                    subtitle = { if (it.id in state.selectedIds) "Selected · tap to remove" else if (state.selectedIds.size >= 8) "Outfit limit reached" else "Add to outfit" },
                    actionLabel = if (candidates.any { it.id in state.selectedIds }) "Toggle" else "Add",
                    onSelect = { vm.pickPiece(it.id) },
                )
                if (state.scoring) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.size(20.dp), color = OutfitSage, strokeWidth = 2.dp) }
                state.score?.let { ScoreCard(it) }
                OutlinedTextField(value = outfitName, onValueChange = { outfitName = it.take(120) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Outfit name (optional)") }, singleLine = true)
                Button(onClick = { vm.save(outfitName) }, enabled = state.selectedIds.isNotEmpty() && !state.saving,
                    modifier = Modifier.fillMaxWidth().padding(top = 9.dp).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = OutfitSage), shape = RoundedCornerShape(12.dp)) {
                    Text(if (state.saving) "Saving…" else "Save outfit")
                }
                state.error?.let { Text(it, Modifier.padding(top = 8.dp), color = OutfitDanger, fontSize = 12.sp) }
            }
        }

        Text("Saved Outfits", Modifier.padding(top = 24.dp, bottom = 10.dp), color = OutfitInk, fontFamily = FontFamily.Serif, fontSize = 22.sp)
        when {
            state.loading && state.outfits.isEmpty() -> Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = OutfitSage) }
            state.outfits.isEmpty() -> EmptyCard("No saved outfits yet.", "◇")
            else -> state.outfits.forEach { outfit -> SavedOutfitCard(outfit, wardrobeState, wardrobe, state.deletingId == outfit.id, onDelete = { deleteTarget = outfit }) }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun RecommendationCard(suggestion: OutfitSuggestion, state: WardrobeState, wardrobe: WardrobeViewModel, saving: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), colors = CardDefaults.cardColors(containerColor = DwCard), shape = RoundedCornerShape(16.dp), border = androidx.compose.foundation.BorderStroke(1.dp, OutfitLine)) {
        Column(Modifier.padding(13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(suggestion.verdict.uppercase(), Modifier.background(OutfitWash, RoundedCornerShape(40.dp)).padding(horizontal = 11.dp, vertical = 6.dp), color = OutfitSage, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f)); Text("${suggestion.score}/100", color = OutfitInk, fontFamily = FontFamily.Serif, fontSize = 21.sp)
            }
            suggestion.items.forEach { item ->
                Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutfitThumb(item.id, item.imagePath.orEmpty(), item.name, state, wardrobe, Modifier.size(42.dp))
                    Column(Modifier.padding(start = 9.dp)) { Text(item.name, color = OutfitInk, fontSize = 13.sp); Text(item.category.replaceFirstChar(Char::uppercase), color = OutfitMuted, fontSize = 11.sp) }
                }
            }
            suggestion.notes.forEach { Text(it, Modifier.padding(top = 5.dp), color = OutfitMuted, fontSize = 11.sp, lineHeight = 15.sp) }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpen, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Open in builder", color = OutfitSage, fontSize = 12.sp) }
                Button(onClick = onSave, enabled = !saving, modifier = Modifier.weight(1f).heightIn(min = 48.dp), colors = ButtonDefaults.buttonColors(containerColor = OutfitSage)) { Text("Save", fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun SavedOutfitCard(outfit: OutfitDto, state: WardrobeState, wardrobe: WardrobeViewModel, deleting: Boolean, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(bottom = 9.dp), colors = CardDefaults.cardColors(containerColor = DwCard), shape = RoundedCornerShape(15.dp), border = androidx.compose.foundation.BorderStroke(1.dp, OutfitLine)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(outfit.name, color = OutfitInk, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Row(Modifier.padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    outfit.items.take(4).forEach { item -> OutfitThumb(item.itemId, item.imagePath.orEmpty(), if (item.available) item.name else "${item.name} (unavailable)", state, wardrobe, Modifier.size(48.dp)) }
                }
                if (outfit.items.isEmpty()) Text("No garments", Modifier.padding(top = 5.dp), color = OutfitMuted, fontSize = 11.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                outfit.score?.let { Text("$it/100", color = OutfitSage, fontFamily = FontFamily.Serif, fontSize = 18.sp) }
                TextButton(onClick = onDelete, enabled = !deleting, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Delete ${outfit.name}" }) { Text(if (deleting) "Deleting…" else "Delete", color = OutfitDanger, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun ScoreCard(score: OutfitScoreResult) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).background(OutfitWash, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Text("${score.verdict.replaceFirstChar(Char::uppercase)} · ${score.score}/100", color = OutfitSage, fontFamily = FontFamily.Serif, fontSize = 19.sp)
        score.notes.forEach { Text(it, Modifier.padding(top = 4.dp), color = OutfitMuted, fontSize = 11.sp) }
    }
}

@Composable
private fun EmptyCard(message: String, icon: String) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = DwCard), shape = RoundedCornerShape(15.dp), border = androidx.compose.foundation.BorderStroke(1.dp, OutfitLine)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(icon, color = OutfitSage, fontSize = 24.sp)
            Text(message, Modifier.padding(top = 6.dp), color = OutfitMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ErrorCard(message: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(DwCard, RoundedCornerShape(15.dp)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = OutfitDanger, fontSize = 13.sp)
        TextButton(onClick = retry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry", color = OutfitSage) }
    }
}

@Composable
private fun OutfitThumb(itemId: String?, original: String, name: String, state: WardrobeState, wardrobe: WardrobeViewModel, modifier: Modifier = Modifier) {
    // Outfit data only carries the original cut-out; the closet knows the clean AI picture, as on the closet cards.
    val path = state.items.firstOrNull { it.id == itemId }?.completedPath?.takeIf(String::isNotBlank) ?: original
    var url by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, state.session?.accessToken) {
        val token = state.session?.accessToken
        if (path.isNotBlank() && token != null) url = runCatching { wardrobe.storage.signedUrl(path, token) }.getOrNull()
    }
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(OutfitWash), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(model = url, contentDescription = name, modifier = Modifier.fillMaxSize())
        else Text(name.firstOrNull()?.uppercase() ?: "?", color = OutfitSage, fontFamily = FontFamily.Serif, fontSize = 19.sp)
    }
}
