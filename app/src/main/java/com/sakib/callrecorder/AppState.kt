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
    var locked by mutableStateOf(false)
    /** True once the PIN was entered in this process, so rotating the screen does not lock again. */
    var unlocked by mutableStateOf(false)
}

/**
 * Set while an outgoing call is still dialling. Android has no public "call answered" event for a
 * normal app, so the accessibility service reports the moment the in-call screen starts its call
 * timer, which is the moment the other person picked up. The recorder waits for that and then
 * starts, so the ring-back tone is not in the file.
 */
object CallAnswer {
    @Volatile var awaiting = false
    @Volatile private var listener: (() -> Unit)? = null

    fun waitForAnswer(l: () -> Unit) {
        listener = l
        awaiting = true
    }

    fun stop() {
        awaiting = false
        listener = null
    }

    fun onTimerSeen() {
        if (!awaiting) return
        val l = listener
        stop()
        l?.invoke()
    }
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
