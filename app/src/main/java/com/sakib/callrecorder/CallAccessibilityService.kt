package com.sakib.callrecorder

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Two jobs:
 * 1. Exist and be enabled - Android lets apps with an enabled accessibility service keep
 *    microphone capture running during a phone call on many phones.
 * 2. While an outgoing call is dialling, notice the call timer on the in-call screen. The timer
 *    only runs once the other person has picked up, which is the signal used to start recording.
 */
class CallAccessibilityService : AccessibilityService() {

    private val timerText = Regex("^(?:\\d{1,2}:)?\\d{1,2}:\\d{2}$")

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppState.accessibilityConnected = true
        AppLog.d(this, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !CallAnswer.awaiting) return
        if (looksLikeCallTimer(event)) {
            AppLog.d(this, "Call timer seen - the call was answered")
            CallAnswer.onTimerSeen()
        }
    }

    private fun looksLikeCallTimer(event: AccessibilityEvent): Boolean {
        val texts = ArrayList<CharSequence>()
        event.text?.let { texts.addAll(it) }
        event.contentDescription?.let { texts.add(it) }
        for (t in texts) {
            if (t != null && timerText.matches(t.toString().trim())) return true
        }
        return false
    }

    override fun onInterrupt() {
        // intentionally empty
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AppState.accessibilityConnected = false
        CallAnswer.stop()
        AppLog.d(this, "Accessibility service disconnected")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AppState.accessibilityConnected = false
        super.onDestroy()
    }
}
