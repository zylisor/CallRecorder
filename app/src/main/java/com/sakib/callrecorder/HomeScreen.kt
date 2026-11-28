package com.sakib.callrecorder

import android.Manifest
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(nav: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val store = remember { RecordingStore(ctx) }
    val recs = remember(AppState.recordingsTick) { store.load() }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var toRename by remember { mutableStateOf<Rec?>(null) }
    var toDelete by remember { mutableStateOf<Rec?>(null) }
    val resume = AppState.resumeTick
    val micOk = remember(resume) { Perm.has(ctx, Manifest.permission.RECORD_AUDIO) }

    val shown = recs.filter { r ->
        when (tab) {
            0 -> r.direction != "outgoing"
            1 -> r.direction != "incoming"
            else -> r.fav
        }
    }.filter { r ->
        query.isBlank() || r.contact.contains(query, true) ||
            r.number.contains(query, true) || r.name.contains(query, true)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Call Recorder",
            subtitle = "Recorded automatically, kept on this phone",
            leading = {
                IconButton(onClick = { nav(Screen.SETTINGS) }) {
                    AppIcon(Ico.GEAR, Color.White, 26.dp)
                }
            },
            trailing = {
                IconButton(onClick = {
                    searchOpen = !searchOpen
                    if (!searchOpen) query = ""
                }) {
                    AppIcon(Ico.SEARCH, Color.White, 22.dp)
                }
            }
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                TabItem(Ico.IN_ARROW, "INCOMING", tab == 0, { tab = 0 }, Modifier.weight(1f))
                TabItem(Ico.OUT_ARROW, "OUTGOING", tab == 1, { tab = 1 }, Modifier.weight(1f))
                TabItem(Ico.STAR, "FAVOURITE", tab == 2, { tab = 2 }, Modifier.weight(1f))
            }
        }

        Column(modifier = Modifier.weight(1f).navigationBarsPadding()) {
            StatusStrip(
                micOk = micOk,
                onSetup = { nav(Screen.SETUP) },
                onTurnOn = {
                    Prefs(ctx).monitoringWanted = true
                    if (!Svc.start(ctx)) {
                        Toast.makeText(ctx, "Could not start. Open Settings > Setup guide.", Toast.LENGTH_LONG).show()
                    }
                }
            )
            BothVoicesCard(onOpenAdb = { nav(Screen.ADB) })
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search name or number") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            if (shown.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val msg = when {
                        query.isNotBlank() -> "Nothing found"
                        tab == 0 -> "No incoming calls recorded yet"
                        tab == 1 -> "No outgoing calls recorded yet"
                        else -> "No favourites yet. Tap the star on a recording."
                    }
                    Text(msg, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(shown, key = { it.id }) { rec ->
                        RecordingRow(
                            rec = rec,
                            store = store,
                            onRename = { toRename = rec },
                            onDelete = { toDelete = rec }
                        )
                    }
                }
            }
        }
    }

    toRename?.let { r ->
        var text by remember(r.id) { mutableStateOf(r.name) }
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text("Rename recording") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.rename(r.id, text.trim())
                    toRename = null
                    AppState.recordingsTick++
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { toRename = null }) { Text("Cancel") } }
        )
    }

    toDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete recording?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    if (Player.playingId == r.id) Player.release()
                    store.delete(r.id)
                    toDelete = null
                    AppState.recordingsTick++
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TabItem(icon: Ico, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val alpha = if (selected) 1f else 0.65f
    Column(
        modifier = modifier.clickable { onClick() }.padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(icon, Color.White.copy(alpha = alpha), 24.dp)
        Text(label, color = Color.White.copy(alpha = alpha), fontSize = 13.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(3.dp)
                .background(if (selected) Color.White else Color.Transparent)
        )
    }
}

@Composable
private fun StatusStrip(micOk: Boolean, onSetup: () -> Unit, onTurnOn: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val text: String
    val color: Color
    if (AppState.recording) {
        text = "Recording: " + (if (AppState.liveWith.isEmpty()) "call" else AppState.liveWith)
        color = scheme.error
    } else if (!micOk) {
        text = "Permissions needed"
        color = scheme.error
    } else if (AppState.monitoring) {
        text = "Ready - waiting for calls"
        color = scheme.tertiary
    } else {
        text = "Recorder is off"
        color = scheme.error
    }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(16.dp).background(color.copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(8.dp).background(color, CircleShape))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                color = scheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            if (!AppState.recording) {
                if (!micOk) {
                    TextButton(onClick = onSetup) { Text("Open setup") }
                } else if (!AppState.monitoring) {
                    TextButton(onClick = onTurnOn) { Text("Turn on") }
                }
            }
        }
    }
}

@Composable
private fun RecordingRow(rec: Rec, store: RecordingStore, onRename: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var expanded by remember(rec.id) { mutableStateOf(false) }
    val active = Player.playingId == rec.id

    val who = when {
        rec.name.isNotBlank() -> rec.name
        rec.contact.isNotBlank() -> rec.contact
        rec.number.isNotBlank() -> rec.number
        else -> "Unknown caller"
    }
    val showNumber = rec.number.isNotBlank() && who != rec.number
    val sub = Fmt.date(rec.startedAt) + "  |  " + Fmt.dur(rec.durationMs) +
        (if (showNumber) "  |  " + rec.number else "")
    val initial = who.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(
                            Brush.linearGradient(listOf(scheme.primary, scheme.primaryContainer)),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(initial, color = scheme.onPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(who, color = scheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text(sub, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (rec.quality == "SILENT" || rec.quality == "QUIET") {
                        Text(
                            if (rec.quality == "SILENT") "No sound captured - turn on Accessibility (Setup step 5)"
                            else "Very quiet",
                            color = scheme.error, style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                IconButton(onClick = {
                    store.setFavorite(rec.id, !rec.fav)
                    AppState.recordingsTick++
                }) {
                    AppIcon(
                        if (rec.fav) Ico.STAR else Ico.STAR_OUTLINE,
                        if (rec.fav) scheme.primary else scheme.onSurfaceVariant,
                        24.dp
                    )
                }
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { Player.toggle(rec.id, store.fileFor(rec.id)) }) {
                        Text(if (active && Player.isPlaying) "Pause" else "Play")
                    }
                    OutlinedButton(onClick = { Intents.shareFile(ctx, store.fileFor(rec.id), "audio/mp4") }) {
                        Text("Share")
                    }
                    TextButton(onClick = onRename) { Text("Rename") }
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
                if (active) {
                    LaunchedEffect(Player.isPlaying) {
                        while (Player.isPlaying) {
                            Player.refresh()
                            delay(250)
                        }
                    }
                    val maxMs = if (Player.durMs > 0) Player.durMs.toFloat() else 1f
                    Slider(
                        value = Player.posMs.toFloat().coerceIn(0f, maxMs),
                        onValueChange = { Player.seekTo(it.toInt()) },
                        valueRange = 0f..maxMs
                    )
                    Text(
                        Fmt.dur(Player.posMs.toLong()) + " / " + Fmt.dur(Player.durMs.toLong()),
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
