package com.sakib.callrecorder

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

enum class Screen { HOME, SETUP, SETTINGS, DIAG }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifs.ensureChannels(this)
        autoStartMonitoring()
        RecordingStore(this).purgeOld(Prefs(this).autoDeleteDays)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                        AppRoot()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        autoStartMonitoring()
        AppState.resumeTick++
    }

    override fun onDestroy() {
        Player.release()
        super.onDestroy()
    }

    private fun autoStartMonitoring() {
        val p = Prefs(this)
        if (p.setupDone && p.monitoringWanted && !AppState.monitoring &&
            Perm.has(this, Manifest.permission.RECORD_AUDIO)
        ) {
            Svc.start(this)
        }
    }
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    var screen by remember {
        mutableStateOf(if (Prefs(ctx).setupDone) Screen.HOME else Screen.SETUP)
    }
    BackHandler(enabled = screen != Screen.HOME) { screen = Screen.HOME }
    when (screen) {
        Screen.HOME -> HomeScreen(onNav = { screen = it })
        Screen.SETUP -> SetupScreen(onBack = { screen = Screen.HOME })
        Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.HOME })
        Screen.DIAG -> DiagScreen(onBack = { screen = Screen.HOME })
    }
}
