package com.sakib.callrecorder

import android.Manifest
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(onNav: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val store = remember { RecordingStore(ctx) }
    val recs = remember(AppState.recordingsTick) { store.load() }
    var toRename by remember { mutableStateOf<Rec?>(null) }
    var toDelete by remember { mutableStateOf<Rec?>(null) }
    val resume = AppState.resumeTick
    val micOk = remember(resume) { Perm.has(ctx, Manifest.permission.RECORD_AUDIO) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Call Recorder", style = MaterialTheme.typography.headlineSmall)
        val status = when {
            AppState.recording -> "Recording a call now"
            AppState.monitoring -> "Ready - waiting for calls"
            else -> "Not monitoring. Tap Start monitoring."
        }
        Text(status, color = if (AppState.monitoring) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error)
        if (!micOk) {
            Text("Microphone permission is missing. Open Setup.", color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (AppState.monitoring) {
                OutlinedButton(onClick = { Svc.stop(ctx) }) { Text("Stop monitoring") }
            } else {
                Button(onClick = {
                    Prefs(ctx).monitoringWanted = true
                    if (!Svc.start(ctx)) {
                        Toast.makeText(ctx, "Could not start. Check Setup and Diagnostics.", Toast.LENGTH_LONG).show()
                    }
                }) { Text("Start monitoring") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onNav(Screen.SETUP) }) { Text("Setup") }
            TextButton(onClick = { onNav(Screen.SETTINGS) }) { Text("Settings") }
            TextButton(onClick = { onNav(Screen.DIAG) }) { Text("Diagnostics") }
        }
        Spacer(Modifier.height(8.dp))

        if (recs.isEmpty()) {
            Text("No recordings yet. Make a test call after finishing Setup.")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(recs, key = { it.id }) { rec ->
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
private fun RecordingRow(rec: Rec, store: RecordingStore, onRename: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val active = Player.playingId == rec.id
    val dirLabel = rec.direction.replaceFirstChar { it.uppercase() }
    val title = if (rec.name.isNotBlank()) rec.name else dirLabel + " call"
    val numberText = if (rec.number.isBlank()) "number unknown" else rec.number

    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(Fmt.date(rec.startedAt) + "  |  " + Fmt.dur(rec.durationMs) + "  |  " + numberText,
                style = MaterialTheme.typography.bodySmall)
            val qColor = if (rec.quality == "OK") Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
            Text("Quality: " + rec.quality + "  (" + rec.strategy + " / " + rec.source + ")",
                color = qColor, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { Player.toggle(rec.id, store.fileFor(rec.id)) }) {
                    Text(if (active && Player.isPlaying) "Pause" else "Play")
                }
                OutlinedButton(onClick = { Intents.shareFile(ctx, store.fileFor(rec.id), "audio/mp4") }) {
                    Text("Share")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                Text(Fmt.dur(Player.posMs.toLong()) + " / " + Fmt.dur(Player.durMs.toLong()),
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
