package com.sakib.callrecorder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

object Notifs {
    /**
     * Android requires every foreground service to post a notification, but it does NOT require that
     * notification to be visible. A channel with IMPORTANCE_NONE is accepted by startForeground()
     * while the shade stays clean: the recorder keeps running and nothing is shown to the user.
     * The channel id is new (not "status" / "status_silent") because Android remembers the
     * importance of an existing channel and ignores later attempts to change it.
     */
    const val CH_STATUS = "status_quiet"
    const val CH_ALERT = "alerts"
    const val CH_ADB = "adb_link"
    const val ID_STATUS = 1
    const val ID_ALERT = 2

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val status = NotificationChannel(
            CH_STATUS, "Recorder status (hidden)", NotificationManager.IMPORTANCE_NONE
        )
        status.description = "Hidden on purpose. Android needs it so the recorder is not stopped."
        status.setShowBadge(false)
        status.enableVibration(false)
        status.enableLights(false)
        status.setSound(null, null)
        status.lockscreenVisibility = Notification.VISIBILITY_SECRET
        nm.createNotificationChannel(status)
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Alerts", NotificationManager.IMPORTANCE_DEFAULT)
        )
        // Quiet row in the shade with the Connect / Disconnect button for method E.
        val adb = NotificationChannel(CH_ADB, "ADB connection", NotificationManager.IMPORTANCE_LOW)
        adb.description = "Shows whether the app is linked to the phone's adb, with Connect and Disconnect buttons."
        adb.setShowBadge(false)
        adb.enableVibration(false)
        adb.setSound(null, null)
        nm.createNotificationChannel(adb)
        // Older versions used louder channels for the same notification. Remove them so the
        // Android notification settings do not show three entries for one thing.
        nm.deleteNotificationChannel("status")
        nm.deleteNotificationChannel("status_silent")
    }

    /**
     * True when the app is allowed to show the "ADB connection" notification. Android 13 and newer
     * ask the user first; without that permission the notification is silently dropped.
     */
    fun canPostAdb(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && !Perm.has(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
            return false
        }
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        val ch = nm.getNotificationChannel(CH_ADB)
        return ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun openAppIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    fun status(ctx: Context, text: String): Notification {
        return NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Call Recorder")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(ctx))
            .build()
    }

    fun update(ctx: Context, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ID_STATUS, status(ctx, text))
    }

    fun postOpenApp(ctx: Context, text: String) {
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Call Recorder")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(ctx))
            .build()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ID_ALERT, n)
    }
}
