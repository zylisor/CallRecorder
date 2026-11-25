package com.sakib.callrecorder

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Decodes the first seconds of a finished .m4a and returns the loudest PCM sample (0..32767).
 *
 * MediaRecorder.maxAmplitude is not trustworthy for the call audio sources: on many phones it
 * reports 0 for the whole call while the file contains perfectly good audio. The only reliable
 * answer is to decode the file and look at the samples, so that is what this does.
 * Returns null when the file cannot be decoded (then the caller falls back to maxAmplitude).
 */
object AudioProbe {
    private const val MAX_MS = 60_000L
    private const val EARLY_PEAK = 3000
    private const val GUARD_LOOPS = 12000

    fun peakOf(file: File): Int? {
        if (!file.exists() || file.length() < 1500L) return null
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) return null
            extractor.selectTrack(track)

            val dec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()

            val info = MediaCodec.BufferInfo()
            var peak = 0
            var inputDone = false
            var stopAtUs = Long.MAX_VALUE
            var loops = 0

            while (loops++ < GUARD_LOOPS) {
                if (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val buf = dec.getInputBuffer(inIdx)
                        val size = if (buf == null) -1 else extractor.readSampleData(buf, 0)
                        if (size < 0) {
                            dec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val time = extractor.sampleTime
                            dec.queueInputBuffer(inIdx, 0, size, time, 0)
                            extractor.advance()
                            if (stopAtUs == Long.MAX_VALUE) stopAtUs = time + MAX_MS * 1000
                        }
                    }
                }

                when (val outIdx = dec.dequeueOutputBuffer(info, 5_000)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    else -> if (outIdx >= 0) {
                        if (info.size > 0) {
                            val out = dec.getOutputBuffer(outIdx)
                            if (out != null) {
                                out.position(info.offset)
                                out.limit(info.offset + info.size)
                                val shorts = out.order(ByteOrder.nativeOrder()).asShortBuffer()
                                while (shorts.hasRemaining()) {
                                    val v = abs(shorts.get().toInt())
                                    if (v > peak) peak = v
                                }
                            }
                        }
                        dec.releaseOutputBuffer(outIdx, false)
                        if (peak >= EARLY_PEAK) break
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                        if (info.presentationTimeUs > stopAtUs) break
                    }
                }
            }
            try { dec.stop() } catch (e: Exception) { }
            peak
        } catch (e: Exception) {
            null
        } finally {
            try { codec?.release() } catch (e: Exception) { }
            try { extractor.release() } catch (e: Exception) { }
        }
    }
}
