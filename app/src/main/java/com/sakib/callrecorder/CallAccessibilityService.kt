package com.sakib.callrecorder

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Does not read the screen. Its only job is to exist and be enabled:
 * Android lets apps with an enabled accessibility service keep microphone
 * capture running during a phone call on many phones.
 */
class CallAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        AppState.accessibilityConnected = true
        AppLog.d(this, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // intentionally empty
    }

    override fun onInterrupt() {
        // intentionally empty
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AppState.accessibilityConnected = false
        AppLog.d(this, "Accessibility service disconnected")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AppState.accessibilityConnected = false
        super.onDestroy()
    }
}
