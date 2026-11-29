package com.sakib.callrecorder

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The music-player style screen for the call that is playing: the person's picture in the middle,
 * their number and the details under it, a seek bar, and buttons to skip to the previous or the
 * next recording.
 */
@Composable
fun PlayerScreen(onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val rec = Player.current

    // Keep the seek bar moving while the call plays, and slow right down once it is paused.
    LaunchedEffect(Player.playingId) {
        while (Player.playingId != null) {
            Player.refresh()
            delay(if (Player.isPlaying) 200L else 600L)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(
            title = "Now playing",
            subtitle = if (rec == null) null else "Recorded call",
            onBack = onBack
        )

        if (rec == null) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Nothing is playing",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            return@Column
        }

        val outgoing = rec.direction == "outgoing"
        val who = when {
            rec.name.isNotBlank() -> rec.name
            rec.contact.isNotBlank() -> rec.contact
            rec.number.isNotBlank() -> rec.number
            else -> "Unknown caller"
        }
        val initial = who.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
        val total = if (Player.durMs > 0) Player.durMs else rec.durationMs.toInt()

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(28.dp))

            // The person's picture, in the middle of the screen.
            Box(modifier = Modifier.size(196.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(scheme.primary, scheme.primaryContainer)
                            )
                        )
                        .border(2.dp, scheme.primary.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        initial,
                        color = scheme.onPrimary,
                        fontSize = 74.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(48.dp)
                        .background(scheme.surface, CircleShape)
                        .border(2.dp, scheme.outline.copy(alpha = 0.25f), CircleShape),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(
                        if (outgoing) Ico.OUT_ARROW else Ico.IN_ARROW,
                        if (outgoing) Palette.CallOut else Palette.CallIn,
                        22.dp
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            Text(
                who,
                color = scheme.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (rec.number.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    rec.number,
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                Fmt.clock(rec.startedAt) + "  -  " + Fmt.day(rec.startedAt) + "  -  " +
                    (if (outgoing) "Outgoing" else "Incoming") + "  -  " + Fmt.dur(rec.durationMs),
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
            if (rec.quality == "SILENT" || rec.quality == "QUIET") {
                Spacer(Modifier.height(6.dp))
                Text(
                    if (rec.quality == "SILENT") "No sound was captured in this call"
                    else "This call came out very quiet",
                    color = scheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(18.dp))

            // Its own composable: only the bar redraws five times a second, not the artwork above.
            SeekBar(total)

            Spacer(Modifier.height(18.dp))

            // Transport controls: previous call, play/pause, next call.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { Player.prev() },
                    enabled = Player.hasPrev,
                    modifier = Modifier.size(56.dp)
                ) {
                    AppIcon(
                        Ico.PREV,
                        if (Player.hasPrev) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.35f),
                        30.dp
                    )
                }
                Spacer(Modifier.width(22.dp))
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(scheme.primary, scheme.primaryContainer))),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = {
                            if (Player.isPlaying) Player.pause() else Player.resume()
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        AppIcon(
                            if (Player.isPlaying) Ico.PAUSE else Ico.PLAY,
                            Color.White,
                            32.dp
                        )
                    }
                }
                Spacer(Modifier.width(22.dp))
                IconButton(
                    onClick = { Player.next() },
                    enabled = Player.hasNext,
                    modifier = Modifier.size(56.dp)
                ) {
                    AppIcon(
                        Ico.NEXT,
                        if (Player.hasNext) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.35f),
                        30.dp
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                if (Player.queue.isEmpty()) "" else (Player.index + 1).toString() + " of " +
                    Player.queue.size.toString(),
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SeekBar(total: Int) {
    val scheme = MaterialTheme.colorScheme
    val maxMs = if (total > 0) total.toFloat() else 1f
    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = Player.posMs.toFloat().coerceIn(0f, maxMs),
            onValueChange = { Player.seekTo(it.toInt()) },
            valueRange = 0f..maxMs,
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                Fmt.dur(Player.posMs.toLong()),
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Text(
                Fmt.dur(total.toLong()),
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
