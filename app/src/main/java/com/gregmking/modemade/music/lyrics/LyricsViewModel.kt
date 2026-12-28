package com.gregmking.modemade.music.lyrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.modemade.music.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** What the lyrics view shows. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data class Found(val lyrics: Lyrics) : LyricsState
    data object NotFound : LyricsState
    data object Untagged : LyricsState
    data object LookupOff : LyricsState
    data object Offline : LyricsState
    data object Failed : LyricsState
}

/**
 * The current song's lyrics, looked up only while the lyrics view is open ([show], then [hide]
 * when it closes, which also stops any waiting retry). With no connection it waits and tries
 * again the moment one comes back; when LRCLIB fails it tries again after a short wait, waiting
 * longer each time. Reopening a song already looked up reads the answer from the phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val repository: LyricsRepository,
    settings: SettingsRepository,
) : ViewModel() {
    // Keep the request and its consent atomic, so switching songs cannot authorize a stale one.
    private data class Request(val song: LyricsRequest, val onlineAllowed: Boolean)
    private val request = MutableStateFlow<Request?>(null)
    private val retries = MutableStateFlow(0)

    val state: StateFlow<LyricsState> = combine(request, settings.lyricsOnline, retries) { request, online, _ ->
        request to (online && request?.onlineAllowed == true)
    }
        .flatMapLatest { (current, lookUpOnline) ->
            // Closed: no work, and the last state stays for the view's fade-out.
            if (current == null) emptyFlow() else flow<LyricsState> {
                val song = current.song
                var wait = FIRST_RETRY_MS
                while (true) {
                    emit(LyricsState.Loading)
                    when (val result = repository.load(song, lookUpOnline)) {
                        is LyricsResult.Found -> { emit(LyricsState.Found(result.lyrics)); return@flow }
                        LyricsResult.NotFound -> { emit(LyricsState.NotFound); return@flow }
                        LyricsResult.Untagged -> { emit(LyricsState.Untagged); return@flow }
                        LyricsResult.LookupOff -> { emit(LyricsState.LookupOff); return@flow }
                        LyricsResult.Offline -> {
                            emit(LyricsState.Offline)
                            repository.online.filter { it }.first()
                        }
                        LyricsResult.Failed -> {
                            emit(LyricsState.Failed)
                            delay(wait)
                            wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
                        }
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), LyricsState.Loading)

    fun show(song: LyricsRequest, allowOnline: Boolean = false) {
        request.value = Request(song, allowOnline)
    }

    /** Call only in response to the user's explicit lyrics-lookup choice. */
    fun setOnlineAllowed(allowed: Boolean) {
        request.update { it?.copy(onlineAllowed = allowed) }
    }

    fun hide() { request.value = null }

    fun retry() { retries.value++ }

    private companion object {
        const val FIRST_RETRY_MS = 15_000L
        const val MAX_RETRY_MS = 5 * 60_000L
    }
}
