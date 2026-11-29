package com.sakib.callrecorder

import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * One MediaPlayer shared by the whole app. It plays a queue of recordings, so the player screen can
 * skip to the previous or the next call, and the next call starts by itself when one finishes.
 */
object Player {
    private var mp: MediaPlayer? = null

    /** Folder the queue's files live in, kept as a File so no Context is held in this singleton. */
    private var dir: File? = null

    var playingId by mutableStateOf<String?>(null)
    var isPlaying by mutableStateOf(false)
    var posMs by mutableIntStateOf(0)
    var durMs by mutableIntStateOf(0)

    /** The calls the current one was started from, in the order they were on the screen. */
    var queue by mutableStateOf<List<Rec>>(emptyList())
        private set
    var index by mutableIntStateOf(-1)
        private set

    val current: Rec? get() = queue.getOrNull(index)
    val hasPrev: Boolean get() = index > 0
    val hasNext: Boolean get() = index >= 0 && index < queue.lastIndex

    /** Starts the call at [at] and makes [list] the queue the player moves through. */
    fun playQueue(list: List<Rec>, at: Int, s: RecordingStore) {
        if (list.isEmpty()) return
        dir = s.dir
        queue = list
        playAt(at.coerceIn(0, list.lastIndex))
    }

    fun playAt(i: Int) {
        val rec = queue.getOrNull(i) ?: return
        val d = dir ?: return
        index = i
        open(rec.id, File(d, rec.id))
    }

    fun next() {
        if (hasNext) playAt(index + 1)
    }

    fun prev() {
        if (hasPrev) playAt(index - 1)
    }

    private fun open(id: String, file: File) {
        stopCurrent()
        try {
            val m = MediaPlayer()
            m.setDataSource(file.absolutePath)
            m.setOnCompletionListener {
                isPlaying = false
                posMs = 0
                // Carry on with the next call in the list; stop on the last one.
                if (hasNext) playAt(index + 1) else try { it.seekTo(0) } catch (e: Exception) { }
            }
            m.prepare()
            m.start()
            mp = m
            playingId = id
            durMs = m.duration
            posMs = 0
            isPlaying = true
        } catch (e: Exception) {
            stopCurrent()
        }
    }

    fun pause() {
        try { mp?.pause() } catch (e: Exception) { }
        isPlaying = false
    }

    fun resume() {
        try { mp?.start() } catch (e: Exception) { }
        isPlaying = true
    }

    fun seekTo(ms: Int) {
        try { mp?.seekTo(ms) } catch (e: Exception) { }
        posMs = ms
    }

    fun refresh() {
        val m = mp ?: return
        try {
            if (isPlaying) posMs = m.currentPosition
        } catch (e: Exception) { }
    }

    private fun stopCurrent() {
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        playingId = null
        isPlaying = false
        posMs = 0
        durMs = 0
    }

    /** Stops playback and forgets the queue, so the player screen has nothing to show. */
    fun release() {
        stopCurrent()
        queue = emptyList()
        index = -1
    }
}
