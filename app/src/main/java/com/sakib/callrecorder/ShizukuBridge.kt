package com.sakib.callrecorder

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import rikka.shizuku.Shizuku

/**
 * The app side of the Shizuku route.
 *
 * Shizuku runs [ShellRecorder] as the shell user; this object asks for the permission, keeps the
 * connection alive and forwards start/stop. Shizuku does not survive a reboot on a non-rooted
 * phone, so every lookup is defensive: when it is not there the engine simply uses the old
 * microphone route instead of losing the call.
 */
object ShizukuBridge {
    private const val PERMISSION_CODE = 4211
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    private var app: Context? = null
    private var args: Shizuku.UserServiceArgs? = null
    private var connection: ServiceConnection? = null

    @Volatile
    private var proxy: IShellRecorder? = null

    @Volatile
    private var connecting = false

    @Volatile
    private var problem = ""

    fun ensure(ctx: Context) {
        if (app == null) app = ctx.applicationContext
    }

    fun binderAlive(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (t: Throwable) {
            false
        }
    }

    fun isInstalled(): Boolean {
        val ctx = app ?: return false
        return try {
            ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun permissionGranted(): Boolean {
        return try {
            binderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (t: Throwable) {
            false
        }
    }

    /** True once the shell service is bound, i.e. a call can really be captured this way. */
    fun ready(): Boolean = proxy != null && binderAlive()

    fun isConnected(): Boolean = proxy != null

    fun requestPermission() {
        try {
            if (binderAlive() && !permissionGranted()) Shizuku.requestPermission(PERMISSION_CODE)
        } catch (t: Throwable) {
            problem = "Could not ask Shizuku for permission: " + t.message
        }
    }

    fun bind(ctx: Context) {
        ensure(ctx)
        if (proxy != null || connecting) return
        if (!permissionGranted()) return
        val appCtx = ctx.applicationContext
        val serviceArgs = args ?: userServiceArgs(appCtx).also { args = it }
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                connecting = false
                proxy = if (binder == null) null else IShellRecorder.Stub.asInterface(binder)
                problem = if (proxy == null) "Shizuku returned no recorder service" else ""
                AppLog.d(appCtx, "Shizuku recorder connected: " + (proxy != null))
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                proxy = null
                AppLog.d(appCtx, "Shizuku recorder disconnected")
            }
        }
        connection = conn
        connecting = true
        try {
            Shizuku.bindUserService(serviceArgs, conn)
            AppLog.d(appCtx, "Shizuku recorder binding requested")
        } catch (t: Throwable) {
            connecting = false
            problem = "Shizuku binding failed: " + (t.message ?: t.javaClass.simpleName)
            AppLog.d(appCtx, problem)
        }
    }

    fun unbind() {
        val conn = connection ?: return
        connection = null
        proxy = null
        try {
            val serviceArgs = args
            if (serviceArgs != null && binderAlive()) {
                Shizuku.unbindUserService(serviceArgs, conn, true)
            }
        } catch (t: Throwable) {
            // the service may already be gone with Shizuku
        }
    }

    /** Returns "" when the capture started, otherwise the reason it did not. */
    fun start(out: ParcelFileDescriptor, source: Int, sampleRate: Int): String {
        val service = proxy ?: return "Shizuku is not connected"
        return try {
            val err = service.start(out, source, sampleRate)
            if (err.isEmpty()) "" else err
        } catch (t: Throwable) {
            "Shizuku call failed: " + (t.message ?: t.javaClass.simpleName)
        }
    }

    fun level(): Int {
        val service = proxy ?: return 0
        return try {
            service.level()
        } catch (t: Throwable) {
            0
        }
    }

    fun stop(): Int {
        val service = proxy ?: return 0
        return try {
            service.stop()
        } catch (t: Throwable) {
            0
        }
    }

    fun statusText(): String {
        if (!isInstalled()) return "not installed"
        if (!binderAlive()) return "installed, not running"
        if (!permissionGranted()) return "running, permission not given"
        if (proxy == null) return "running, connecting"
        return "ready"
    }

    fun lastProblem(): String = problem

    private fun userServiceArgs(ctx: Context): Shizuku.UserServiceArgs {
        val version = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()
        } catch (e: Exception) {
            1
        }
        val component = ComponentName(ctx.packageName, ShellRecorder::class.java.name)
        return Shizuku.UserServiceArgs(component)
            .daemon(false)
            .processNameSuffix("capture")
            .debuggable(false)
            .version(version)
    }
}
