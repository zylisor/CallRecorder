package com.sakib.callrecorder

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import rikka.shizuku.Shizuku
import java.io.File

/**
 * App side of the "both voices" mode.
 *
 * Shizuku (a separate app) runs a small process with adb-shell rights. Our [ShellRecorderService]
 * lives in that process, because only the shell may capture the call's internal audio.
 * This object finds Shizuku, asks for permission, connects to that service and hands it files.
 */
object ShizukuHub {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQ_CODE = 7001
    private const val SAMPLE_RATE = 16000
    private const val VOICE_CALL = 4

    @Volatile
    var service: IShellRecorder? = null
        private set

    private var appCtx: Context? = null
    private var inited = false
    @Volatile private var binding = false
    private val ui = Handler(Looper.getMainLooper())

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            binding = false
            if (binder != null && binder.pingBinder()) {
                service = IShellRecorder.Stub.asInterface(binder)
                log("Shizuku service connected")
            }
            changed()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            binding = false
            log("Shizuku service disconnected")
            changed()
        }
    }

    // ------------------------------------------------------------------ setup

    /** Call once, early (App.onCreate). */
    fun init(app: Context) {
        if (inited) return
        inited = true
        appCtx = app.applicationContext
        try {
            Shizuku.addBinderReceivedListenerSticky(Shizuku.OnBinderReceivedListener {
                log("Shizuku is running (binder received)")
                ensureBound()
                changed()
            })
            Shizuku.addBinderDeadListener(Shizuku.OnBinderDeadListener {
                service = null
                binding = false
                log("Shizuku stopped (binder dead)")
                changed()
            })
            Shizuku.addRequestPermissionResultListener(
                Shizuku.OnRequestPermissionResultListener { _, grantResult ->
                    log("Shizuku permission result: " + grantResult)
                    if (grantResult == PackageManager.PERMISSION_GRANTED) ensureBound()
                    changed()
                }
            )
        } catch (t: Throwable) {
            log("Shizuku init failed: " + t)
        }
    }

    private fun log(msg: String) {
        val c = appCtx ?: return
        AppLog.d(c, msg)
    }

    private fun changed() {
        ui.post { AppState.shizukuTick++ }
    }

    // ------------------------------------------------------------------ status

    fun isInstalled(ctx: Context): Boolean {
        return try {
            ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (t: Throwable) {
            false
        }
    }

    fun isRunning(): Boolean = try { Shizuku.pingBinder() } catch (t: Throwable) { false }

    fun hasPermission(): Boolean {
        return try {
            isRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (t: Throwable) {
            false
        }
    }

    /** True when the shell service is connected and alive: recording can start right now. */
    fun isReady(): Boolean {
        val s = service ?: return false
        return try { s.asBinder().isBinderAlive } catch (t: Throwable) { false }
    }

    fun statusText(ctx: Context): String {
        val sb = StringBuilder()
        sb.append("Shizuku app installed: ").append(yn(isInstalled(ctx))).append("\n")
        val running = isRunning()
        sb.append("Shizuku running: ").append(yn(running)).append("\n")
        if (running) {
            try {
                val uid = Shizuku.getUid()
                sb.append("Shizuku runs as: ").append(if (uid == 0) "root" else if (uid == 2000) "adb shell" else "uid $uid")
                    .append(", version ").append(Shizuku.getVersion()).append("\n")
            } catch (t: Throwable) { }
        }
        sb.append("Permission for this app: ").append(yn(hasPermission())).append("\n")
        sb.append("Recorder service connected: ").append(yn(isReady())).append("\n")
        return sb.toString()
    }

    private fun yn(b: Boolean): String = if (b) "yes" else "no"

    // ------------------------------------------------------------------ actions

    fun requestPermission() {
        try {
            if (isRunning()) Shizuku.requestPermission(REQ_CODE)
        } catch (t: Throwable) {
            log("requestPermission failed: " + t)
        }
    }

    fun openShizukuApp(ctx: Context) {
        val i: Intent? = ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (i != null) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        }
    }

    /** Connects to our service inside Shizuku, if Shizuku runs and this app has permission. */
    @Synchronized
    fun ensureBound() {
        val ctx = appCtx ?: return
        if (isReady() || binding) return
        if (!hasPermission()) return
        try {
            val version = try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
            } catch (t: Throwable) {
                1
            }
            val args = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, ShellRecorderService::class.java.name))
                .daemon(false)
                .processNameSuffix("recorder")
                .debuggable(false)
                .version(version)
            binding = true
            Shizuku.bindUserService(args, connection)
            log("Shizuku: binding the recorder service")
        } catch (t: Throwable) {
            binding = false
            log("Shizuku bind failed: " + t)
        }
    }

    // ------------------------------------------------------------------ recording

    /** Where the shell process writes while recording. The engine moves it afterwards. */
    fun tempFile(ctx: Context, name: String): File {
        val dir = ctx.getExternalFilesDir("shizuku-tmp") ?: File(ctx.filesDir, "shizuku-tmp")
        dir.mkdirs()
        return File(dir, name)
    }

    /** Returns "" when the capture started, otherwise the error text. */
    fun startCapture(ctx: Context, name: String): String {
        val s = service ?: return "the Shizuku recorder service is not connected"
        val f = tempFile(ctx, name)
        try { f.delete() } catch (t: Throwable) { }
        var pfd: ParcelFileDescriptor? = null
        return try {
            pfd = ParcelFileDescriptor.open(
                f,
                ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            )
            s.start(pfd, VOICE_CALL, SAMPLE_RATE) ?: ""
        } catch (t: Throwable) {
            "Shizuku call failed: " + t.javaClass.simpleName + " " + t.message
        } finally {
            try { pfd?.close() } catch (t: Throwable) { }
        }
    }

    fun peak(): Int {
        return try { service?.peak() ?: 0 } catch (t: Throwable) { 0 }
    }

    fun stopCapture(): String {
        return try { service?.stop() ?: "" } catch (t: Throwable) { "Shizuku stop failed: " + t.javaClass.simpleName + " " + t.message }
    }

    /** Needs no phone call: checks every link of the chain and writes a 2 second test file. */
    fun selfTest(ctx: Context): String {
        val sb = StringBuilder()
        sb.append(statusText(ctx))
        ensureBound()
        if (!isReady()) {
            try { Thread.sleep(2500) } catch (t: InterruptedException) { }
        }
        val s = service
        if (s == null) {
            sb.append("The recorder service is not connected. Make sure Shizuku is running and allowed, then try again.\n")
            return sb.toString()
        }
        try {
            sb.append(s.probe() ?: "")
        } catch (t: Throwable) {
            sb.append("probe failed: ").append(t.javaClass.simpleName).append(" ").append(t.message).append("\n")
            return sb.toString()
        }
        val name = "selftest.m4a"
        val tmp = tempFile(ctx, name)
        val err = startCapture(ctx, name)
        if (err.isNotEmpty()) {
            sb.append("Test recording could not start: ").append(err).append("\n")
        } else {
            try { Thread.sleep(2000) } catch (t: InterruptedException) { }
            val m = stopCapture()
            sb.append("Test recording stopped: ").append(if (m.isEmpty()) "ok" else m).append("\n")
            sb.append("Test file written by the shell: ").append(tmp.length()).append(" bytes\n")
            if (tmp.length() < 1500L) {
                sb.append("The file is empty. The shell process could not write it.\n")
            } else {
                sb.append("Writing works. (Without a phone call the audio itself is silent, that is normal.)\n")
            }
        }
        try { tmp.delete() } catch (t: Throwable) { }
        return sb.toString()
    }
}
