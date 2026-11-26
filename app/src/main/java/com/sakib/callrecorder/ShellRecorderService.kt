package com.sakib.callrecorder

import android.content.Context
import android.os.Binder
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * The class Shizuku starts inside the adb-shell process. It is only a thin wrapper: all the work is
 * in [ShellCapture]. The app talks to it through [IShellRecorder].
 */
@Keep
class ShellRecorderService() : IShellRecorder.Stub() {
    // Shizuku 13 looks for a constructor that takes a Context; older versions use the empty one.
    @Keep
    constructor(context: Context?) : this()

    private val capture = ShellCapture()

    private inline fun <T> asShell(block: () -> T): T {
        val identity = Binder.clearCallingIdentity()
        val workSource = Binder.clearCallingWorkSource()
        try {
            return block()
        } finally {
            Binder.restoreCallingWorkSource(workSource)
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun destroy() {
        try { capture.stop() } catch (t: Throwable) { }
        exitProcess(0)
    }

    override fun probe(): String = asShell { capture.probe() }

    override fun start(file: ParcelFileDescriptor, source: Int, sampleRate: Int): String =
        asShell { capture.start(file, source, sampleRate) }

    override fun peak(): Int = capture.peak()

    override fun stop(): String = asShell { capture.stop() }
}
