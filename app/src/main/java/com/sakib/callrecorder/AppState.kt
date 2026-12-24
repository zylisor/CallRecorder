package com.sakib.callrecorder

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Small in-memory state shared between the service and the screens. */
object AppState {
    var monitoring by mutableStateOf(false)
    var recording by mutableStateOf(false)
    var liveWith by mutableStateOf("")
    var accessibilityConnected by mutableStateOf(false)
    var recordingsTick by mutableIntStateOf(0)
    var resumeTick by mutableIntStateOf(0)
    var themeMode by mutableStateOf("dark")
    /** Accent colour id from [Accents], set from the saved setting when the app starts. */
    var accentMode by mutableStateOf("pink")
    var locked by mutableStateOf(false)
    var shizukuTick by mutableIntStateOf(0)
    var shizukuTest by mutableStateOf("")
    var adbTick by mutableIntStateOf(0)
    var adbStatus by mutableStateOf("")
    /** The home screen tab (0 ALL, 1 INCOMING, 2 OUTGOING, 3 FAVOURITE), kept across screens. */
    var homeTab by mutableIntStateOf(0)
    /** Set when the ADB notification is tapped, so the app opens its in-app ADB setup screen. */
    var openAdb by mutableStateOf(false)
    /** Bumped when the profile photo or name changes, so the screens redraw. */
    var profileTick by mutableIntStateOf(0)
    /** True once the PIN was entered in this process, so rotating the screen does not lock again. */
    var unlocked by mutableStateOf(false)
}

/** Phone numbers reported by the phone-state broadcasts (best effort). */
object CallInfo {
    @Volatile var incoming: String? = null
    @Volatile var outgoing: String? = null

    fun reset() {
        incoming = null
        outgoing = null
    }
}
