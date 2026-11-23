package com.sakib.callrecorder

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tiny text log kept on the phone so Sakib can send it when something fails. */
object AppLog {
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)

    fun file(ctx: Context): File {
        val dir = File(ctx.filesDir, "logs")
        dir.mkdirs()
        return File(dir, "app.log")
    }

    @Synchronized
    fun d(ctx: Context, msg: String) {
        try {
            val f = file(ctx)
            if (f.length() > 200_000) {
                f.writeText(f.readText().takeLast(50_000))
            }
            f.appendText(fmt.format(Date()) + "  " + msg + "\n")
        } catch (e: Exception) {
            // Logging must never crash the app.
        }
    }

    fun read(ctx: Context): String {
        return try {
            val f = file(ctx)
            if (f.exists()) f.readText().takeLast(6000) else "(log is empty)"
        } catch (e: Exception) {
            "(could not read log)"
        }
    }
}
