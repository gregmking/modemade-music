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
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/** What the lyrics view shows. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data class Found(val lyrics: Lyrics, val source: LyricsSource) : LyricsState
    data object NotFound : LyricsState
    data object Untagged : LyricsState
    data object LookupOff : LyricsState
    data object Offline : LyricsState
    data object Failed : LyricsState
}

/** Key the result to the exact request so a previous song's cached lyrics can't drive seeking. */
data class LyricsPresentation(val request: LyricsRequest? = null, val state: LyricsState = LyricsState.Loading)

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

    val presentation: StateFlow<LyricsPresentation> = combine(request, settings.lyricsOnline, retries) { request, online, _ ->
        request to (online && request?.onlineAllowed == true)
    }
        .flatMapLatest { (current, lookUpOnline) ->
            // Closing clears the request; no cached result can be mistaken for an open song.
            if (current == null) flowOf(LyricsPresentation()) else flow<LyricsPresentation> {
                val song = current.song
                var wait = FIRST_RETRY_MS
                while (true) {
                    emit(LyricsPresentation(song, LyricsState.Loading))
                    when (val result = repository.load(song, lookUpOnline)) {
                        is LyricsResult.Found -> { emit(LyricsPresentation(song, LyricsState.Found(result.lyrics, result.source))); return@flow }
                        LyricsResult.NotFound -> { emit(LyricsPresentation(song, LyricsState.NotFound)); return@flow }
                        LyricsResult.Untagged -> { emit(LyricsPresentation(song, LyricsState.Untagged)); return@flow }
                        LyricsResult.LookupOff -> { emit(LyricsPresentation(song, LyricsState.LookupOff)); return@flow }
                        LyricsResult.Offline -> {
                            emit(LyricsPresentation(song, LyricsState.Offline))
                            repository.online.filter { it }.first()
                        }
                        LyricsResult.Failed -> {
                            emit(LyricsPresentation(song, LyricsState.Failed))
                            delay(wait)
                            wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
                        }
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), LyricsPresentation())

    /** Older callers may observe the plain state; renderers should use the keyed presentation. */
    val state: StateFlow<LyricsState> = presentation.map { it.state }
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
