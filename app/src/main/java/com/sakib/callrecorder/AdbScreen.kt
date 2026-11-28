package com.sakib.callrecorder

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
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
                .verticalScroll(rememberScrollState())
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
                    "The Wireless debugging screen shows 'IP address & Port' at the top. Only the " +
                        "PORT is needed here; the address is always this phone (127.0.0.1). Type the " +
                        "port and tap Connect. The port changes when Wireless debugging is restarted.",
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
                        label = { Text("Connect port") },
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
