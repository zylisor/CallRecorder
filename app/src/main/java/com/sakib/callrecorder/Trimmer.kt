package com.sakib.callrecorder

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Cuts the start off an AAC .m4a without re-encoding it (copies the audio frames). */
object Trimmer {
    /**
     * Keeps only the last [keepMs] milliseconds of [src].
     * Returns the new length in ms. If there is nothing worth cutting it returns the unchanged
     * length. Returns -1 when the file could not be processed; the file is then left untouched.
     */
    fun keepTail(src: File, keepMs: Long): Long {
        val tmp = File(src.parentFile, src.name + ".trim")
        val ex = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxStarted = false
        var resultMs = -1L
        try {
            ex.setDataSource(src.absolutePath)
            var track = -1
            var fmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    fmt = f
                    break
                }
            }
            if (track < 0 || fmt == null) return -1L
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else -1L
            if (durUs <= 0L) return -1L
            val keepUs = keepMs * 1000L
            if (durUs <= keepUs + 1_500_000L) return durUs / 1000L

            ex.selectTrack(track)
            ex.seekTo(durUs - keepUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val m = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val outTrack = m.addTrack(fmt)
            m.start()
            muxStarted = true

            val buf = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            var baseUs = -1L
            var lastUs = 0L
            var count = 0
            while (true) {
                buf.clear()
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val t = ex.sampleTime
                if (baseUs < 0L) baseUs = t
                info.offset = 0
                info.size = size
                info.presentationTimeUs = t - baseUs
                // Same flag value (1), spelled out for the muxer's own constant.
                info.flags = if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                    MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                m.writeSampleData(outTrack, buf, info)
                lastUs = info.presentationTimeUs
                count++
                if (!ex.advance()) break
            }
            if (count == 0) return -1L
            m.stop()
            muxStarted = false
            resultMs = lastUs / 1000L + 23L
        } catch (e: Exception) {
            resultMs = -1L
        } finally {
            try { ex.release() } catch (e: Exception) { }
            val m2 = muxer
            if (m2 != null) {
                try { if (muxStarted) m2.stop() } catch (e: Exception) { }
                try { m2.release() } catch (e: Exception) { }
            }
        }
        if (resultMs > 0L && tmp.exists() && tmp.length() > 1000L) {
            if (tmp.renameTo(src)) return resultMs
        }
        try { tmp.delete() } catch (e: Exception) { }
        return -1L
    }
}
