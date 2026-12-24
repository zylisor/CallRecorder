package com.sakib.callrecorder

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun yn(b: Boolean): String = if (b) "yes" else "no"

fun buildReport(ctx: Context): String {
    val p = Prefs(ctx)
    val sb = StringBuilder()
    sb.append("CALL RECORDER DIAGNOSTIC (v").append(AppInfo.version(ctx)).append(")\n")
    sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
        .append(" | Android ").append(Build.VERSION.RELEASE)
        .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
    sb.append("Build: ").append(Build.DISPLAY).append("\n")
    sb.append("Microphone permission: ").append(yn(Perm.has(ctx, Manifest.permission.RECORD_AUDIO))).append("\n")
    sb.append("Phone state permission: ").append(yn(Perm.has(ctx, Manifest.permission.READ_PHONE_STATE))).append("\n")
    sb.append("Contacts permission: ").append(yn(Perm.has(ctx, Manifest.permission.READ_CONTACTS))).append("\n")
    sb.append("Call log permission: ").append(yn(Perm.has(ctx, Manifest.permission.READ_CALL_LOG))).append("\n")
    if (Build.VERSION.SDK_INT >= 33) {
        sb.append("Notification permission: ").append(yn(Perm.has(ctx, Manifest.permission.POST_NOTIFICATIONS))).append("\n")
    }
    sb.append("Accessibility enabled in settings: ").append(yn(Perm.isAccessibilityEnabled(ctx))).append("\n")
    sb.append("Accessibility service connected: ").append(yn(AppState.accessibilityConnected)).append("\n")
    sb.append("Battery optimisation ignored: ").append(yn(Perm.ignoresBattery(ctx))).append("\n")
    sb.append("Root file found: ").append(yn(RootHelper.isRootPresent())).append("\n")
    sb.append("Recording folder: ").append(StorageFolder.describe(ctx)).append("\n")
    sb.append("Monitoring service running: ").append(yn(AppState.monitoring)).append("\n")
    sb.append(ShizukuHub.statusText(ctx))
    sb.append(AdbHub.statusText(ctx))
    sb.append("Auto-record: ").append(yn(p.autoRecord)).append("\n")
    sb.append("Strategy setting: ").append(p.strategy).append("\n")
    sb.append("Speakerphone auto-on: ").append(yn(p.speakerAuto)).append("\n")
    sb.append("Last error: ").append(if (p.lastError.isEmpty()) "(none)" else p.lastError).append("\n\n")

    sb.append("LAST CALL REPORT\n")
    sb.append(if (p.lastReport.isEmpty()) "(no call recorded yet)\n" else p.lastReport)
    sb.append("\nRECORDINGS (newest 10)\n")
    val recs = RecordingStore(ctx).load().take(10)
    if (recs.isEmpty()) sb.append("(none)\n")
    for (r in recs) {
        sb.append(Fmt.date(r.startedAt)).append(" ").append(r.direction)
            .append(" ").append(Fmt.dur(r.durationMs))
            .append(" | ").append(if (r.contact.isEmpty()) "-" else r.contact)
            .append(" | ").append(r.strategy).append(" / ").append(r.source)
            .append(" | quality=").append(r.quality)
            .append(" peak=").append(r.peak)
            .append(" active=").append(r.activePct).append("%")
            .append(" speaker=").append(yn(r.speaker)).append("\n")
    }
    sb.append("\nLOG (last lines)\n")
    sb.append(AppLog.read(ctx).takeLast(2500))
    return sb.toString()
}

@Composable
fun DiagScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    // The report reads the log file, the call log and the Shizuku binder, so it is built off the
    // main thread; the screen would otherwise freeze for a moment every time it is opened.
    var report by remember { mutableStateOf("Reading the report...") }
    LaunchedEffect(AppState.resumeTick, AppState.recordingsTick) {
        report = withContext(Dispatchers.IO) { buildReport(ctx) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = "Diagnostics", onBack = onBack)
        Column(modifier = Modifier.weight(1f).navigationBarsPadding().padding(16.dp)) {
            Text(
                "Quality SILENT = nothing was captured. QUIET = very low level. " +
                    "OK = sound was captured, but this app cannot tell whether BOTH sides are audible. " +
                    "Always listen to the recording yourself.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("call recorder report", report))
                    Toast.makeText(ctx, "Report copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy report") }
                OutlinedButton(onClick = { Intents.shareFile(ctx, AppLog.file(ctx), "text/plain") }) { Text("Share log") }
                OutlinedButton(onClick = { AppState.resumeTick++ }) { Text("Refresh") }
            }
            Spacer(Modifier.height(8.dp))
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScreenScroll("DIAG"))) {
                Text(
                    report,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}
