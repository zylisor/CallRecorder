package com.sakib.callrecorder

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Binder
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.system.exitProcess

/**
 * This class does NOT run in the app process. Shizuku starts it in a separate process owned by the
 * shell user (uid 2000), which is the identity Android allows to open MediaRecorder.AudioSource
 * .VOICE_CALL, the call's own uplink+downlink mix. That is why both sides are recorded here while
 * the normal microphone route can only hear this phone's speaker.
 *
 * Two details matter and are easy to get wrong:
 *  - the audio is written to a ParcelFileDescriptor opened by the app, because the shell user is
 *    not allowed to write into the app's private folder;
 *  - the AudioRecord is built with a Context that claims to be com.android.shell, because
 *    AudioFlinger checks the (uid, package) pair, not only the uid.
 */
@Keep
class ShellRecorder : IShellRecorder.Stub {

    private val lock = Any()
    private var capture: AudioRecord? = null
    private var worker: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var peak = 0

    @Volatile
    private var problem = ""

    private var base: Context? = null

    @Keep
    constructor() : this(null)

    @Keep
    constructor(context: Context?) {
        base = context
    }

    override fun start(out: ParcelFileDescriptor, source: Int, sampleRate: Int): String =
        clearIdentity {
            synchronized(lock) {
                stopInternal()
                peak = 0
                problem = ""
                val err = startInternal(out, source, sampleRate)
                if (err.isNotEmpty()) problem = err
                err
            }
        }

    override fun stop(): Int = clearIdentity {
        synchronized(lock) {
            stopInternal()
            peak
        }
    }

    override fun level(): Int = peak

    override fun lastError(): String = problem

    override fun destroy() {
        try {
            stop()
        } catch (e: Throwable) {
            // the process is going away anyway
        }
        exitProcess(0)
    }

    private fun startInternal(out: ParcelFileDescriptor, source: Int, sampleRate: Int): String {
        val rec = try {
            createRecord(source, sampleRate)
        } catch (t: Throwable) {
            return "AudioRecord could not be built: " + (t.message ?: t.javaClass.simpleName)
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            try { rec.release() } catch (e: Throwable) { }
            return "AudioRecord did not initialise (state " + rec.state + ")"
        }
        val started = try {
            rec.startRecording()
            true
        } catch (t: Throwable) {
            problem = "startRecording: " + (t.message ?: t.javaClass.simpleName)
            false
        }
        if (!started || rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            try { rec.release() } catch (e: Throwable) { }
            return if (problem.isNotEmpty()) problem else "The call audio source did not start"
        }

        capture = rec
        running = true
        val thread = Thread {
            var stream: FileOutputStream? = null
            try {
                stream = FileOutputStream(out.fileDescriptor)
                val buffer = ByteArray(BUFFER_BYTES)
                while (running) {
                    val n = try {
                        rec.read(buffer, 0, buffer.size)
                    } catch (t: Throwable) {
                        -1
                    }
                    if (n > 0) {
                        stream.write(buffer, 0, n)
                        var i = 0
                        while (i + 1 < n) {
                            val sample = ((buffer[i].toInt() and 0xFF) or (buffer[i + 1].toInt() shl 8))
                                .toShort().toInt()
                            val level = abs(sample)
                            if (level > peak) peak = level
                            i += 2
                        }
                    } else if (n < 0) {
                        break
                    }
                }
            } catch (t: Throwable) {
                problem = "Writing the audio failed: " + (t.message ?: t.javaClass.simpleName)
            } finally {
                try { stream?.flush() } catch (e: Throwable) { }
                try { stream?.close() } catch (e: Throwable) { }
                try { if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop() } catch (e: Throwable) { }
                try { rec.release() } catch (e: Throwable) { }
                try { out.close() } catch (e: Throwable) { }
                running = false
            }
        }
        thread.isDaemon = true
        thread.name = "call-capture"
        worker = thread
        thread.start()
        return ""
    }

    /**
     * The binder call arrives with the app's uid attached; without this, AudioRecord complains about
     * a uid that does not match the attribution and some ROMs refuse the call source outright.
     */
    private inline fun <T> clearIdentity(block: () -> T): T {
        val identity = Binder.clearCallingIdentity()
        val workSource = Binder.clearCallingWorkSource()
        return try {
            block()
        } finally {
            Binder.restoreCallingWorkSource(workSource)
            Binder.restoreCallingIdentity(identity)
        }
    }

    private fun stopInternal() {
        running = false
        val rec = capture
        capture = null
        if (rec != null) {
            try { rec.stop() } catch (e: Throwable) { }
        }
        val thread = worker
        worker = null
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(800)
            } catch (e: InterruptedException) {
                // ignore
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecord(source: Int, sampleRate: Int): AudioRecord {
        val builder = AudioRecord.Builder()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val ctx = shellContext()
            if (ctx != null) builder.setContext(ctx)
        }
        builder.setAudioSource(source)
        builder.setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
        )
        val min = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (min > 0) builder.setBufferSizeInBytes(min * 4)
        return builder.build()
    }

    /**
     * A Context that presents itself as com.android.shell. Without it AudioFlinger sees uid 2000
     * talking about the wrong package and refuses VOICE_CALL.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun shellContext(): Context? {
        val baseCtx = base ?: systemContext() ?: return null
        return ShellIdentity(baseCtx)
    }

    private fun systemContext(): Context? {
        return try {
            val cls = Class.forName("android.app.ActivityThread")
            val current = cls.getDeclaredMethod("currentActivityThread")
                .apply { isAccessible = true }.invoke(null)
            val thread = current
                ?: cls.getDeclaredMethod("systemMain").apply { isAccessible = true }.invoke(null)
            cls.getDeclaredMethod("getSystemContext")
                .apply { isAccessible = true }.invoke(thread) as? Context
        } catch (t: Throwable) {
            null
        }
    }

    companion object {
        /** 100 ms of 16 kHz 16-bit mono. */
        private const val BUFFER_BYTES = 3200
    }
}

@Keep
@RequiresApi(Build.VERSION_CODES.S)
private class ShellIdentity(base: Context) : ContextWrapper(base) {
    override fun getPackageName(): String = PACKAGE

    override fun getOpPackageName(): String = PACKAGE

    override fun getApplicationContext(): Context = this

    override fun getAttributionSource(): AttributionSource {
        return AttributionSource.Builder(UID).setPackageName(PACKAGE).build()
    }

    companion object {
        const val PACKAGE = "com.android.shell"

        /** The shell user. Process.SHELL_UID is hidden, so the value is written out. */
        const val UID = 2000
    }
}
