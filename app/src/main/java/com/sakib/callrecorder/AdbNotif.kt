package com.sakib.callrecorder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput

/**
 * The "ADB connection" notification for method E (the app's own adb connection, no Shizuku app).
 * While method E is on and the app is not linked, the notification walks the user through the
 * steps right in the notification center: pairing port, then the 6 digit code, then the connect
 * port. When the link is up, the notification says so and can be closed (swiped away) or
 * disconnected with its button.
 */
object AdbNotif {
    const val ID = 3
    const val ACTION_CONNECT = "com.sakib.callrecorder.action.ADB_CONNECT"
    const val ACTION_DISCONNECT = "com.sakib.callrecorder.action.ADB_DISCONNECT"
    const val ACTION_INPUT = "com.sakib.callrecorder.action.ADB_INPUT"
    const val ACTION_DISMISS = "com.sakib.callrecorder.action.ADB_DISMISS"
    const val KEY_INPUT = "adb_text"

    // Steps of the guided flow in the notification center.
    private const val STEP_PAIR_PORT = 0
    private const val STEP_CODE = 1
    private const val STEP_CONNECT_PORT = 2

    @Volatile private var connecting = false
    @Volatile private var pairing = false
    @Volatile private var lastError = ""
    @Volatile private var step = STEP_PAIR_PORT
    @Volatile private var pairPort = 0
    /** True when the user closed the "connected" notification. Cleared on the next change. */
    @Volatile private var dismissed = false

    private fun actionIntent(ctx: Context, action: String, code: Int): PendingIntent {
        val i = Intent(ctx, AdbActionReceiver::class.java)
        i.action = action
        return PendingIntent.getBroadcast(
            ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** An inline text reply action: the user types the number right in the notification. */
    private fun inputAction(ctx: Context, label: String, hint: String, code: Int): NotificationCompat.Action {
        val i = Intent(ctx, AdbActionReceiver::class.java)
        i.action = ACTION_INPUT
        // The system fills the typed text into this intent, so it must be mutable.
        val pi = PendingIntent.getBroadcast(
            ctx, code, i, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val input = RemoteInput.Builder(KEY_INPUT).setLabel(hint).build()
        return NotificationCompat.Action.Builder(0, label, pi).addRemoteInput(input).build()
    }

    /** Tapping the notification body opens the in-app ADB setup screen. */
    private fun openAdbIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        i.putExtra(MainActivity.EXTRA_OPEN_ADB, true)
        return PendingIntent.getActivity(
            ctx, 2, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** Starts the guided flow from the first step (pairing port). Called when method E is turned on. */
    fun resetFlow() {
        step = STEP_PAIR_PORT
        pairPort = 0
        pairing = false
        connecting = false
        lastError = ""
        dismissed = false
    }

    /** The user closed the "connected" notification: keep it closed while connected. */
    fun dismissConnected(ctx: Context) {
        dismissed = true
        val nm = ctx.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try { nm.cancel(ID) } catch (t: Throwable) { }
    }

    /**
     * Posts or updates the notification to match the current state. When method E is off the
     * notification is removed. Safe to call from any screen: it uses the cheap in-memory state
     * and never touches the socket.
     */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        Notifs.ensureChannels(app)
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = Prefs(app)
        if (!prefs.adbEnabled) {
            resetFlow()
            try { nm.cancel(ID) } catch (t: Throwable) { }
            return
        }
        // Android 13 and newer drop the notification without the permission. The screens show a
        // warning and an Allow button, so here it is enough to record why nothing is visible.
        if (!Notifs.canPostAdb(app)) {
            AppLog.d(app, "ADB notification is blocked: notifications are not allowed for this app")
            return
        }
        val b = NotificationCompat.Builder(app, Notifs.CH_ADB)
            .setSmallIcon(R.drawable.ic_notification)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAdbIntent(app))

        val connected = AdbHub.isConnected() && !connecting
        if (connected) {
            if (dismissed) {
                try { nm.cancel(ID) } catch (t: Throwable) { }
                return
            }
            val text = "Connected successfully (port " + AdbHub.connectedPort() +
                "). You can close this notification."
            b.setContentTitle("ADB connected")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setOngoing(false)
                .setAutoCancel(true)
                .setDeleteIntent(actionIntent(app, ACTION_DISMISS, 13))
                .addAction(0, "Disconnect", actionIntent(app, ACTION_DISCONNECT, 12))
            post(app, nm, b)
            return
        }

        // Not connected: the notification stays until the link is up.
        b.setOngoing(true)
        b.setContentTitle("ADB connection")
        val savedPort = prefs.adbPort
        val errorPrefix = if (lastError.isEmpty()) {
            ""
        } else {
            "Not connected. " + lastError.lines().first().take(90) + ". "
        }
        val text: String
        when {
            connecting -> text = "Connecting to the phone's adb (port " + prefs.adbPort + ")..."
            pairing -> text = "Pairing with the phone's adb (port " + pairPort + ")..."
            step == STEP_CODE -> {
                text = errorPrefix + "Pairing port " + pairPort +
                    " saved. Enter the 6 digit code shown in 'Pair device with pairing code'."
                b.addAction(inputAction(app, "Code", "6 digit pairing code", 21))
            }
            step == STEP_CONNECT_PORT -> {
                text = errorPrefix + "Paired. Enter the port next to 'IP address & Port' in " +
                    "Wireless debugging."
                b.addAction(inputAction(app, "Port", "Connect port", 22))
            }
            savedPort > 0 -> {
                text = errorPrefix + "Tap Connect to link again on port " + savedPort +
                    ", or enter the new port from Wireless debugging."
                b.addAction(0, "Connect", actionIntent(app, ACTION_CONNECT, 11))
                b.addAction(inputAction(app, "New port", "Connect port", 23))
            }
            else -> {
                text = errorPrefix + "Turn on Wireless debugging, tap 'Pair device with pairing " +
                    "code', and enter the pairing port here."
                b.addAction(inputAction(app, "Pair port", "Pairing port", 20))
            }
        }
        b.setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
        post(app, nm, b)
    }

    private fun post(app: Context, nm: NotificationManager, b: NotificationCompat.Builder) {
        try {
            nm.notify(ID, b.build())
        } catch (t: Throwable) {
            AppLog.d(app, "ADB notification failed: " + t.javaClass.simpleName + " " + (t.message ?: ""))
        }
    }

    /** The Connect button: connects on the saved port, on a worker thread, and updates the text. */
    fun connectFromNotif(ctx: Context) {
        val app = ctx.applicationContext
        if (connecting) return
        val prefs = Prefs(app)
        if (!prefs.adbEnabled || prefs.adbPort <= 0) {
            refresh(app)
            return
        }
        startConnect(app, prefs.adbPort)
    }

    /** The Disconnect button. */
    fun disconnectFromNotif(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            AdbHub.disconnect(app)
            bumpTick()
        }.also { it.isDaemon = true }.start()
    }

    /** Typed text from an inline reply action: pairing port, pairing code or connect port. */
    fun handleInput(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        val prefs = Prefs(app)
        val results = RemoteInput.getResultsFromIntent(intent) ?: return
        val text = results.getCharSequence(KEY_INPUT)?.toString()?.trim() ?: ""
        val digits = text.filter { it.isDigit() }
        if (digits.isEmpty()) {
            lastError = "Enter numbers only."
            refresh(app)
            return
        }
        val current = step
        val saved = prefs.adbPort
        when {
            current == STEP_CODE -> {
                if (digits.length != 6) {
                    lastError = "The pairing code has 6 digits."
                    refresh(app)
                    return
                }
                startPair(app, pairPort, digits)
            }
            current == STEP_CONNECT_PORT || (current == STEP_PAIR_PORT && saved > 0) -> {
                val p = digits.take(6).toIntOrNull() ?: 0
                if (p <= 0) {
                    lastError = "Enter the port shown next to 'IP address & Port'."
                    refresh(app)
                    return
                }
                prefs.adbPort = p
                step = STEP_CONNECT_PORT
                startConnect(app, p)
            }
            else -> {
                val p = digits.take(6).toIntOrNull() ?: 0
                if (p <= 0) {
                    lastError = "Enter the pairing port shown in the dialog."
                    refresh(app)
                    return
                }
                pairPort = p
                prefs.adbPairPort = p
                step = STEP_CODE
                lastError = ""
                refresh(app)
            }
        }
    }

    private fun startPair(app: Context, port: Int, code: String) {
        if (pairing) return
        pairing = true
        lastError = ""
        refresh(app)
        Thread {
            val e = try {
                AdbHub.pair(app, port, code)
            } catch (t: Throwable) {
                "pairing failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
            }
            pairing = false
            if (e.isEmpty()) {
                lastError = ""
                val savedPort = Prefs(app).adbPort
                if (savedPort > 0) {
                    // A connect port is already known: try it at once, else ask for the new one.
                    step = STEP_CONNECT_PORT
                    connecting = true
                    refresh(app)
                    Thread {
                        val c = try {
                            AdbHub.connect(app, savedPort)
                        } catch (t: Throwable) {
                            "connect failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
                        }
                        connecting = false
                        lastError = c
                        if (c.isEmpty()) {
                            step = STEP_PAIR_PORT
                            pairPort = 0
                            dismissed = false
                        } else {
                            step = STEP_CONNECT_PORT
                        }
                        refresh(app)
                        bumpTick()
                    }.also { it.isDaemon = true }.start()
                    return@Thread
                }
                step = STEP_CONNECT_PORT
            } else {
                lastError = e
                step = STEP_PAIR_PORT
                pairPort = 0
            }
            refresh(app)
        }.also { it.isDaemon = true }.start()
    }

    private fun startConnect(app: Context, port: Int) {
        if (connecting) return
        connecting = true
        lastError = ""
        refresh(app)
        Thread {
            val e = try {
                AdbHub.connect(app, port)
            } catch (t: Throwable) {
                "connect failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
            }
            connecting = false
            lastError = e
            if (e.isEmpty()) {
                step = STEP_PAIR_PORT
                pairPort = 0
                dismissed = false
            } else {
                step = STEP_CONNECT_PORT
            }
            refresh(app)
            bumpTick()
        }.also { it.isDaemon = true }.start()
    }

    /** Tells the screens to redraw their ADB status after a change made from the notification. */
    private fun bumpTick() {
        Handler(Looper.getMainLooper()).post { AppState.adbTick++ }
    }

    /** Called by [AdbHub.connect] once it knows the result, so the text matches every path. */
    fun noteResult(ctx: Context, error: String) {
        connecting = false
        lastError = error
        if (error.isEmpty()) {
            step = STEP_PAIR_PORT
            pairPort = 0
            dismissed = false
        }
        refresh(ctx)
    }

    /** Called by [AdbHub.disconnect]. */
    fun onDisconnect(ctx: Context) {
        connecting = false
        pairing = false
        lastError = ""
        refresh(ctx)
    }
}
