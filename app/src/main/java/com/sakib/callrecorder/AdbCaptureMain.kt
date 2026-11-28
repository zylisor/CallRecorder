package com.sakib.callrecorder

import android.os.ParcelFileDescriptor
import java.io.File

/**
 * Entry point of the capture helper that runs as the phone's OWN adb shell (uid 2000), started by
 * [AdbHub] over the app's direct ADB connection. No Shizuku app is involved.
 *
 * It reuses [ShellCapture] unchanged: the very same code the Shizuku path uses, because the
 * privilege that matters (uid 2000 = adb shell) is the same. The only thing that differs is who
 * starts the process.
 *
 * Started as:
 *   CLASSPATH=<dex> app_process /system/bin com.sakib.callrecorder.AdbCaptureMain <out> <stop> <status>
 *
 *   <out>    file the .m4a is written to (the app pulls it when the capture ends)
 *   <stop>   when this file appears, the capture stops and the file is finished
 *   <status> one line, rewritten constantly: STARTING / STARTED / PEAK <n> / STOPPED / ERROR <text>
 */
object AdbCaptureMain {
    private const val VOICE_CALL = 4
    private const val SAMPLE_RATE = 16000

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size < 3) {
            println("usage: <out> <stop> <status>")
            return
        }
        val outFile = File(args[0])
        val stopFile = File(args[1])
        val statusFile = File(args[2])
        write(statusFile, "STARTING")

        val capture = ShellCapture()
        var pfd: ParcelFileDescriptor? = null
        try {
            pfd = ParcelFileDescriptor.open(
                outFile,
                ParcelFileDescriptor.MODE_READ_WRITE or
                    ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE
            )
            val err = capture.start(pfd, VOICE_CALL, SAMPLE_RATE)
            if (err.isNotEmpty()) {
                write(statusFile, "ERROR " + err)
                return
            }
            write(statusFile, "STARTED")
            while (!stopFile.exists()) {
                write(statusFile, "PEAK " + capture.peak())
                try {
                    Thread.sleep(200)
                } catch (e: InterruptedException) {
                    break
                }
            }
            val msg = capture.stop()
            write(statusFile, if (msg.isEmpty()) "STOPPED" else "STOPPED " + msg)
        } catch (t: Throwable) {
            write(statusFile, "ERROR " + t.javaClass.simpleName + ": " + (t.message ?: ""))
        } finally {
            try { capture.stop() } catch (t: Throwable) { }
            try { pfd?.close() } catch (t: Throwable) { }
        }
    }

    private fun write(f: File, text: String) {
        try {
            f.writeText(text + "\n")
        } catch (t: Throwable) {
            // The status file is best effort; the app also reads the shell output.
        }
    }
}
