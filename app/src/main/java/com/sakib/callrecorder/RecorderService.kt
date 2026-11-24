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
    private var waitingAnswer = false
    private val handler = Handler(Looper.getMainLooper())

    companion object {
        /**
         * While dialling we wait for the call timer before recording. If the dialer never shows it
         * (another dialer app, or accessibility switched off) recording still starts after this,
         * so a call is never lost. Most calls are answered well within it.
         */
        private const val ANSWER_FALLBACK_MS = 12_000L
    }

    private val answerFallback = Runnable {
        if (waitingAnswer) {
            waitingAnswer = false
            CallAnswer.stop()
            AppLog.d(this, "No answer signal from the dialer - recording from here")
            startRec()
        }
    }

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
                // Incoming calls are answered the moment they go off-hook. An outgoing call goes
                // off-hook while it is still dialling and the ring-back tone is playing, so there
                // the recording waits for the in-call timer (see waitForAnswer).
                if (!ringingSeen) {
                    direction = if (first) "unknown" else "outgoing"
                    waitForAnswer()
                } else {
                    startRec()
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                cancelAnswerWait()
                stopRec()
                ringingSeen = false
                direction = "unknown"
                CallInfo.reset()
            }
        }
    }

    /** Waits until the other person picks up, then records. */
    private fun waitForAnswer() {
        if (engine.isRecording || waitingAnswer) return
        if (!Prefs(this).autoRecord) {
            // startRec() logs this and does nothing, exactly as before.
            startRec()
            return
        }
        waitingAnswer = true
        AppLog.d(this, "Dialling - recording starts when the call is answered")
        CallAnswer.waitForAnswer { onAnswered() }
        handler.removeCallbacks(answerFallback)
        handler.postDelayed(answerFallback, ANSWER_FALLBACK_MS)
    }

    private fun onAnswered() {
        if (!waitingAnswer) return
        waitingAnswer = false
        handler.removeCallbacks(answerFallback)
        AppLog.d(this, "Call answered - starting recording")
        startRec()
    }

    private fun cancelAnswerWait() {
        waitingAnswer = false
        handler.removeCallbacks(answerFallback)
        CallAnswer.stop()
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
        if (rec != null) fixFromCallLog(rec)
        val days = Prefs(this).autoDeleteDays
        if (days > 0) {
            RecordingStore(this).purgeOld(days)
            AppState.recordingsTick++
        }
    }

    /** After the call, fills in missing number, name or direction from the phone's call log. */
    private fun fixFromCallLog(rec: Rec) {
        if (!Perm.has(this, Manifest.permission.READ_CALL_LOG)) return
        if (rec.number.isNotEmpty() && rec.contact.isNotEmpty() && rec.direction != "unknown") return
        val appCtx = applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            val row = CallLogHelper.find(appCtx, rec.startedAt)
            if (row != null) {
                val store = RecordingStore(appCtx)
                store.update(rec.id) { old ->
                    val newNumber = if (old.number.isEmpty()) row.number else old.number
                    var newName = old.contact
                    if (newName.isEmpty()) {
                        newName = row.name
                        if (newName.isEmpty()) newName = Contacts.nameFor(appCtx, newNumber) ?: ""
                    }
                    val newDir = if (old.direction == "unknown") row.direction else old.direction
                    old.copy(number = newNumber, contact = newName, direction = newDir)
                }
                AppState.recordingsTick++
            }
        }, 3000)
    }

    override fun onDestroy() {
        cancelAnswerWait()
        handler.removeCallbacksAndMessages(null)
        unregisterCallState()
        engine.shutdown()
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
