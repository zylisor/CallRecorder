package com.sakib.callrecorder

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
    private var logMark = 0L
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        engine = CallRecorderEngine(this)
        Notifs.ensureChannels(this)
        // Connect the shell service early: binding takes a moment, and a call must not wait for it.
        try {
            ShizukuBridge.ensure(this)
            ShizukuBridge.bind(this)
        } catch (e: Exception) {
            AppLog.d(this, "Shizuku not available: " + e.message)
        }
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
                // Incoming call: off-hook means the user just answered, so recording starts at the
                // answer. Outgoing call: Android reports off-hook while it is still dialling and has
                // no public "answered" event, so recording starts now and the ringing is cut off
                // after the call using the talk time from the call log (see PostCall).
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
        if (!engine.isRecording) logMark = CallLogHelper.newestDate(this)
        if (!tryStart()) {
            // The number can arrive a moment late. Check once more.
            handler.postDelayed({
                if (lastState == TelephonyManager.CALL_STATE_OFFHOOK && !engine.isRecording) {
                    tryStart()
                } else if (engine.isRecording) {
                    refreshContact()
                }
            }, 2500)
        } else {
            val num = currentNumber()
            if (num.isEmpty()) {
                handler.postDelayed({ refreshContact() }, 2500)
            }
        }
    }

    private fun currentNumber(): String {
        return when (direction) {
            "incoming" -> CallInfo.incoming
            "outgoing" -> CallInfo.outgoing
            else -> CallInfo.incoming ?: CallInfo.outgoing
        } ?: ""
    }

    private fun tryStart(): Boolean {
        val num = currentNumber()
        val contact = Contacts.nameFor(this, num) ?: ""
        if (!Rules.shouldRecord(this, direction, num, contact)) {
            AppLog.d(this, "Rules say: do not record this call")
            return false
        }
        engine.start(direction, num, contact)
        return engine.isRecording
    }

    private fun refreshContact() {
        if (!engine.isRecording) return
        val num = currentNumber()
        if (num.isNotEmpty()) {
            engine.updateContact(num, Contacts.nameFor(this, num) ?: "")
        }
    }

    private fun stopRec() {
        val rec = engine.stop()
        if (rec != null) PostCall.schedule(applicationContext, rec, logMark)
        val days = Prefs(this).autoDeleteDays
        if (days > 0) {
            RecordingStore(this).purgeOld(days)
            AppState.recordingsTick++
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        unregisterCallState()
        engine.shutdown()
        try { ShizukuBridge.unbind() } catch (e: Exception) { }
        AppState.monitoring = false
        AppState.recording = false
        AppLog.d(this, "Service stopped")
        super.onDestroy()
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
