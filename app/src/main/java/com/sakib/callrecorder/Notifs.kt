package com.sakib.callrecorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

object Notifs {
    /**
     * IMPORTANCE_MIN is the quietest channel Android allows: no sound, no icon in the status bar,
     * nothing on the lock screen, and it sits in the collapsed "Silent" part of the shade.
     * A running foreground service must keep one notification, so it cannot be removed completely.
     */
    const val CH_STATUS = "status_silent"
    const val CH_ALERT = "alerts"
    const val ID_STATUS = 1
    const val ID_ALERT = 2

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val status = NotificationChannel(
            CH_STATUS, "Recorder status (silent)", NotificationManager.IMPORTANCE_MIN
        )
        status.description = "Only keeps Android from stopping the recorder. It makes no sound."
        status.setShowBadge(false)
        status.enableVibration(false)
        status.enableLights(false)
        status.setSound(null, null)
        status.lockscreenVisibility = Notification.VISIBILITY_SECRET
        nm.createNotificationChannel(status)
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Alerts", NotificationManager.IMPORTANCE_DEFAULT)
        )
        // Version 1.1.0 used a louder channel for the same notification. Remove it so the
        // Android notification settings do not show two entries for one thing.
        nm.deleteNotificationChannel("status")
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
