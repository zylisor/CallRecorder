package com.sakib.callrecorder

import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** One MediaPlayer shared by the whole recordings list. */
object Player {
    private var mp: MediaPlayer? = null

    var playingId by mutableStateOf<String?>(null)
    var isPlaying by mutableStateOf(false)
    var posMs by mutableIntStateOf(0)
    var durMs by mutableIntStateOf(0)

    fun toggle(id: String, file: File) {
        if (playingId == id && mp != null) {
            if (isPlaying) pause() else resume()
        } else {
            start(id, file)
        }
    }

    private fun start(id: String, file: File) {
        release()
        try {
            val m = MediaPlayer()
            m.setDataSource(file.absolutePath)
            m.setOnCompletionListener {
                isPlaying = false
                posMs = 0
                try { it.seekTo(0) } catch (e: Exception) { }
            }
            m.prepare()
            m.start()
            mp = m
            playingId = id
            durMs = m.duration
            posMs = 0
            isPlaying = true
        } catch (e: Exception) {
            release()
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

    fun release() {
        try { mp?.release() } catch (e: Exception) { }
        mp = null
        playingId = null
        isPlaying = false
        posMs = 0
        durMs = 0
    }
}
