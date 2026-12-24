package com.sakib.callrecorder

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

/**
 * Keeps the scroll position of each screen in memory, so going back to a screen (or opening
 * another screen and coming back) shows the same place where the user was, not the top again.
 */
object ScrollMemory {
    private val scroll = HashMap<String, Int>()
    private val list = HashMap<String, Pair<Int, Int>>()

    fun getScroll(key: String): Int = scroll[key] ?: 0

    fun putScroll(key: String, value: Int) {
        scroll[key] = value
    }

    fun getList(key: String): Pair<Int, Int> = list[key] ?: Pair(0, 0)

    fun putList(key: String, index: Int, offset: Int) {
        list[key] = Pair(index, offset)
    }
}

/** A scroll state for a screen column that is restored when the user comes back to the screen. */
@Composable
fun rememberScreenScroll(key: String): ScrollState {
    val state = rememberScrollState(initial = ScrollMemory.getScroll(key))
    DisposableEffect(key) {
        onDispose { ScrollMemory.putScroll(key, state.value) }
    }
    return state
}

/** A list state for a screen list that is restored when the user comes back to the screen. */
@Composable
fun rememberScreenListState(key: String): LazyListState {
    val saved = ScrollMemory.getList(key)
    val state = rememberLazyListState(saved.first, saved.second)
    DisposableEffect(key) {
        onDispose {
            ScrollMemory.putList(key, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        }
    }
    return state
}
