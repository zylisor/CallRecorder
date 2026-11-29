package com.sakib.callrecorder

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * The version of the installed APK, read from the package manager instead of a hand-written
 * constant, so a screen can never show an old number after an update.
 */
object AppInfo {
    fun version(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (t: Throwable) {
        "?"
    }
}

object Perm {
    fun has(ctx: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val cn = ComponentName(ctx, CallAccessibilityService::class.java)
        val full = cn.flattenToString()
        val short = cn.flattenToShortString()
        return enabled.split(':').any { it.equals(full, true) || it.equals(short, true) }
    }

    fun ignoresBattery(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(ctx.packageName)
    }
}

object Intents {
    fun appInfo(ctx: Context): Intent {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    fun accessibilitySettings(): Intent {
        val i = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    fun ignoreBattery(ctx: Context): Intent {
        val i = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:" + ctx.packageName)
        )
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    fun xiaomiAutostart(): Intent {
        val i = Intent()
        i.component = ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity"
        )
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    fun xiaomiBattery(ctx: Context): Intent {
        val i = Intent()
        i.setClassName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
        i.putExtra("package_name", ctx.packageName)
        i.putExtra("package_label", "Call Recorder")
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return i
    }

    /** Tries the intent; if the phone refuses, opens App info instead. */
    fun open(ctx: Context, intent: Intent, fallbackToAppInfo: Boolean = true) {
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            if (fallbackToAppInfo) {
                try {
                    ctx.startActivity(appInfo(ctx))
                } catch (e2: Exception) {
                    // nothing else we can do
                }
            }
        }
    }

    fun shareFiles(ctx: Context, files: List<File>, mime: String) {
        if (files.isEmpty()) return
        if (files.size == 1) {
            shareFile(ctx, files[0], mime)
            return
        }
        try {
            val uris = ArrayList<Uri>()
            for (f in files) {
                uris.add(FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f))
            }
            val send = Intent(Intent.ACTION_SEND_MULTIPLE)
            send.type = mime
            send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(send, "Share " + files.size + " recordings")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        } catch (e: Exception) {
            AppLog.d(ctx, "Share failed: " + e.message)
        }
    }

    fun shareFile(ctx: Context, file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
            val send = Intent(Intent.ACTION_SEND)
            send.type = mime
            send.putExtra(Intent.EXTRA_STREAM, uri)
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(send, "Share")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        } catch (e: Exception) {
            AppLog.d(ctx, "Share failed: " + e.message)
        }
    }
}

object RootHelper {
    private val paths = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
        "/system/sbin/su", "/vendor/bin/su", "/data/local/xbin/su",
        "/data/local/bin/su", "/data/local/su"
    )

    fun isRootPresent(): Boolean {
        return try {
            paths.any { File(it).exists() }
        } catch (e: Exception) {
            false
        }
    }

    /** Best effort and UNTESTED: asks root to grant the system-only capture permission. */
    fun tryGrantCapture(pkg: String): String {
        return try {
            val p = Runtime.getRuntime().exec(
                arrayOf("su", "-c", "pm grant " + pkg + " android.permission.CAPTURE_AUDIO_OUTPUT")
            )
            val done = p.waitFor(3, TimeUnit.SECONDS)
            if (!done) {
                p.destroy()
                "su timed out"
            } else {
                "su exit=" + p.exitValue()
            }
        } catch (e: Exception) {
            "su failed: " + e.message
        }
    }
}

object Fmt {
    fun dur(ms: Long): String {
        val s = ms / 1000
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }

    fun date(ms: Long): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))
    }

    /** "14:32" - the time of the call, for the recording row. */
    fun clock(ms: Long): String {
        return SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))
    }

    /** "28 Nov" - the day of the call. */
    fun day(ms: Long): String {
        return SimpleDateFormat("dd MMM", Locale.US).format(Date(ms))
    }

    fun size(bytes: Long): String {
        return if (bytes >= 1024L * 1024L) String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        else String.format(Locale.US, "%d KB", bytes / 1024L)
    }
}

object Pin {
    private fun hash(salt: String, pin: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest((salt + pin).toByteArray()).joinToString("") { String.format("%02x", it) }
    }

    fun set(ctx: Context, pin: String) {
        val p = Prefs(ctx)
        val salt = UUID.randomUUID().toString()
        p.pinSalt = salt
        p.pinHash = hash(salt, pin)
    }

    fun check(ctx: Context, pin: String): Boolean {
        val p = Prefs(ctx)
        if (p.pinHash.isEmpty()) return true
        return hash(p.pinSalt, pin) == p.pinHash
    }
}
