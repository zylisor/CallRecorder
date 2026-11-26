package com.sakib.callrecorder

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger

/*
 * Runs ONLY inside the Shizuku process (adb shell, uid 2000), which holds the system permission
 * CAPTURE_AUDIO_OUTPUT. With it, audio source VOICE_CALL gives the call's internal audio:
 * your voice AND the other person, without the loud speaker.
 *
 * It captures 16-bit mono PCM, encodes AAC and writes an .m4a straight into the file descriptor the
 * app passed in. It has no dependency on the rest of the app (no Compose, no AppState).
 */
class ShellCapture {
    private val tag = "CallRecorderShell"

    @Volatile private var running = false
    @Volatile private var worker: Thread? = null
    @Volatile private var finalMessage = ""
    private val peakSinceRead = AtomicInteger(0)

    private var record: AudioRecord? = null
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var out: ParcelFileDescriptor? = null
    private var muxStarted = false
    private var track = -1
    private var rate = 16000

    // ------------------------------------------------------------------ public API

    @Synchronized
    fun probe(): String {
        val sb = StringBuilder()
        sb.append("uid=").append(android.os.Process.myUid())
            .append(" sdk=").append(Build.VERSION.SDK_INT)
            .append(" brand=").append(Build.BRAND).append("\n")
        sb.append("workarounds: ").append(ShellWorkarounds.apply().ifEmpty { "ok" }).append("\n")
        var rec: AudioRecord? = null
        try {
            rec = createRecordWithRetries(4, rate)
            rec.startRecording()
            val state = rec.recordingState
            rec.stop()
            sb.append("VOICE_CALL capture: ").append(
                if (state == AudioRecord.RECORDSTATE_RECORDING) "OK (can start)" else "did not start, state=$state"
            ).append("\n")
        } catch (t: Throwable) {
            sb.append("VOICE_CALL capture FAILED: ").append(t.javaClass.simpleName).append(" ").append(t.message).append("\n")
        } finally {
            try { rec?.release() } catch (t: Throwable) { }
            stopForegroundWorkaround()
        }
        return sb.toString()
    }

    /** Returns "" when started, otherwise the error text. */
    @Synchronized
    fun start(file: ParcelFileDescriptor, source: Int, sampleRate: Int): String {
        if (running) return "already recording"
        rate = sampleRate
        out = file
        try {
            ShellWorkarounds.apply()
        } catch (t: Throwable) {
            return cleanupAfterFailure("workarounds failed: " + t)
        }

        val rec: AudioRecord
        try {
            rec = createRecordWithRetries(source, sampleRate)
            rec.startRecording()
        } catch (t: Throwable) {
            return cleanupAfterFailure("could not start the audio capture: " + t.javaClass.simpleName + " " + t.message)
        } finally {
            stopForegroundWorkaround()
        }
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            try { rec.release() } catch (t: Throwable) { }
            return cleanupAfterFailure("the audio capture did not start (state " + rec.recordingState + ")")
        }
        record = rec

        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1)
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            format.setInteger(MediaFormat.KEY_BIT_RATE, 48000)
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codec = c
            muxer = MediaMuxer(file.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (t: Throwable) {
            return cleanupAfterFailure("could not set up the encoder: " + t.javaClass.simpleName + " " + t.message)
        }

        muxStarted = false
        track = -1
        finalMessage = ""
        peakSinceRead.set(0)
        running = true
        val th = Thread({ captureLoop() }, "call-capture")
        worker = th
        th.start()
        return ""
    }

    fun peak(): Int = peakSinceRead.getAndSet(0)

    /** Stops, finishes the file. Returns "" or a message. */
    fun stop(): String {
        val th: Thread?
        synchronized(this) {
            if (!running && worker == null) return ""
            running = false
            th = worker
        }
        try {
            th?.join(8000)
        } catch (t: InterruptedException) { }
        synchronized(this) { worker = null }
        return finalMessage
    }

    // ------------------------------------------------------------------ internals

    @SuppressLint("MissingPermission")
    private fun createRecord(source: Int, sampleRate: Int): AudioRecord {
        val b = AudioRecord.Builder()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setContext(FakeShellContext.get())
        }
        b.setAudioSource(source)
        b.setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
        )
        val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min > 0) b.setBufferSizeInBytes(min * 8)
        return b.build()
    }

    /**
     * Android 11 only lets a capturing uid record if it has something visible on screen. The shell
     * has a tiny built-in activity for that; it is opened for the moment the capture starts.
     */
    private fun createRecordWithRetries(source: Int, sampleRate: Int): AudioRecord {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.R) {
            return createRecord(source, sampleRate)
        }
        startForegroundWorkaround()
        var last: Throwable? = null
        for (i in 0 until 5) {
            try {
                Thread.sleep(150)
                val test = createRecord(source, sampleRate)
                try {
                    test.startRecording()
                    test.stop()
                } finally {
                    test.release()
                }
                return createRecord(source, sampleRate)
            } catch (t: Throwable) {
                last = t
            }
        }
        throw IllegalStateException("Android 11 foreground workaround failed (is the screen unlocked?)", last)
    }

    private fun startForegroundWorkaround() {
        try {
            Runtime.getRuntime().exec(
                arrayOf(
                    "am", "start", "-a", "android.intent.action.MAIN",
                    "-c", "android.intent.category.LAUNCHER",
                    "-n", "com.android.shell/com.android.shell.HeapDumpActivity"
                )
            )
            Thread.sleep(200)
        } catch (t: Throwable) {
            Log.w(tag, "foreground workaround start failed: " + t)
        }
    }

    private fun stopForegroundWorkaround() {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.R) return
        try {
            Runtime.getRuntime().exec(arrayOf("am", "force-stop", "com.android.shell"))
        } catch (t: Throwable) {
            Log.w(tag, "foreground workaround stop failed: " + t)
        }
    }

    private fun cleanupAfterFailure(message: String): String {
        Log.w(tag, message)
        running = false
        try { record?.release() } catch (t: Throwable) { }
        record = null
        try { codec?.release() } catch (t: Throwable) { }
        codec = null
        try { muxer?.release() } catch (t: Throwable) { }
        muxer = null
        try { out?.close() } catch (t: Throwable) { }
        out = null
        return message
    }

    private fun captureLoop() {
        val rec = record ?: return
        val c = codec ?: return
        val info = MediaCodec.BufferInfo()
        val buf = ByteArray(4096)
        var totalSamples = 0L
        try {
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n < 0) {
                    finalMessage = "audio read error " + n
                    break
                }
                if (n == 0) continue

                var p = 0
                var i = 0
                while (i + 1 < n) {
                    val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
                    val a = if (s < 0) -s else s
                    if (a > p) p = a
                    i += 2
                }
                if (p > peakSinceRead.get()) peakSinceRead.set(p)

                var off = 0
                while (off < n) {
                    val inIdx = c.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val ib = c.getInputBuffer(inIdx)
                        if (ib == null) {
                            c.queueInputBuffer(inIdx, 0, 0, 0, 0)
                            continue
                        }
                        ib.clear()
                        val len = minOf(ib.remaining(), n - off)
                        ib.put(buf, off, len)
                        val pts = totalSamples * 1_000_000L / rate
                        c.queueInputBuffer(inIdx, 0, len, pts, 0)
                        off += len
                        totalSamples += (len / 2).toLong()
                    }
                    drain(c, info, false)
                }
                drain(c, info, false)
            }

            // end of stream
            var queued = false
            for (tries in 0 until 20) {
                val inIdx = c.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val pts = totalSamples * 1_000_000L / rate
                    c.queueInputBuffer(inIdx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    queued = true
                    break
                }
            }
            if (queued) drain(c, info, true)
        } catch (t: Throwable) {
            finalMessage = "capture loop error: " + t.javaClass.simpleName + " " + t.message
            Log.w(tag, finalMessage)
        } finally {
            try { rec.stop() } catch (t: Throwable) { }
            try { rec.release() } catch (t: Throwable) { }
            try { c.stop() } catch (t: Throwable) { }
            try { c.release() } catch (t: Throwable) { }
            try { if (muxStarted) muxer?.stop() } catch (t: Throwable) {
                if (finalMessage.isEmpty()) finalMessage = "muxer stop failed: " + t.message
            }
            try { muxer?.release() } catch (t: Throwable) { }
            try { out?.close() } catch (t: Throwable) { }
            record = null
            codec = null
            muxer = null
            out = null
            running = false
        }
    }

    private fun drain(c: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var idleRounds = 0
        while (true) {
            val outIdx = c.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) return
                idleRounds++
                if (idleRounds > 50) return
                continue
            }
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val m = muxer ?: return
                if (!muxStarted) {
                    track = m.addTrack(c.outputFormat)
                    m.start()
                    muxStarted = true
                }
                continue
            }
            if (outIdx < 0) continue
            val ob = c.getOutputBuffer(outIdx)
            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                info.size = 0
            }
            if (ob != null && info.size > 0 && muxStarted) {
                ob.position(info.offset)
                ob.limit(info.offset + info.size)
                muxer?.writeSampleData(track, ob, info)
            }
            c.releaseOutputBuffer(outIdx, false)
            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
        }
    }
}
