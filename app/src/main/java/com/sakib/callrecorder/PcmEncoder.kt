package com.sakib.callrecorder

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/**
 * The Shizuku capture writes raw 16-bit PCM (the shell process cannot run the app's MediaRecorder).
 * This turns it into the same AAC .m4a every other part of the app already works with: the player,
 * the loudness check, the ringing trimmer and sharing all expect that.
 */
object PcmEncoder {
    private const val BYTES_PER_SAMPLE = 2

    fun encodeToM4a(pcm: File, out: File, sampleRate: Int): Boolean {
        if (!pcm.exists() || pcm.length() < BYTES_PER_SAMPLE * 400L) return false
        val tmp = File(out.parentFile, out.name + ".enc")
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxStarted = false
        var finished = false
        try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1
            )
            format.setInteger(
                MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC
            )
            format.setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)

            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec = enc
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()

            val mux = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val info = MediaCodec.BufferInfo()
            var track = -1
            var totalBytes = 0L
            var inputDone = false
            var loops = 0
            val src = pcm.inputStream().buffered()
            try {
                while (loops++ < 4_000_000) {
                    if (!inputDone) {
                        val inIdx = enc.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val dst = enc.getInputBuffer(inIdx)
                            if (dst == null) {
                                enc.queueInputBuffer(
                                    inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                dst.clear()
                                val room = minOf(dst.remaining(), 8192)
                                val chunk = ByteArray(room)
                                val n = src.read(chunk)
                                val pts = totalBytes * 1_000_000L / (BYTES_PER_SAMPLE * sampleRate)
                                if (n <= 0) {
                                    enc.queueInputBuffer(
                                        inIdx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    dst.put(chunk, 0, n)
                                    enc.queueInputBuffer(inIdx, 0, n, pts, 0)
                                    totalBytes += n
                                }
                            }
                        }
                    }

                    val outIdx = enc.dequeueOutputBuffer(info, 10_000)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxStarted) {
                            track = mux.addTrack(enc.outputFormat)
                            mux.start()
                            muxStarted = true
                        }
                    } else if (outIdx >= 0) {
                        val buf = enc.getOutputBuffer(outIdx)
                        val config = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (buf != null && info.size > 0 && !config && muxStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            mux.writeSampleData(track, buf, info)
                        }
                        enc.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            finished = true
                            break
                        }
                    }
                }
            } finally {
                try { src.close() } catch (e: Exception) { }
            }
        } catch (e: Exception) {
            finished = false
        } finally {
            try { codec?.stop() } catch (e: Exception) { }
            try { codec?.release() } catch (e: Exception) { }
            if (muxer != null) {
                try { if (muxStarted) muxer.stop() } catch (e: Exception) { }
                try { muxer.release() } catch (e: Exception) { }
            }
        }
        if (!finished || !tmp.exists() || tmp.length() < 1000L) {
            tmp.delete()
            return false
        }
        out.delete()
        if (!tmp.renameTo(out)) {
            try {
                tmp.copyTo(out, overwrite = true)
            } catch (e: Exception) {
                // leave out missing; the caller reports it
            }
            tmp.delete()
        }
        return out.exists() && out.length() > 1000L
    }
}
