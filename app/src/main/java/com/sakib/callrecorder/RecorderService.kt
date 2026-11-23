package com.sakib.callrecorder

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Long-running foreground service (type: microphone).
 * It watches the call state and records through CallRecorderEngine.
 */
class RecorderService : Service() {
    private lateinit var tm: TelephonyManager
    private lateinit var engine: CallRecorderEngine
    private var callback: Any? = null
    private var lastState = TelephonyManager.CALL_STATE_IDLE
    private var gotFirst = false
    private var ringingSeen = false
    private var direction = "unknown"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        engine = CallRecorderEngine(this)
        Notifs.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this,
                Notifs.ID_STATUS,
                Notifs.status(this, "Ready - waiting for calls"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } catch (e: Exception) {
            AppLog.d(this, "startForeground failed: " + e.javaClass.simpleName + " " + e.message)
            Prefs(this).lastError = "startForeground failed: " + e.message
            AppState.monitoring = false
            stopSelf()
            return START_NOT_STICKY
        }
        AppState.monitoring = true
        AppLog.d(this, "Service running")
        registerCallState()
        return START_STICKY
    }

    private fun registerCallState() {
        if (callback != null) return
        if (!Perm.has(this, Manifest.permission.READ_PHONE_STATE)) {
            AppLog.d(this, "READ_PHONE_STATE missing: cannot watch calls")
            Prefs(this).lastError = "Phone permission missing"
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registerModern()
            } else {
                registerLegacy()
            }
            AppLog.d(this, "Call-state listener registered")
        } catch (e: Exception) {
            AppLog.d(this, "Could not register call listener: " + e.message)
            Prefs(this).lastError = "Call listener failed: " + e.message
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerModern() {
        val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                handleState(state)
            }
        }
        tm.registerTelephonyCallback(ContextCompat.getMainExecutor(this), cb)
        callback = cb
    }

    @Suppress("DEPRECATION")
    private fun registerLegacy() {
        val l = object : PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                handleState(state)
            }
        }
        tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
        callback = l
    }

    private fun unregisterCallState() {
        val c = callback ?: return
        callback = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                unregisterModern(c)
            } else {
                unregisterLegacy(c)
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun unregisterModern(c: Any) {
        tm.unregisterTelephonyCallback(c as TelephonyCallback)
    }

    @Suppress("DEPRECATION")
    private fun unregisterLegacy(c: Any) {
        tm.listen(c as PhoneStateListener, PhoneStateListener.LISTEN_NONE)
    }

    private fun handleState(state: Int) {
        if (gotFirst && state == lastState) return
        val first = !gotFirst
        gotFirst = true
        lastState = state
        AppLog.d(this, "Call state: " + state)

        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                ringingSeen = true
                direction = "incoming"
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (!ringingSeen) {
                    direction = if (first) "unknown" else "outgoing"
                }
                startRec()
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                stopRec()
                ringingSeen = false
                direction = "unknown"
                CallInfo.reset()
            }
        }
    }

    private fun startRec() {
        val prefs = Prefs(this)
        if (!prefs.autoRecord) {
            AppLog.d(this, "Auto-record is off, not recording")
            return
        }
        if (!Perm.has(this, Manifest.permission.RECORD_AUDIO)) {
            AppLog.d(this, "RECORD_AUDIO missing, not recording")
            prefs.lastError = "Microphone permission missing"
            return
        }
        val num = when (direction) {
            "incoming" -> CallInfo.incoming
            "outgoing" -> CallInfo.outgoing
            else -> CallInfo.incoming ?: CallInfo.outgoing
        } ?: ""
        engine.start(direction, num)
    }

    private fun stopRec() {
        engine.stop()
        Prefs(this).purgeIfNeeded(this)
    }

    override fun onDestroy() {
        unregisterCallState()
        engine.shutdown()
        AppState.monitoring = false
        AppState.recording = false
        AppLog.d(this, "Service stopped")
        super.onDestroy()
    }

    private fun Prefs.purgeIfNeeded(ctx: Context) {
        val days = autoDeleteDays
        if (days > 0) {
            RecordingStore(ctx).purgeOld(days)
            AppState.recordingsTick++
        }
    }
}

/** Helpers for starting and stopping the service safely. */
object Svc {
    fun start(ctx: Context, fromBackground: Boolean = false): Boolean {
        val prefs = Prefs(ctx)
        if (!Perm.has(ctx, Manifest.permission.RECORD_AUDIO)) {
            prefs.lastError = "Cannot start: microphone permission missing"
            return false
        }
        return try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, RecorderService::class.java))
            true
        } catch (e: Exception) {
            AppLog.d(ctx, "Service start refused: " + e.javaClass.simpleName + " " + e.message)
            prefs.lastError = "Service start refused: " + e.message
            if (fromBackground) {
                Notifs.postOpenApp(ctx, "Call recording is not running. Tap to open the app.")
            }
            false
        }
    }

    fun stop(ctx: Context) {
        Prefs(ctx).monitoringWanted = false
        ctx.stopService(Intent(ctx, RecorderService::class.java))
        AppState.monitoring = false
    }
}
