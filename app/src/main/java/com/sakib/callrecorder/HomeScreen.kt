package com.sakib.callrecorder

import android.Manifest
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
    var selecting by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var askDeleteMany by remember { mutableStateOf(false) }
    val resume = AppState.resumeTick
    val micOk = remember(resume) { Perm.has(ctx, Manifest.permission.RECORD_AUDIO) }
    val setupDone = remember(resume) { Prefs(ctx).setupDone }
    // Green only when the set up is finished and the recorder is running; a red dot means the set up
    // still has to be finished in Settings.
    val ready = setupDone && micOk && AppState.monitoring
    var showSetupAsk by remember { mutableStateOf(false) }

    val shown = recs.filter { r ->
        when (tab) {
            1 -> r.direction != "outgoing"
            2 -> r.direction != "incoming"
            3 -> r.fav
            else -> true
        }
    }.filter { r ->
        query.isBlank() || r.contact.contains(query, true) ||
            r.number.contains(query, true) || r.name.contains(query, true)
    }
    val pickedRecs = shown.filter { it.id in picked }
    val pickedFiles = pickedRecs.map { store.fileFor(it.id) }.filter { it.exists() }

    // While a call is being recorded the header says so in its subtitle line: still one line in the
    // same place, so nothing is pushed down and no card comes back above the list.
    val liveWith = AppState.liveWith
    val subtitle = when {
        !AppState.recording -> "Recorded automatically, kept on this phone"
        liveWith.isBlank() -> "Recording"
        else -> "Recording - " + liveWith
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Call Recorder",
            subtitle = subtitle,
            subtitleColor = if (AppState.recording) Color.White else null,
            leading = {
                // The profile replaced the settings gear: photo and name, with Settings inside it.
                // Under it is the small ready dot, which asks for the set up while it is red.
                val profileTick = AppState.profileTick
                val avatar = remember(profileTick) { Profile.photo(ctx) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ProfileAvatar(
                        photo = avatar,
                        size = 30.dp,
                        onClick = { nav(Screen.PROFILE) },
                        borderColor = Color.White.copy(alpha = 0.65f)
                    )
                    ReadyDot(ready = ready) {
                        if (ready) nav(Screen.SETTINGS) else showSetupAsk = true
                    }
                }
            },
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (shown.isNotEmpty()) {
                        IconButton(onClick = {
                            if (selecting) {
                                selecting = false
                                picked = emptySet()
                            } else {
                                selecting = true
                            }
                        }) {
                            AppIcon(if (selecting) Ico.CLOSE else Ico.CHECK, Color.White, 22.dp)
                        }
                    }
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) query = ""
                    }) {
                        AppIcon(Ico.SEARCH, Color.White, 22.dp)
                    }
                }
            }
        ) {
            MiniPlayerStrip()
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                TabItem(Ico.LIST, "ALL", tab == 0, { tab = 0 }, Modifier.weight(1f), Color.White)
                TabItem(Ico.IN_ARROW, "INCOMING", tab == 1, { tab = 1 }, Modifier.weight(1f), Palette.CallIn)
                TabItem(Ico.OUT_ARROW, "OUTGOING", tab == 2, { tab = 2 }, Modifier.weight(1f), Palette.CallOut)
                TabItem(Ico.STAR, "FAVOURITE", tab == 3, { tab = 3 }, Modifier.weight(1f), Color.White)
            }
        }

        Column(modifier = Modifier.weight(1f).navigationBarsPadding()) {
            if (selecting) {
                SelectionBar(
                    count = pickedRecs.size,
                    allSelected = shown.isNotEmpty() && pickedRecs.size == shown.size,
                    onClose = {
                        selecting = false
                        picked = emptySet()
                    },
                    onAll = {
                        picked = if (pickedRecs.size == shown.size) emptySet()
                        else shown.map { it.id }.toSet()
                    },
                    onShare = { Intents.shareFiles(ctx, pickedFiles, "audio/mp4") },
                    onDelete = { askDeleteMany = true }
                )
            }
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
                        tab == 1 -> "No incoming calls recorded yet"
                        tab == 2 -> "No outgoing calls recorded yet"
                        tab == 3 -> "No favourites yet. Tap the star on a recording."
                        else -> "No calls recorded yet"
                    }
                    Text(msg, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(shown, key = { it.id }) { rec ->
                        RecordingRow(
                            rec = rec,
                            store = store,
                            selecting = selecting,
                            selected = rec.id in picked,
                            onToggleSelect = {
                                picked = if (rec.id in picked) picked - rec.id else picked + rec.id
                            },
                            onStartSelecting = {
                                selecting = true
                                picked = picked + rec.id
                            },
                            onRename = { toRename = rec },
                            onDelete = { toDelete = rec },
                            onFavourite = {
                                store.setFavorite(rec.id, !rec.fav)
                                AppState.recordingsTick++
                            },
                            onPlay = {
                                if (Player.playingId == rec.id) {
                                    if (Player.isPlaying) Player.pause() else Player.resume()
                                } else {
                                    // Play it in the small player at the top of this screen.
                                    Player.playQueue(shown, shown.indexOf(rec), store)
                                }
                            }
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

    if (askDeleteMany) {
        AlertDialog(
            onDismissRequest = { askDeleteMany = false },
            title = { Text("Delete " + pickedRecs.size + " recordings?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    for (r in pickedRecs) {
                        if (Player.playingId == r.id) Player.release()
                        store.delete(r.id)
                    }
                    askDeleteMany = false
                    selecting = false
                    picked = emptySet()
                    AppState.recordingsTick++
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { askDeleteMany = false }) { Text("Cancel") } }
        )
    }

    if (showSetupAsk) {
        AlertDialog(
            onDismissRequest = { showSetupAsk = false },
            title = { Text("Set up Call Recorder") },
            text = {
                Text(
                    "The set up is not finished, so calls are not being recorded yet. Open the settings " +
                        "and finish the steps: the permissions, the accessibility service and the phone's " +
                        "battery setting."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSetupAsk = false
                    nav(Screen.SETTINGS)
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = { showSetupAsk = false }) { Text("Later") }
            }
        )
    }
}

@Composable
private fun TabItem(
    icon: Ico,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    iconColor: Color
) {
    val alpha = if (selected) 1f else 0.65f
    Column(
        modifier = modifier.clickable { onClick() }.padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(icon, iconColor.copy(alpha = alpha), 22.dp)
        Text(
            label,
            color = Color.White.copy(alpha = alpha),
            fontSize = 11.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(3.dp)
                .background(if (selected) Color.White else Color.Transparent)
        )
    }
}

/**
 * The player, small and pinned in the header just above the ALL / INCOMING / OUTGOING / FAVOURITE
 * tabs. It plays the call without opening another screen and takes only one thin line of space.
 */
@Composable
private fun MiniPlayerStrip() {
    val rec = Player.current ?: return

    // Move the progress line along while the call plays; barely tick while it is paused.
    LaunchedEffect(Player.playingId) {
        while (Player.playingId != null) {
            Player.refresh()
            delay(if (Player.isPlaying) 300L else 900L)
        }
    }

    val who = when {
        rec.name.isNotBlank() -> rec.name
        rec.contact.isNotBlank() -> rec.contact
        rec.number.isNotBlank() -> rec.number
        else -> "Unknown caller"
    }
    val initial = who.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    val total = if (Player.durMs > 0) Player.durMs else rec.durationMs.toInt()
    val progress = if (total > 0) (Player.posMs.toFloat() / total).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.16f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(30.dp).background(Color.White.copy(alpha = 0.30f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(initial, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    who,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    Fmt.dur(Player.posMs.toLong()) + " / " + Fmt.dur(total.toLong()),
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            MiniPlayerButton(Ico.PREV, Player.hasPrev, 16.dp) { Player.prev() }
            MiniPlayerButton(if (Player.isPlaying) Ico.PAUSE else Ico.PLAY, true, 18.dp) {
                if (Player.isPlaying) Player.pause() else Player.resume()
            }
            MiniPlayerButton(Ico.NEXT, Player.hasNext, 16.dp) { Player.next() }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.28f))) {
            Box(Modifier.fillMaxWidth(progress).height(2.dp).background(Color.White))
        }
    }
}

@Composable
private fun MiniPlayerButton(icon: Ico, enabled: Boolean, iconSize: Dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(32.dp).clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(icon, Color.White.copy(alpha = if (enabled) 1f else 0.40f), iconSize)
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onAll: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant),
        border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { AppIcon(Ico.CLOSE, scheme.onSurfaceVariant, 20.dp) }
            Text(
                if (count == 0) "Select recordings" else count.toString() + " selected",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAll) { Text(if (allSelected) "None" else "All") }
            IconButton(enabled = count > 0, onClick = onShare) {
                AppIcon(Ico.SHARE, if (count > 0) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.4f), 20.dp)
            }
            IconButton(enabled = count > 0, onClick = onDelete) {
                AppIcon(Ico.TRASH, if (count > 0) scheme.error else scheme.onSurfaceVariant.copy(alpha = 0.4f), 20.dp)
            }
        }
    }
}

/**
 * The small dot under the profile picture: green while the recorder is ready for calls, red while the
 * set up is not finished. Tapping it opens Settings, or asks for the set up first.
 */
@Composable
private fun ReadyDot(ready: Boolean, onTap: () -> Unit) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clickable(
                onClickLabel = if (ready) "Open settings" else "Set up Call Recorder",
                onClick = onTap
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(if (ready) Palette.CallIn else Palette.CallOut, CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.75f), CircleShape)
        )
    }
}

@Composable
private fun MetaDot() {
    Box(
        Modifier
            .padding(horizontal = 6.dp)
            .size(3.dp)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape)
    )
}

@Composable
private fun RecordingRow(
    rec: Rec,
    store: RecordingStore,
    selecting: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onStartSelecting: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onFavourite: () -> Unit,
    onPlay: () -> Unit
) {
    val ctx = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember(rec.id) { mutableStateOf(false) }
    var details by remember(rec.id) { mutableStateOf(false) }
    val active = Player.playingId == rec.id

    val who = when {
        rec.name.isNotBlank() -> rec.name
        rec.contact.isNotBlank() -> rec.contact
        rec.number.isNotBlank() -> rec.number
        else -> "Unknown caller"
    }
    val initial = who.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    val outgoing = rec.direction == "outgoing"
    val file = store.fileFor(rec.id)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) scheme.primaryContainer.copy(alpha = 0.40f) else scheme.surface
        ),
        border = BorderStroke(
            1.dp,
            if (selected) scheme.primary.copy(alpha = 0.75f) else scheme.outline.copy(alpha = 0.20f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(rec.id, selecting) {
                        detectTapGestures(
                            onTap = { if (selecting) onToggleSelect() else details = !details },
                            onLongPress = { if (selecting) onToggleSelect() else onStartSelecting() }
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Bulk-select tick: small, and on the left so the card stays readable.
                if (selecting) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .background(
                                if (selected) scheme.primary else Color.Transparent,
                                CircleShape
                            )
                            .border(
                                width = 1.5.dp,
                                color = if (selected) scheme.primary else scheme.outline.copy(alpha = 0.6f),
                                shape = CircleShape
                            )
                            .clickable { onToggleSelect() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) AppIcon(Ico.CHECK, scheme.onPrimary, 13.dp)
                    }
                    Spacer(Modifier.width(8.dp))
                }

                // Profile: initials in a gradient circle, with the call direction on it.
                Box {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                Brush.linearGradient(listOf(scheme.primary, scheme.primaryContainer)),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(initial, color = scheme.onPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                    if (selecting) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .border(
                                    width = 2.dp,
                                    color = if (selected) scheme.primary else scheme.outline.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(19.dp)
                            .background(scheme.surface, CircleShape),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            if (outgoing) Ico.OUT_ARROW else Ico.IN_ARROW,
                            if (outgoing) Palette.CallOut else Palette.CallIn,
                            11.dp
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        who,
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (rec.number.isNotBlank()) {
                        Text(
                            rec.number,
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            Fmt.clock(rec.startedAt),
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        MetaDot()
                        Text(
                            Fmt.day(rec.startedAt),
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        MetaDot()
                        Text(
                            Fmt.dur(rec.durationMs),
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (rec.fav) {
                            Spacer(Modifier.width(6.dp))
                            AppIcon(Ico.STAR, scheme.primary, 13.dp)
                        }
                    }
                    if (rec.quality == "SILENT" || rec.quality == "QUIET") {
                        Text(
                            if (rec.quality == "SILENT") "No sound captured - turn on Accessibility (Setup step 5)"
                            else "Very quiet",
                            color = scheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2
                        )
                    }
                }

                // Play / pause, as a button, not a word. While bulk selecting it steps aside for
                // the small tick on the left.
                if (!selecting) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .background(scheme.primary.copy(alpha = 0.14f), CircleShape)
                            .clickable { onPlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcon(
                            if (active && Player.isPlaying) Ico.PAUSE else Ico.PLAY,
                            scheme.primary,
                            20.dp
                        )
                    }
                }

                // Everything else lives behind the three dots.
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        AppIcon(Ico.MORE, scheme.onSurfaceVariant, 20.dp)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (active && Player.isPlaying) "Pause" else "Play") },
                            onClick = {
                                menuOpen = false
                                onPlay()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = {
                                menuOpen = false
                                Intents.shareFile(ctx, file, "audio/mp4")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (rec.fav) "Remove from favourites" else "Add to favourites") },
                            onClick = {
                                menuOpen = false
                                onFavourite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Select") },
                            onClick = {
                                menuOpen = false
                                onStartSelecting()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = {
                                menuOpen = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = scheme.error) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            if (details) {
                Text(
                    rec.strategy + " - " + rec.source + " - " + Fmt.size(rec.sizeBytes),
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp, start = 4.dp)
                )
            }
        }
    }
}
