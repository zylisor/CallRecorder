package com.sakib.callrecorder

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Both voices without the Shizuku app: the app pairs with the phone's own adb daemon and runs the
 * capture helper as uid 2000 itself. Shizuku stays available as the other way in.
 */
@Composable
fun AdbScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var pairPort by remember { mutableStateOf(if (prefs.adbPairPort > 0) prefs.adbPairPort.toString() else "") }
    var code by remember { mutableStateOf("") }
    var connPort by remember { mutableStateOf(if (prefs.adbPort > 0) prefs.adbPort.toString() else "") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    @Suppress("UNUSED_VARIABLE")
    val tick = AppState.adbTick
    @Suppress("UNUSED_VARIABLE")
    val resume = AppState.resumeTick
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && Build.VERSION.SDK_INT >= 33) {
            Intents.open(ctx, Intents.notificationSettings(ctx), false)
        }
        AdbNotif.refresh(ctx.applicationContext)
        AppState.adbTick++
    }

    fun run(block: () -> String) {
        if (busy) return
        busy = true
        message = "Working..."
        Thread {
            val result = try {
                block()
            } catch (t: Throwable) {
                t.javaClass.simpleName + " " + (t.message ?: "")
            }
            Handler(Looper.getMainLooper()).post {
                message = if (result.isEmpty()) "Done." else result
                busy = false
                AppState.adbTick++
            }
        }.also { it.isDaemon = true }.start()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = "Without Shizuku", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScroll("ADB"))
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Text(
                "Android only lets the phone's own adb shell record the internal sound of a call. " +
                    "Shizuku provides that; this screen does the same thing without any other app: " +
                    "the app pairs with the phone's own Wireless debugging, keeps its own adb key and " +
                    "starts the recorder as the adb user. Everything runs on this phone over 127.0.0.1; " +
                    "nothing is sent anywhere. Shizuku keeps working exactly as before, so you can use " +
                    "whichever one is ready.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (prefs.adbEnabled && !Notifs.canPostAdb(ctx)) {
                Spacer(Modifier.height(10.dp))
                SettingsCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Notifications are blocked for this app. Android 13 and newer need " +
                                "your permission before the 'ADB connection' notification (the " +
                                "pairing steps) can show.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = {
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
            }

            SectionTitle("The full guide (read this once)")
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    GuideLine("1", "Developer options",
                        "Settings > About phone > tap 'MIUI version' (or 'Build number') seven times. " +
                            "The phone then says you are a developer. On some phones it is under " +
                            "Settings > About device.")
                    GuideLine("2", "Developer options",
                        "Settings > Additional settings > Developer options. Turn on 'USB debugging'. " +
                            "On Xiaomi also turn on 'USB debugging (Security settings)': without it " +
                            "the phone refuses some adb commands.")
                    GuideLine("3", "Wireless debugging",
                        "On the same page turn on 'Wireless debugging'. Stay on one Wi-Fi network. " +
                            "Android 11 or newer is required for this whole method.")
                    GuideLine("4", "Pair once",
                        "Tap 'Pair device with pairing code'. A small dialog shows a 6 digit code and a " +
                            "pairing port. Type both into step 2 below and tap Pair. The dialog closes " +
                            "by itself after a minute, so keep it open while you type.")
                    GuideLine("5", "Connect",
                        "Go back to the Wireless debugging screen. Next to 'IP address & Port' there is " +
                            "a port (for example 192.168.0.5:37123, the number after the colon). Type only " +
                            "that number into step 3 and tap Connect. The address is always this phone.")
                    GuideLine("6", "Test",
                        "Tap 'Test capture' in step 4. It records two seconds without any phone call and " +
                            "tells you whether the adb shell could capture audio. Silence is normal; an " +
                            "empty file is not.")
                    GuideLine("7", "After a phone restart",
                        "Wireless debugging turns itself off and gets a new port. Turn it on again and " +
                            "repeat step 5 only; the pairing from step 4 is kept. If pairing is also " +
                            "gone (the phone was reset, or you tapped 'Revoke USB debugging " +
                            "authorisations'), do step 4 again as well.")
                    GuideLine("8", "Then what",
                        "Nothing else. In Recording method 'Auto' the app now uses Shizuku first and this " +
                            "connection second, then the microphone. Turn method E off at any time in " +
                            "Settings > Both voices.")
                }
                RowDivider()
                LinkRow("Open About phone", "To turn on Developer options (guide step 1)") {
                    Intents.open(ctx, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS), false)
                }
            }

            SectionTitle("1. Turn Wireless debugging on")
            SettingsCard {
                Text(
                    "Settings > Additional settings > Developer options > Wireless debugging. " +
                        "Turn it on and keep this Wi-Fi network. After a phone restart it must be turned " +
                        "on again, and the pairing is kept only while Wireless debugging stays on.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
                RowDivider()
                LinkRow("Open Developer options", "Wireless debugging is inside") {
                    Intents.open(ctx, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), false)
                }
            }

            SectionTitle("2. Pair (once)")
            SettingsCard {
                Text(
                    "On the Wireless debugging screen tap 'Pair device with pairing code'. A dialog " +
                        "shows a 6 digit code and a port. Type both here and tap Pair.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pairPort,
                        onValueChange = { v -> pairPort = v.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        label = { Text("Pairing port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        label = { Text("Code") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    Button(enabled = !busy, onClick = {
                        val p = pairPort.toIntOrNull() ?: 0
                        prefs.adbPairPort = p
                        run { AdbHub.pair(ctx.applicationContext, p, code) }
                    }) { Text("Pair") }
                }
            }

            SectionTitle("3. Connect")
            SettingsCard {
                Text(
                    "Enter the port shown next to 'IP address & Port'. While method E is on, the " +
                        "notification center also has an 'ADB connection' notification. You can pair " +
                        "and connect right there: it asks for the pairing port, then the 6 digit code, " +
                        "then the connect port.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = connPort,
                        onValueChange = { v -> connPort = v.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        label = { Text("Port", fontSize = 12.sp, maxLines = 1) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(enabled = !busy, onClick = {
                        val p = connPort.toIntOrNull() ?: 0
                        prefs.adbPort = p
                        run { AdbHub.connect(ctx.applicationContext, p) }
                    }) { Text("Connect") }
                    OutlinedButton(enabled = !busy, onClick = {
                        // Off also turns the method off, so the next app start does not reconnect behind
                        // the user's back. Settings > Both voices shows the same switch.
                        prefs.adbEnabled = false
                        AdbHub.disconnect(ctx.applicationContext)
                        AppState.adbTick++
                        message = "Disconnected. Method E is off; turn it back on in Settings > Both voices."
                    }) { Text("Off") }
                }
            }

            SectionTitle("4. Check it works")
            SettingsCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(enabled = !busy, onClick = {
                        run {
                            val r = AdbHub.selfTest(ctx.applicationContext)
                            AppState.adbStatus = r
                            AppState.adbTick++
                            ""
                        }
                    }) { Text("Test capture") }
                    OutlinedButton(enabled = !busy, onClick = {
                        run {
                            val r = AdbHub.connect(ctx.applicationContext, prefs.adbPort)
                            r
                        }
                    }) { Text("Reconnect") }
                }
                if (AppState.adbStatus.isNotEmpty()) {
                    Text(
                        AppState.adbStatus,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    )
                }
            }

            SectionTitle("If something does not work")
            SettingsCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    GuideLine("", "Pairing failed",
                        "The code or port is wrong, or the dialog closed. Open 'Pair device with " +
                            "pairing code' again and type the new numbers.")
                    GuideLine("", "Connect failed",
                        "Wireless debugging is off, or the port changed (it does after a restart or " +
                            "after toggling Wi-Fi). Read the current port and connect again.")
                    GuideLine("", "Connected, but the shell is not the adb user",
                        "The phone let the app in as a different user. Turn on 'USB debugging " +
                            "(Security settings)' on Xiaomi and connect again.")
                    GuideLine("", "The helper did not start in time",
                        "The phone's shell refused to run the recorder. Check that Wireless debugging " +
                            "is still on and the screen is unlocked, then tap Test capture. While it " +
                            "fails the app simply uses the normal microphone methods.")
                    GuideLine("", "The test file is empty",
                        "The adb shell could not open the call audio on this phone. That is a limit of " +
                            "the phone's audio system, not of the app; method D with Shizuku, or the " +
                            "phone's own call recorder, may still work.")
                }
            }

            if (message.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Card2(message)
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "After this works, Setup guide step 10 and Settings > Advanced > Recording method " +
                    "can use it. In method Auto the app uses Shizuku first, then this connection, then " +
                    "the normal microphone methods.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GuideLine(number: String, title: String, text: String) {
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Text(
            (if (number.isEmpty()) "" else number + ". ") + title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Card2(text: String) {
    SettingsCard {
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(16.dp)
        )
    }
}
