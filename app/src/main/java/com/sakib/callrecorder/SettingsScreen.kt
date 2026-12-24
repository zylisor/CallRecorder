package com.sakib.callrecorder

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: (Screen) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var enabled by remember { mutableStateOf(prefs.autoRecord) }
    var incoming by remember { mutableStateOf(prefs.recordIncoming) }
    var outgoing by remember { mutableStateOf(prefs.recordOutgoing) }
    var who by remember { mutableStateOf(prefs.whoMode) }
    var theme by remember { mutableStateOf(prefs.theme) }
    var accent by remember { mutableStateOf(prefs.accent) }
    var icon by remember { mutableStateOf(prefs.iconVariant) }
    var lockOn by remember { mutableStateOf(prefs.lockEnabled) }
    var strategy by remember { mutableStateOf(prefs.strategy) }
    var speaker by remember { mutableStateOf(prefs.speakerAuto) }
    var trim by remember { mutableStateOf(prefs.trimRing) }
    var dropUn by remember { mutableStateOf(prefs.dropUnanswered) }
    var days by remember { mutableIntStateOf(prefs.autoDeleteDays) }
    var showPin by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var folderName by remember { mutableStateOf(StorageFolder.describe(ctx)) }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var updateStatus by remember { mutableStateOf("You have version " + Updates.current(ctx)) }
    var updateFound by remember { mutableStateOf<UpdateInfo?>(null) }
    fun checkForUpdates() {
        if (checking) return
        checking = true
        updateStatus = "Checking GitHub for the latest version..."
        scope.launch {
            try {
                val info = Updates.check(ctx)
                if (info != null) {
                    updateFound = info
                    updateStatus = "Version " + info.version + " is available"
                } else {
                    updateStatus = "You have the latest version (" + Updates.current(ctx) + ")"
                }
            } catch (e: Exception) {
                AppLog.d(ctx, "Update check failed: " + e.message)
                updateStatus = "Could not check. Check the internet and try again."
            } finally {
                checking = false
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            StorageFolder.pick(ctx, uri)
            folderName = StorageFolder.describe(ctx)
            StorageFolder.exportAllInBackground(ctx)
            Toast.makeText(ctx, "Recordings will also be saved in this folder", Toast.LENGTH_LONG).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = "Settings", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScroll("SETTINGS"))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            SectionTitle("Call recording")
            SettingsCard {
                SwitchRow("Call Recorder Enabled", "Automatically record your calls", enabled) {
                    enabled = it
                    prefs.autoRecord = it
                    if (it) Svc.start(ctx)
                }
                RowDivider()
                SwitchRow("Outgoing calls", "Record calls you make", outgoing) {
                    outgoing = it
                    prefs.recordOutgoing = it
                }
                RowDivider()
                SwitchRow("Incoming calls", "Record calls you receive", incoming) {
                    incoming = it
                    prefs.recordIncoming = it
                }
            }

            SectionTitle("Who to record")
            SettingsCard {
                RadioRow("Record all calls", "Record calls from all numbers", who == "all") {
                    who = "all"; prefs.whoMode = "all"
                }
                RowDivider()
                RadioRow("Record unknown calls", "Numbers not in your contacts", who == "unknown") {
                    who = "unknown"; prefs.whoMode = "unknown"
                }
                RowDivider()
                RadioRow("Selected contacts", "Record only the people on your list", who == "selected") {
                    who = "selected"; prefs.whoMode = "selected"
                }
                if (who == "selected") {
                    LinkRow("Manage selected list", prefs.getList("selected").size.toString() + " saved") {
                        nav(Screen.LIST_SELECTED)
                    }
                }
                RowDivider()
                RadioRow("Ignored contacts", "Record everyone except the people on your list", who == "ignored") {
                    who = "ignored"; prefs.whoMode = "ignored"
                }
                if (who == "ignored") {
                    LinkRow("Manage ignored list", prefs.getList("ignored").size.toString() + " saved") {
                        nav(Screen.LIST_IGNORED)
                    }
                }
            }
            SectionTitle("Recording folder")
            SettingsCard {
                LinkRow("Where recordings are saved", folderName) { pickFolder.launch(null) }
                RowDivider()
                LinkRow("Copy the existing recordings there", "Copy older calls into the folder") {
                    if (StorageFolder.isSet(ctx)) {
                        StorageFolder.exportAllInBackground(ctx)
                        Toast.makeText(ctx, "Copying in the background", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, "Choose a folder first", Toast.LENGTH_SHORT).show()
                    }
                }
                if (StorageFolder.isSet(ctx)) {
                    RowDivider()
                    LinkRow("Stop copying to this folder", "Recordings stay in app storage only") {
                        StorageFolder.clear(ctx)
                        folderName = StorageFolder.describe(ctx)
                    }
                }
            }

            SectionTitle("Appearance")
            SettingsCard {
                CardLabel("Dark mode")
                RadioRow("On", "Dark background with light text", theme == "dark") {
                    theme = "dark"; prefs.theme = "dark"; AppState.themeMode = "dark"
                }
                RowDivider()
                RadioRow("Off", "White background with dark text", theme == "light") {
                    theme = "light"; prefs.theme = "light"; AppState.themeMode = "light"
                }
                RowDivider()
                RadioRow("Follow phone", "Use the phone's own dark or light mode", theme == "system") {
                    theme = "system"; prefs.theme = "system"; AppState.themeMode = "system"
                }
                RowDivider()
                CardLabel("Colour")
                ColourSwatches(
                    items = Accents.all.map { it.id to it.headerStart },
                    selectedId = accent,
                    onPick = { id ->
                        accent = id
                        prefs.accent = id
                        AppState.accentMode = id
                    }
                )
            }
            SectionTitle("App icon")
            SettingsCard {
                CardLabel("Icon colour")
                ColourSwatches(
                    items = IconSwitch.variants.map { it.first to IconSwitch.swatch(it.first) },
                    selectedId = icon,
                    onPick = { id ->
                        if (id != icon) {
                            icon = id
                            IconSwitch.apply(ctx, id)
                            Toast.makeText(
                                ctx,
                                "Icon changed. If the app closes, open it again.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
            }

            SectionTitle("App lock")
            SettingsCard {
                SwitchRow("App lock", "Ask for a PIN when the app is opened", lockOn) { on ->
                    if (on) {
                        if (prefs.pinHash.isEmpty()) {
                            showPin = true
                        } else {
                            prefs.lockEnabled = true
                            lockOn = true
                        }
                    } else {
                        prefs.lockEnabled = false
                        lockOn = false
                    }
                }
                if (lockOn) {
                    RowDivider()
                    LinkRow("Change PIN", "Choose a new 4 to 6 digit PIN") { showPin = true }
                }
            }

            SectionTitle("Both voices (internal call audio)")
            BothVoicesCard(onOpenAdb = { nav(Screen.ADB) })

            SectionTitle("Advanced")
            SettingsCard {
                CardLabel("Recording method")
                RadioRow("Auto (recommended)",
                    "Shizuku, then ADB, then Accessibility, then microphone",
                    strategy == Strategy.AUTO) { strategy = Strategy.AUTO; prefs.strategy = Strategy.AUTO }
                RadioRow("D: Shizuku (both voices)",
                    "Internal call audio. Needs Shizuku (Setup step 9)",
                    strategy == Strategy.SHIZUKU) { strategy = Strategy.SHIZUKU; prefs.strategy = Strategy.SHIZUKU }
                RadioRow("A: Accessibility-assisted",
                    "Needs the accessibility service on",
                    strategy == Strategy.ACCESSIBILITY) { strategy = Strategy.ACCESSIBILITY; prefs.strategy = Strategy.ACCESSIBILITY }
                RadioRow("B: Microphone only",
                    "Uses the microphone. Speakerphone helps",
                    strategy == Strategy.MIC) { strategy = Strategy.MIC; prefs.strategy = Strategy.MIC }
                RadioRow("C: Root",
                    "For rooted phones only",
                    strategy == Strategy.ROOT) { strategy = Strategy.ROOT; prefs.strategy = Strategy.ROOT }
                RadioRow("E: In-app ADB (both voices, no Shizuku app)",
                    "Internal call audio without Shizuku (Setup step 10)",
                    strategy == Strategy.ADB) { strategy = Strategy.ADB; prefs.strategy = Strategy.ADB }
                RowDivider()
                LinkRow("In-app ADB setup",
                    if (AdbHub.isConnected()) "Connected" else "Pair and connect") {
                    nav(Screen.ADB)
                }
                RowDivider()
                SwitchRow("Speakerphone automatically",
                    "Turns the loud speaker on during the call", speaker) {
                    speaker = it
                    prefs.speakerAuto = it
                }
                RowDivider()
                SwitchRow("Cut the ringing from outgoing calls",
                    "Removes the ringing after the call", trim) {
                    trim = it
                    prefs.trimRing = it
                }
                RowDivider()
                SwitchRow("Delete outgoing calls nobody answered",
                    "Removes calls nobody picked up", dropUn) {
                    dropUn = it
                    prefs.dropUnanswered = it
                }
                RowDivider()
                CardLabel("Auto-delete recordings")
                RadioRow("Never", "", days == 0) { days = 0; prefs.autoDeleteDays = 0 }
                RadioRow("After 7 days", "", days == 7) { days = 7; prefs.autoDeleteDays = 7 }
                RadioRow("After 30 days", "", days == 30) { days = 30; prefs.autoDeleteDays = 30 }
                RadioRow("After 90 days", "", days == 90) { days = 90; prefs.autoDeleteDays = 90 }
            }

            SectionTitle("Updates")
            SettingsCard {
                LinkRow("Check for updates", updateStatus) { checkForUpdates() }
            }

            SectionTitle("Help and tools")
            SettingsCard {
                LinkRow("Setup guide", "Permissions and Xiaomi settings") { nav(Screen.SETUP) }
                RowDivider()
                LinkRow("Diagnostics", "Method used and sound quality") { nav(Screen.DIAG) }
                RowDivider()
                LinkRow("How to use", "Quick steps") { nav(Screen.HELP) }
                RowDivider()
                LinkRow("Privacy", "Everything stays on this phone") { showPrivacy = true }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showPin) {
        PinSetupDialog(
            onDone = { pin ->
                Pin.set(ctx, pin)
                prefs.lockEnabled = true
                lockOn = true
                showPin = false
                Toast.makeText(ctx, "PIN saved", Toast.LENGTH_SHORT).show()
            },
            onCancel = { showPin = false }
        )
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text("Privacy") },
            text = {
                Text("Nothing leaves this phone. The internet permission is used only for this " +
                    "phone's own adb (127.0.0.1) and the update check on GitHub. Recordings, names " +
                    "and settings stay here.")
            },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("OK") } }
        )
    }

    updateFound?.let { info ->
        UpdateDialog(info = info, current = Updates.current(ctx), onLater = {
            Prefs(ctx).updateSkipped = info.version
            updateFound = null
        })
    }
}
