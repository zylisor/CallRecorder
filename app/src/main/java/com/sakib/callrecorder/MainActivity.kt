package com.sakib.callrecorder

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Screen { HOME, PROFILE, SETTINGS, SETUP, DIAG, HELP, LIST_SELECTED, LIST_IGNORED, ADB }

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_ADB = "open_adb"
    }

    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeAdbExtra(intent)
        Notifs.ensureChannels(this)
        val prefs = Prefs(this)
        AppState.themeMode = prefs.theme
        AppState.accentMode = prefs.accent
        // An installed update resets the launcher aliases to the manifest default, so put the
        // icon colour the user picked back.
        if (prefs.iconVariant != "pink" && !IconSwitch.isEnabled(this, prefs.iconVariant)) {
            IconSwitch.apply(this, prefs.iconVariant)
        }
        // Only lock on a fresh start, not when the screen is recreated (for example on rotation).
        AppState.locked = prefs.lockEnabled && prefs.pinHash.isNotEmpty() && !AppState.unlocked
        autoStartMonitoring()
        // Deleting old recordings reads the index and removes files, so it runs off the main thread.
        val autoDays = prefs.autoDeleteDays
        if (autoDays > 0) {
            val app = applicationContext
            Thread {
                try { RecordingStore(app).purgeOld(autoDays) } catch (t: Throwable) {
                    AppLog.d(app, "Auto-delete failed: " + t.javaClass.simpleName + " " + t.message)
                }
            }.also { it.isDaemon = true }.start()
        }
        setContent {
            AppTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                        if (AppState.locked) LockScreen() else AppRoot()
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        val prefs = Prefs(this)
        if (stoppedAt > 0L && prefs.lockEnabled && prefs.pinHash.isNotEmpty() &&
            SystemClock.elapsedRealtime() - stoppedAt > 30_000L
        ) {
            AppState.locked = true
            AppState.unlocked = false
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeAdbExtra(intent)
    }

    /** True when the ADB notification opened the app: go straight to the ADB setup screen. */
    private fun consumeAdbExtra(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADB, false) == true) {
            AppState.openAdb = true
            intent.removeExtra(EXTRA_OPEN_ADB)
        }
    }

    override fun onResume() {
        super.onResume()
        autoStartMonitoring()
        ShizukuHub.ensureBound()
        AdbHub.connectIfConfigured(this)
        AdbNotif.refresh(this)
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
    val stack = remember {
        val s = mutableStateListOf(Screen.HOME)
        if (!Prefs(ctx).setupDone) s.add(Screen.SETUP)
        s
    }
    val current = stack[stack.lastIndex]
    val push: (Screen) -> Unit = { stack.add(it) }
    val pop: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    BackHandler(enabled = stack.size > 1) { pop() }

    // The ADB notification opened the app: show the in-app ADB setup screen once.
    val openAdb = AppState.openAdb
    LaunchedEffect(openAdb) {
        if (openAdb) {
            AppState.openAdb = false
            if (stack.last() != Screen.ADB) stack.add(Screen.ADB)
        }
    }

    // Once per app start, ask GitHub whether a newer release is out. A failure is quiet: the
    // Settings row can be used to check by hand.
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        if (!Prefs(ctx).setupDone) return@LaunchedEffect
        val info = try {
            withContext(Dispatchers.IO) { Updates.check(ctx) }
        } catch (e: Exception) {
            AppLog.d(ctx, "Update check failed: " + e.message)
            null
        }
        if (info != null && Prefs(ctx).updateSkipped != info.version) update = info
    }

    when (current) {
        Screen.HOME -> HomeScreen(nav = push)
        Screen.PROFILE -> ProfileScreen(nav = push, onBack = pop)
        Screen.SETTINGS -> SettingsScreen(nav = push, onBack = pop)
        Screen.SETUP -> SetupScreen(onBack = pop, onOpenAdb = { push(Screen.ADB) })
        Screen.DIAG -> DiagScreen(onBack = pop)
        Screen.HELP -> HelpScreen(onBack = pop)
        Screen.LIST_SELECTED -> ContactListScreen(kind = "selected", onBack = pop)
        Screen.LIST_IGNORED -> ContactListScreen(kind = "ignored", onBack = pop)
        Screen.ADB -> AdbScreen(onBack = pop)
    }

    update?.let { info ->
        UpdateDialog(info = info, current = Updates.current(ctx), onLater = {
            Prefs(ctx).updateSkipped = info.version
            update = null
        })
    }
}
