package com.sakib.callrecorder

import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * The "ADB connection" notification that sits in the notification center while method E (the
 * app's own adb connection, no Shizuku app) is switched on. It shows whether the app is linked to
 * the phone's adb, and its button connects or disconnects without opening the app.
 */
object AdbNotif {
    const val ID = 3
    const val ACTION_CONNECT = "com.sakib.callrecorder.action.ADB_CONNECT"
    const val ACTION_DISCONNECT = "com.sakib.callrecorder.action.ADB_DISCONNECT"

    @Volatile private var connecting = false
    @Volatile private var lastError = ""

    private fun actionIntent(ctx: Context, action: String, code: Int): PendingIntent {
        val i = Intent(ctx, AdbActionReceiver::class.java)
        i.action = action
        return PendingIntent.getBroadcast(
            ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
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

    /**
     * Posts or updates the notification to match the current state. When method E is off the
     * notification is removed. Safe to call from any screen: it uses the cheap in-memory state
     * and never touches the socket.
     */
    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val prefs = Prefs(app)
        if (!prefs.adbEnabled) {
            try { nm.cancel(ID) } catch (t: Throwable) { }
            return
        }
        val port = prefs.adbPort
        val connected = AdbHub.isConnected()
        val text: String
        var actionLabel = ""
        var action = ""
        when {
            connecting -> text = "Connecting to the phone's adb..."
            connected -> {
                text = "Connected (port " + AdbHub.connectedPort() + "). Tap Disconnect to close it."
                actionLabel = "Disconnect"
                action = ACTION_DISCONNECT
            }
            port > 0 && lastError.isNotEmpty() -> {
                text = "Not connected. " + lastError.lines().first().take(110) +
                    ". Tap Connect to try again, or tap here if Wireless debugging has a new port."
                actionLabel = "Connect"
                action = ACTION_CONNECT
            }
            port > 0 -> {
                text = "Not connected. Tap Connect to link to the phone's adb (port " + port + ")."
                actionLabel = "Connect"
                action = ACTION_CONNECT
            }
            else -> text = "Not set up yet. Tap here to open the setup."
        }
        val b = NotificationCompat.Builder(app, Notifs.CH_ADB)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("ADB connection")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAdbIntent(app))
        if (action.isNotEmpty()) {
            val code = if (action == ACTION_CONNECT) 11 else 12
            b.addAction(0, actionLabel, actionIntent(app, action, code))
        }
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
        if (!prefs.adbEnabled) {
            refresh(app)
            return
        }
        if (prefs.adbPort <= 0) {
            refresh(app)
            return
        }
        connecting = true
        lastError = ""
        refresh(app)
        Thread {
            val e = try {
                AdbHub.connect(app, prefs.adbPort)
            } catch (t: Throwable) {
                "connect failed: " + t.javaClass.simpleName + " " + (t.message ?: "")
            }
            connecting = false
            lastError = e
            refresh(app)
            bumpTick()
        }.also { it.isDaemon = true }.start()
    }

    /** The Disconnect button. */
    fun disconnectFromNotif(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            AdbHub.disconnect(app)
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
        refresh(ctx)
    }

    /** Called by [AdbHub.disconnect]. */
    fun onDisconnect(ctx: Context) {
        connecting = false
        lastError = ""
        refresh(ctx)
    }
}
