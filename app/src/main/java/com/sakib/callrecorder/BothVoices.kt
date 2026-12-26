package com.sakib.callrecorder

import android.Manifest
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/**
 * The two ways this app can record the call's internal audio (both voices, no loud speaker):
 * D through the Shizuku app and E through the app's own adb connection.
 *
 * Each one has its own switch, so either can be turned on or off without touching the other, and a
 * call is never lost while both are off because the normal microphone methods stay in use.
 */
@Composable
fun BothVoicesCard(onOpenAdb: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    // Reading these ticks makes the card re-check the status when either side changes.
    @Suppress("UNUSED_VARIABLE") val shTick = AppState.shizukuTick
    @Suppress("UNUSED_VARIABLE") val adbTick = AppState.adbTick
    @Suppress("UNUSED_VARIABLE") val resume = AppState.resumeTick
    var shizukuOn by remember { mutableStateOf(prefs.shizukuEnabled) }
    var adbOn by remember { mutableStateOf(prefs.adbEnabled) }
    // If the user says no to the permission dialog, send them to the app's notification settings.
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && Build.VERSION.SDK_INT >= 33) {
            Intents.open(ctx, Intents.notificationSettings(ctx), false)
        }
        AdbNotif.refresh(ctx.applicationContext)
        AppState.adbTick++
    }
    val notifsOk = Notifs.canPostAdb(ctx)

    val shizukuStatus = when {
        !shizukuOn -> "Off - method D is not used"
        ShizukuHub.isReady() -> "On - Shizuku is ready (method D)"
        !ShizukuHub.isInstalled(ctx) -> "Shizuku app is not installed"
        !ShizukuHub.isRunning() -> "Shizuku is installed but not started"
        !ShizukuHub.hasPermission() -> "Tap here to allow this app in Shizuku"
        else -> "Connecting to Shizuku..."
    }
    val adbStatus = when {
        !adbOn -> "Off - method E is not used"
        !notifsOk -> "Notifications are blocked - allow them to see the pairing steps"
        AdbHub.isConnected() -> "On - connected to this phone's adb (method E)"
        prefs.adbPort > 0 -> "Not connected - tap Connect or open setup"
        else -> "Not set up yet - open the setup"
    }

    Column(modifier = Modifier.padding(horizontal = 4.dp)) {
        SettingsCard {
            SwitchRow("Shizuku (method D)", shizukuStatus, shizukuOn) { on ->
                shizukuOn = on
                prefs.shizukuEnabled = on
                if (on) {
                    ShizukuHub.ensureBound()
                    if (ShizukuHub.isRunning() && !ShizukuHub.hasPermission()) {
                        ShizukuHub.requestPermission()
                    }
                }
                AppState.shizukuTick++
            }
            RowDivider()
            SwitchRow("In-app ADB (method E)", adbStatus, adbOn) { on ->
                adbOn = on
                prefs.adbEnabled = on
                if (on) {
                    // Android 13 and newer drop notifications until the user allows them. Ask now,
                    // because the pairing steps are shown in the "ADB connection" notification.
                    if (Build.VERSION.SDK_INT >= 33 &&
                        !Perm.has(ctx, Manifest.permission.POST_NOTIFICATIONS)
                    ) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    // Start the notification flow from its first step (pairing port).
                    AdbNotif.resetFlow()
                    val port = prefs.adbPort
                    if (port > 0) {
                        Thread {
                            val e = AdbHub.connect(ctx.applicationContext, port)
                            if (e.isNotEmpty()) AppLog.d(ctx, "ADB: switch connect: " + e)
                            AppState.adbTick++
                        }.also { it.isDaemon = true }.start()
                    } else {
                        onOpenAdb()
                    }
                } else {
                    // Closing the socket can block for a moment, so it stays off the main thread.
                    val app = ctx.applicationContext
                    Thread {
                        AdbHub.disconnect(app)
                        Handler(Looper.getMainLooper()).post { AppState.adbTick++ }
                    }.also { it.isDaemon = true }.start()
                }
                AdbNotif.refresh(ctx.applicationContext)
                AppState.adbTick++
            }
            if (adbOn && !notifsOk) {
                RowDivider()
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp)) {
                    Text(
                        "Android blocks this app's notifications, so the 'ADB connection' " +
                            "notification (the pairing steps) cannot show. Allow notifications " +
                            "to get them in the notification center.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            !Perm.has(ctx, Manifest.permission.POST_NOTIFICATIONS)
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            Intents.open(ctx, Intents.notificationSettings(ctx), false)
                        }
                    }) { Text("Allow notifications") }
                }
            }
            RowDivider()
            TextButton(onClick = onOpenAdb) { Text("In-app ADB setup and test") }
        }
    }
}
