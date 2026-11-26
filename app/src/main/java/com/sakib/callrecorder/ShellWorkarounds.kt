package com.sakib.callrecorder

import android.annotation.SuppressLint
import android.app.Application
import android.app.Instrumentation
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Looper
import android.os.Process
import android.util.Log

/*
 * Everything in this file runs ONLY inside the Shizuku process (adb shell, uid 2000).
 *
 * A plain `app_process` has no Android "application" around it. The audio code, however, asks
 * "which app is recording?" and checks it. These helpers build a small fake environment that says
 * "the shell app (com.android.shell, uid 2000) is recording", which is true for this process.
 * The technique is the same one scrcpy uses to capture audio from a shell process.
 */

const val SHELL_PACKAGE = "com.android.shell"
private const val TAG = "CallRecorderShell"

/** A Context that claims to be the shell app. */
class FakeShellContext private constructor(base: Context) : ContextWrapper(base) {
    companion object {
        @Volatile
        private var instance: FakeShellContext? = null

        @Synchronized
        fun get(): FakeShellContext {
            val cur = instance
            if (cur != null) return cur
            val sys = ShellWorkarounds.getSystemContext()
                ?: throw IllegalStateException("No system context in the shell process")
            val made = FakeShellContext(sys)
            instance = made
            return made
        }
    }

    override fun getPackageName(): String = SHELL_PACKAGE

    override fun getOpPackageName(): String = SHELL_PACKAGE

    @SuppressLint("NewApi")
    override fun getAttributionSource(): AttributionSource {
        return AttributionSource.Builder(Process.SHELL_UID).setPackageName(SHELL_PACKAGE).build()
    }

    @SuppressLint("NewApi")
    override fun getDeviceId(): Int = Context.DEVICE_ID_DEFAULT

    override fun getApplicationContext(): Context = this

    override fun createPackageContext(packageName: String, flags: Int): Context = this
}

@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi")
object ShellWorkarounds {
    private val threadClass: Class<*> by lazy { Class.forName("android.app.ActivityThread") }

    private val thread: Any by lazy {
        val current = threadClass.getDeclaredMethod("currentActivityThread").apply { isAccessible = true }.invoke(null)
        current ?: createThread()
    }

    @Volatile
    private var applied = false

    private fun createThread(): Any {
        val ctor = threadClass.getDeclaredConstructor().apply { isAccessible = true }
        val t = ctor.newInstance()
        threadClass.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }.set(null, t)
        threadClass.getDeclaredField("mSystemThread").apply { isAccessible = true }.setBoolean(t, true)
        return t
    }

    fun getSystemContext(): Context? {
        return try {
            threadClass.getDeclaredMethod("getSystemContext").apply { isAccessible = true }.invoke(thread) as? Context
        } catch (t: Throwable) {
            Log.w(TAG, "No system context: " + t)
            null
        }
    }

    /** Safe to call many times. Each step is optional: a failing step is logged, not fatal. */
    @Synchronized
    fun apply(): String {
        if (applied) return "workarounds already applied"
        val sb = StringBuilder()
        try {
            if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
        } catch (t: Throwable) {
            sb.append("looper: ").append(t.javaClass.simpleName).append("; ")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sb.append(step("configController") { fillConfigurationController() })
        }
        sb.append(step("appInfo") { fillAppInfo() })
        sb.append(step("appContext") { fillAppContext() })
        applied = true
        return sb.toString()
    }

    private inline fun step(name: String, block: () -> Unit): String {
        return try {
            block()
            ""
        } catch (t: Throwable) {
            Log.w(TAG, name + " failed: " + t)
            name + " failed (" + t.javaClass.simpleName + "); "
        }
    }

    private fun fillAppInfo() {
        val bindDataClass = Class.forName("android.app.ActivityThread\$AppBindData")
        val bindData = bindDataClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val info = ApplicationInfo()
        info.packageName = SHELL_PACKAGE
        bindDataClass.getDeclaredField("appInfo").apply { isAccessible = true }.set(bindData, info)
        threadClass.getDeclaredField("mBoundApplication").apply { isAccessible = true }.set(thread, bindData)
    }

    private fun fillAppContext() {
        val app = Instrumentation.newApplication(Application::class.java, FakeShellContext.get())
        threadClass.getDeclaredField("mInitialApplication").apply { isAccessible = true }.set(thread, app)
    }

    private fun fillConfigurationController() {
        val controllerClass = Class.forName("android.app.ConfigurationController")
        val internalClass = Class.forName("android.app.ActivityThreadInternal")
        val controller = controllerClass.getDeclaredConstructor(internalClass)
            .apply { isAccessible = true }.newInstance(thread)
        threadClass.getDeclaredField("mConfigurationController").apply { isAccessible = true }.set(thread, controller)
    }
}
