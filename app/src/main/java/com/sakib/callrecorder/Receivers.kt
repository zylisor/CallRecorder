package com.sakib.callrecorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.telephony.TelephonyManager

/**
 * Reads phone numbers from the phone-state broadcasts (best effort).
 * On Android 11 and below it can also restart the service.
 * On Android 12+ Android blocks starting a microphone service from the background,
 * so it only shows a "tap to open" notification if the service is not running.
 */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == TelephonyManager.ACTION_PHONE_STATE_CHANGED) {
            val st = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
            @Suppress("DEPRECATION")
            val num = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            if (!num.isNullOrBlank()) CallInfo.incoming = num
            if (st == TelephonyManager.EXTRA_STATE_RINGING || st == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                ensureService(context)
            }
        } else if (action == "android.intent.action.NEW_OUTGOING_CALL") {
            val n = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER)
            if (!n.isNullOrBlank()) CallInfo.outgoing = n
            ensureService(context)
        }
    }

    private fun ensureService(ctx: Context) {
        val p = Prefs(ctx)
        if (!p.autoRecord || !p.monitoringWanted || AppState.monitoring) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Svc.start(ctx, true)
        } else {
            AppLog.d(ctx, "Call detected but service is not running (Android 12+ blocks background start)")
            Notifs.postOpenApp(ctx, "Call recorder is not running. Tap to open the app and resume.")
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Only the system's own start-up broadcasts; anything else is ignored.
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") {
            return
        }
        val p = Prefs(context)
        if (!p.monitoringWanted) return
        AppLog.d(context, "Boot completed")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            Svc.start(context, true)
        } else {
            Notifs.postOpenApp(context, "Tap to start call recording after restart.")
        }
        // Bring the ADB connection row back to the notification center after a restart.
        AdbNotif.refresh(context)
    }
}

/** The buttons and text replies of the ADB connection notification. Not exported. */
class AdbActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AdbNotif.ACTION_CONNECT -> AdbNotif.connectFromNotif(context)
            AdbNotif.ACTION_DISCONNECT -> AdbNotif.disconnectFromNotif(context)
            AdbNotif.ACTION_INPUT -> AdbNotif.handleInput(context, intent)
            AdbNotif.ACTION_DISMISS -> AdbNotif.dismissConnected(context)
        }
    }
}
