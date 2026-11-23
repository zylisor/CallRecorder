package com.sakib.callrecorder

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun SetupScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = AppState.resumeTick   // re-check statuses whenever the app comes back to the screen
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        AppState.resumeTick++
    }

    val coreOk = Perm.has(ctx, Manifest.permission.RECORD_AUDIO) &&
        Perm.has(ctx, Manifest.permission.READ_PHONE_STATE)
    val notifNeeded = Build.VERSION.SDK_INT >= 33
    val notifOk = !notifNeeded || Perm.has(ctx, Manifest.permission.POST_NOTIFICATIONS)
    val numbersOk = Perm.has(ctx, Manifest.permission.READ_CALL_LOG) &&
        Perm.has(ctx, Manifest.permission.PROCESS_OUTGOING_CALLS)
    val accOk = AppState.accessibilityConnected || Perm.isAccessibilityEnabled(ctx)
    val batteryOk = Perm.ignoresBattery(ctx)

    Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Setup", style = MaterialTheme.typography.headlineSmall)
        Text("Go through the steps from top to bottom. Come back to this screen any time.\n(refresh " + tick + ")",
            style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))

        Step("1. Microphone and phone permission", if (coreOk) "Done" else "Not done", coreOk,
            "Needed to record and to see when a call starts and ends.") {
            Button(onClick = {
                launcher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE))
            }) { Text("Allow") }
        }

        Step("2. Notifications", if (notifOk) "Done" else "Not done", notifOk,
            if (notifNeeded) "Android needs this to show the 'recording' notification."
            else "Not needed on this Android version.") {
            if (notifNeeded) {
                Button(onClick = { launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }) { Text("Allow") }
            }
        }

        Step("3. Phone numbers (optional)", if (numbersOk) "Done" else "Not done (optional)", numbersOk,
            "Lets the app put the caller's number in the file name. Without it, the name says 'unknown'.") {
            OutlinedButton(onClick = {
                launcher.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.PROCESS_OUTGOING_CALLS))
            }) { Text("Allow") }
        }

        Step("4. Allow restricted settings (Android 13 and newer)", "", null,
            "Apps installed from a file are blocked from turning on Accessibility until you allow it.\n" +
                "Tap the button. On the App info page tap the three dots at the top right, then tap " +
                "'Allow restricted settings'. If you do not see the three dots, try step 5 first: " +
                "tap the service, read the message, press OK, then come back here.") {
            Button(onClick = { Intents.open(ctx, Intents.appInfo(ctx), false) }) { Text("Open App info") }
        }

        Step("5. Turn on the accessibility service (strategy A)", if (accOk) "Done" else "Not done", accOk,
            "Tap the button, find 'Call Recorder' (it may be under 'Downloaded apps' or 'Installed services'), " +
                "switch it ON and confirm. It does not read your screen. You can skip this, " +
                "but then only microphone recording (strategy B) is used.") {
            Button(onClick = { Intents.open(ctx, Intents.accessibilitySettings(), false) }) { Text("Open Accessibility") }
        }

        Step("6. Battery: No restrictions", if (batteryOk) "Done" else "Not done", batteryOk,
            "Stops Android from killing the recorder. On Xiaomi also set 'No restrictions' on the next button.") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { Intents.open(ctx, Intents.ignoreBattery(ctx)) }) { Text("Allow") }
                OutlinedButton(onClick = { Intents.open(ctx, Intents.xiaomiBattery(ctx)) }) { Text("Xiaomi page") }
            }
        }

        Step("7. Xiaomi: Autostart ON", "", null,
            "Tap the button, find 'Call Recorder' and switch Autostart ON. " +
                "If the page does not open, go to Settings > Apps > Manage apps > Call Recorder > Autostart.") {
            Button(onClick = { Intents.open(ctx, Intents.xiaomiAutostart()) }) { Text("Open Autostart") }
        }

        Step("8. Xiaomi: lock the app in Recents", "", null,
            "Open the Recents screen, touch and hold the Call Recorder card (or tap the small menu on it) and " +
                "choose the lock icon. This is done by hand. The app cannot do it for you.") {}

        Step("9. Finish", "", null,
            "Starts the 'Ready - waiting for calls' notification. After a phone restart, open this app once " +
                "so Android allows the microphone service to start.") {
            Button(onClick = {
                val p = Prefs(ctx)
                p.setupDone = true
                p.monitoringWanted = true
                if (!Svc.start(ctx)) {
                    Toast.makeText(ctx, "Could not start yet. Finish step 1 first.", Toast.LENGTH_LONG).show()
                }
                onBack()
            }) { Text("Finish and start monitoring") }
        }
    }
}

@Composable
private fun Step(
    title: String,
    state: String,
    ok: Boolean?,
    text: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (state.isNotEmpty()) {
                val color = when (ok) {
                    true -> Color(0xFF2E7D32)
                    false -> MaterialTheme.colorScheme.error
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(state, color = color)
            }
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}
