package com.sakib.callrecorder

import android.Manifest
import android.os.Build
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import android.os.Looper
import android.os.Handler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun SetupScreen(onBack: () -> Unit, onOpenAdb: () -> Unit = {}) {
    val ctx = LocalContext.current
    // Reading this state makes every card re-check its permission when the app comes back.
    @Suppress("UNUSED_VARIABLE")
    val tick = AppState.resumeTick
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        AppState.resumeTick++
    }

    val coreOk = Perm.has(ctx, Manifest.permission.RECORD_AUDIO) &&
        Perm.has(ctx, Manifest.permission.READ_PHONE_STATE)
    val notifNeeded = Build.VERSION.SDK_INT >= 33
    val notifOk = !notifNeeded || Perm.has(ctx, Manifest.permission.POST_NOTIFICATIONS)
    val namesOk = Perm.has(ctx, Manifest.permission.READ_CALL_LOG) &&
        Perm.has(ctx, Manifest.permission.READ_CONTACTS)
    val accOk = AppState.accessibilityConnected || Perm.isAccessibilityEnabled(ctx)
    val batteryOk = Perm.ignoresBattery(ctx)

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = "Setup guide", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScroll("SETUP"))
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Text(
                "Go through the steps from top to bottom. You can come back to this screen at any time.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            Step("1. Microphone and phone permission", if (coreOk) "Done" else "Not done", coreOk,
                "Needed to record and to see when a call starts and ends.") {
                if (coreOk) GrantedLabel() else Button(onClick = {
                    launcher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE))
                }) { Text("Allow") }
            }

            Step("2. Notifications", if (notifOk) "Done" else "Not done", notifOk,
                if (notifNeeded) "Android needs this to show the 'recording' notification."
                else "Not needed on this Android version.") {
                if (notifNeeded) {
                    if (notifOk) GrantedLabel()
                    else Button(onClick = { launcher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }) { Text("Allow") }
                }
            }

            Step("3. Names and call log (needed to cut the ringing)", if (namesOk) "Done" else "Not done", namesOk,
                "Outgoing calls are recorded from dialling. After the call the app reads the call log to find out " +
                    "when the other person answered and cuts the ringing off. It also shows the name of the person " +
                    "you talked to and fills in their number. Also needed for 'Who to record' lists.") {
                if (namesOk) GrantedLabel() else OutlinedButton(onClick = {
                    launcher.launch(
                        arrayOf(
                            Manifest.permission.READ_CONTACTS,
                            Manifest.permission.READ_CALL_LOG
                        )
                    )
                }) { Text("Allow") }
            }

            Step("4. Allow restricted settings (Android 13 and newer)", "", null,
                "Apps installed from a file are blocked from turning on Accessibility until you allow it.\n" +
                    "Tap the button. On the App info page tap the three dots at the top right, then tap " +
                    "'Allow restricted settings'. If you do not see the three dots, try step 5 first: " +
                    "tap the service, read the message, press OK, then come back here.") {
                Button(onClick = { Intents.open(ctx, Intents.appInfo(ctx), false) }) { Text("Open App info") }
            }

            Step("5. Turn on the accessibility service (needed for sound)", if (accOk) "Done" else "Not done", accOk,
                "While a call is running Android mutes the microphone for normal apps, so without this " +
                    "step a call is saved but contains no sound. Tap the button, find 'Call Recorder' " +
                    "(it may be under 'Downloaded apps' or 'Installed services'), switch it ON and confirm. " +
                    "It does not read your screen.") {
                Button(onClick = { Intents.open(ctx, Intents.accessibilitySettings(), false) }) {
                    Text(if (accOk) "Accessibility settings" else "Open Accessibility")
                }
            }

            Step("6. Battery: No restrictions", if (batteryOk) "Done" else "Not done", batteryOk,
                "Stops Android from killing the recorder. On Xiaomi also set 'No restrictions' on the Xiaomi page.") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (batteryOk) GrantedLabel()
                    else Button(onClick = { Intents.open(ctx, Intents.ignoreBattery(ctx)) }) { Text("Allow") }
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

            @Suppress("UNUSED_VARIABLE") val shTick = AppState.shizukuTick
            val shInstalled = ShizukuHub.isInstalled(ctx)
            val shRunning = ShizukuHub.isRunning()
            val shPermission = ShizukuHub.hasPermission()
            val shReady = ShizukuHub.isReady()
            Step("9. Both voices with Shizuku (optional, advanced)",
                if (shReady) "Ready"
                else if (shPermission) "Connecting..."
                else if (shRunning) "Shizuku is running, this app needs permission"
                else if (shInstalled) "Shizuku is installed but not running"
                else "Shizuku is not installed",
                shReady,
                "Android blocks normal apps from recording the internal sound of a call. Shizuku is a free app that " +
                    "gives this app the same right as the 'adb shell', which is allowed to. Then the recording has your " +
                    "voice AND the other person, and the loud speaker is not needed.\n\n" +
                    "1) Install Shizuku (Google Play, or github.com/RikkaApps/Shizuku).\n" +
                    "2) Settings > Additional settings > Developer options: turn on 'USB debugging' and, on Xiaomi, " +
                    "'USB debugging (Security settings)'. Connect to Wi-Fi and turn on 'Wireless debugging'. " +
                    "(Needs Android 11 or newer.)\n" +
                    "3) Open Shizuku and tap 'Start via Wireless debugging'. Follow its pairing steps.\n" +
                    "4) Come back here: tap 'Allow Shizuku access', then 'Test capture'.\n\n" +
                    "After every phone restart Shizuku must be started again (it needs Wi-Fi). While it is not running, " +
                    "the app simply keeps using the normal methods.") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (shInstalled) {
                        OutlinedButton(onClick = { ShizukuHub.openShizukuApp(ctx) }) { Text("Open Shizuku") }
                    }
                    if (shRunning && !shPermission) {
                        Button(onClick = { ShizukuHub.requestPermission() }) { Text("Allow Shizuku access") }
                    }
                }
                if (shRunning && shPermission) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        AppState.shizukuTest = "Testing... (about 5 seconds)"
                        Thread {
                            val result = ShizukuHub.selfTest(ctx.applicationContext)
                            Handler(Looper.getMainLooper()).post { AppState.shizukuTest = result }
                        }.start()
                    }) { Text("Test capture") }
                }
                if (AppState.shizukuTest.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        AppState.shizukuTest,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            val adbReady = AdbHub.isConnected()
            Step("10. Both voices without the Shizuku app (alternative to step 9)",
                if (adbReady) "Connected" else "Not set up",
                adbReady,
                "Step 9 uses the Shizuku app. This step does the same thing without it: the app pairs " +
                    "with the phone's own adb daemon through Wireless debugging, keeps its own adb key, " +
                    "and starts the recorder as the adb user itself. Nothing leaves the phone.\n\n" +
                    "1) Settings > Additional settings > Developer options: turn on 'USB debugging' and, " +
                    "on Xiaomi, 'USB debugging (Security settings)'.\n" +
                    "2) Turn on 'Wireless debugging' and stay on this Wi-Fi.\n" +
                    "3) On that same screen tap 'Pair device with pairing code', copy the code and port, " +
                    "and enter them on the next screen.\n" +
                    "4) Tap 'Connect' with the port shown next to 'IP address & Port', then 'Test capture'.\n\n" +
                    "Wireless debugging has to be turned on again after every phone restart (the port " +
                    "changes too). While it is off the app simply uses the normal methods, and Shizuku " +
                    "still works exactly as before.") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenAdb) {
                        Text(if (adbReady) "In-app ADB (connected)" else "Open in-app ADB setup")
                    }
                }
            }

            Step("11. Finish", "", null,
                "Starts the recorder. Android also starts a small hidden status entry for it, which you " +
                    "will not see. After a phone restart, open this app once so Android allows the " +
                    "microphone service to start. Recordings only have sound when step 5 is done, and " +
                    "turn on Settings > Speakerphone auto-on so the other side is heard too.") {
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
}

/** Shown in place of the Allow button once the step is done. */
@Composable
private fun GrantedLabel() {
    Text(
        "\u2713 Granted",
        color = MaterialTheme.colorScheme.tertiary,
        style = MaterialTheme.typography.titleSmall
    )
}

@Composable
private fun Step(
    title: String,
    state: String,
    ok: Boolean?,
    text: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            if (state.isNotEmpty()) {
                val color = when (ok) {
                    true -> scheme.tertiary
                    false -> scheme.error
                    null -> scheme.onSurfaceVariant
                }
                Text(state, color = color)
            }
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}
