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
                RadioRow("Record unknown calls", "Only numbers that are not in your contacts (needs Contacts permission)", who == "unknown") {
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
            Text(
                "Note: Android 10 and newer often hide the number of outgoing calls while the call is starting. " +
                    "The app then reads it from the call log after the call. For 'Selected contacts', " +
                    "a call whose number is still unknown is not recorded.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )

            SectionTitle("Recording folder")
            SettingsCard {
                LinkRow("Where recordings are saved", folderName) { pickFolder.launch(null) }
                RowDivider()
                LinkRow("Copy the existing recordings there",
                    "Copies the calls recorded so far into the folder") {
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
            Text(
                "The colour changes the header, buttons, tabs and highlights on every screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp)
            )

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
                                "Icon changed to " + IconSwitch.label(id).lowercase() +
                                    ". If the app closes, open it again.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
                Text(
                    "Same icon, another colour. The launcher can take a few seconds to show it, and " +
                        "some launchers keep the old one until the phone is restarted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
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
                    "Shizuku (both voices) first, then the app's own adb connection (method E), then Accessibility, then the microphone. Root is tried last, only if found.",
                    strategy == Strategy.AUTO) { strategy = Strategy.AUTO; prefs.strategy = Strategy.AUTO }
                RadioRow("D: Shizuku (both voices)",
                    "Records the call's internal audio: your voice and the other person, no loud speaker. " +
                        "Needs Shizuku running (Setup guide step 9). If it is not running, the normal method is used.",
                    strategy == Strategy.SHIZUKU) { strategy = Strategy.SHIZUKU; prefs.strategy = Strategy.SHIZUKU }
                RadioRow("A: Accessibility-assisted",
                    "Needs the Call Recorder accessibility service turned on.",
                    strategy == Strategy.ACCESSIBILITY) { strategy = Strategy.ACCESSIBILITY; prefs.strategy = Strategy.ACCESSIBILITY }
                RadioRow("B: Microphone only",
                    "Best available microphone source. Usually needs speakerphone to hear the other person.",
                    strategy == Strategy.MIC) { strategy = Strategy.MIC; prefs.strategy = Strategy.MIC }
                RadioRow("C: Root",
                    "Only for rooted phones. Experimental and untested.",
                    strategy == Strategy.ROOT) { strategy = Strategy.ROOT; prefs.strategy = Strategy.ROOT }
                RadioRow("E: In-app ADB (both voices, no Shizuku app)",
                    "Same internal call audio as D, but the app starts the recorder itself through its " +
                        "own adb connection. No Shizuku app needed; needs Wireless debugging on " +
                        "(Setup guide step 10). Shizuku is still used first in Auto.",
                    strategy == Strategy.ADB) { strategy = Strategy.ADB; prefs.strategy = Strategy.ADB }
                RowDivider()
                LinkRow("In-app ADB setup",
                    if (AdbHub.isConnected()) "Connected to this phone's adb" else "Pair and connect the app to this phone") {
                    nav(Screen.ADB)
                }
                RowDivider()
                SwitchRow("Speakerphone automatically",
                    "Android does not let this app record the call's internal sound, so the other " +
                        "person is only heard through the loud speaker. Keep this on to record both " +
                        "sides. It also turns the call volume up while recording. On Android 12 and newer the phone app may " +
                        "refuse this; then tap the loud-speaker button on the call screen yourself.", speaker) {
                    speaker = it
                    prefs.speakerAuto = it
                }
                RowDivider()
                SwitchRow("Cut the ringing from outgoing calls",
                    "An outgoing call is recorded from dialling, then the ringing is cut off after the call " +
                        "using the talk time in your call log. Needs the call log permission (Setup step 3).", trim) {
                    trim = it
                    prefs.trimRing = it
                }
                RowDivider()
                SwitchRow("Delete outgoing calls nobody answered",
                    "If the other person never picked up, the recording would only be ringing, so it is removed.", dropUn) {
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
                LinkRow("Setup guide", "Permissions and Xiaomi settings, step by step") { nav(Screen.SETUP) }
                RowDivider()
                LinkRow("Diagnostics", "Which method was used, and whether a recording was silent") { nav(Screen.DIAG) }
                RowDivider()
                LinkRow("How to use", "Set it up once and every call is saved for you") { nav(Screen.HELP) }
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
                Text("This app sends nothing anywhere: no server, no account, no analytics. It asks for " +
                    "the internet permission for two things only: to reach this phone's own adb daemon " +
                    "on 127.0.0.1 for recording method E, and to ask GitHub for the latest version " +
                    "number of the app (an update check; nothing about you is sent). Recordings, names " +
                    "and settings stay on this phone. Contact names are read only to show who you " +
                    "talked to. Nothing is uploaded or shared unless you tap Share yourself.")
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
