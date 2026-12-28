package com.gregmking.modemade.music.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Main-thread arbiter for a delayed provider resolution versus explicit newer play selections. */
internal class LatestPlaybackIntent(private val scope: CoroutineScope) {
    private var generation = 0L
    private var pending: Job? = null

    fun invalidate() {
        generation++
        pending?.cancel()
        pending = null
    }

    fun <T, R> resolve(load: suspend () -> T, dispatch: (T) -> R, onResult: (R) -> Unit) {
        invalidate()
        val requested = generation
        pending = scope.launch {
            val loaded = load()
            // Provider code may be non-cooperative. Cancellation alone isn't the ordering contract.
            if (!isActive || requested != generation) return@launch
            val result = dispatch(loaded)
            // A dispatch may synchronously trigger another user selection.
            if (isActive && requested == generation) onResult(result)
        }
    }
}
