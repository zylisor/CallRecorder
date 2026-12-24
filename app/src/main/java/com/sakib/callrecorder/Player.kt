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

    /**
     * Picks the call at [at] without playing it. The small player then shows it, so one tap on play
     * starts it.
     */
    fun select(list: List<Rec>, at: Int, s: RecordingStore) {
        if (list.isEmpty()) return
        stopCurrent()
        dir = s.dir
        queue = list
        index = at.coerceIn(0, list.lastIndex)
    }

    /** Play button for the picked call: starts it, pauses it or carries on. */
    fun startOrResume() {
        if (playingId == null) {
            if (index >= 0) playAt(index)
        } else if (isPlaying) {
            pause()
        } else {
            resume()
        }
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
        val m = MediaPlayer()
        try {
            m.setDataSource(file.absolutePath)
            m.setOnCompletionListener {
                isPlaying = false
                // Leave the position at the end: the strip then shows the whole length instead of
                // jumping back to 00:00 while nothing is playing.
                posMs = if (durMs > 0) durMs else 0
                // Carry on with the next call in the list; stop on the last one.
                if (hasNext) playAt(index + 1)
            }
            // A broken file must not leave the app thinking it is playing.
            m.setOnErrorListener { _, _, _ ->
                isPlaying = false
                posMs = 0
                true
            }
            m.prepare()
            m.start()
            mp = m
            playingId = id
            durMs = m.duration
            posMs = 0
            isPlaying = true
        } catch (e: Exception) {
            // Release the player that never became the current one, so broken files do not leak it.
            try { m.release() } catch (e2: Exception) { }
            stopCurrent()
        }
    }

    fun pause() {
        try { mp?.pause() } catch (e: Exception) { }
        isPlaying = false
    }

    fun resume() {
        val m = mp ?: return
        try {
            // At the end of the file, play it again from the start.
            if (durMs > 0 && posMs >= durMs) m.seekTo(0)
            m.start()
            isPlaying = true
        } catch (e: Exception) {
            // start() throws when the player is not ready: do not claim that it is playing.
            isPlaying = false
        }
    }

    fun seekTo(ms: Int) {
        val to = if (durMs > 0) ms.coerceIn(0, durMs) else ms.coerceAtLeast(0)
        try { mp?.seekTo(to) } catch (e: Exception) { }
        posMs = to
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
