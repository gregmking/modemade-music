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
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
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
 * when it closes, which also stops any waiting retry). LRCLIB is asked only while online lyrics
 * are on in Settings; then opening the view is enough, and so is a new song starting while it's
 * open. Plain lyrics in the file show while LRCLIB is asked for synced ones. With no connection
 * it waits and tries again the moment one comes back; when LRCLIB fails it tries again after a
 * short wait, waiting longer each time; the file's own lyrics stay up meanwhile. Reopening a
 * song already looked up reads the answer from the phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val repository: LyricsRepository,
    settings: SettingsRepository,
) : ViewModel() {
    private val request = MutableStateFlow<LyricsRequest?>(null)
    private val retries = MutableStateFlow(0)

    val presentation: StateFlow<LyricsPresentation> = combine(request, settings.lyricsOnline, retries) { request, online, _ -> request to online }
        .flatMapLatest { (song, lookUpOnline) ->
            // Closing clears the request; no cached result can be mistaken for an open song.
            if (song == null) flowOf(LyricsPresentation()) else channelFlow {
                var wait = FIRST_RETRY_MS
                var embeddedShown = false
                while (true) {
                    if (!embeddedShown) send(LyricsPresentation(song, LyricsState.Loading))
                    val result = repository.load(song, lookUpOnline) {
                        embeddedShown = true
                        send(LyricsPresentation(song, LyricsState.Found(it.lyrics, it.source)))
                    }
                    when (result) {
                        is LyricsResult.Found -> { send(LyricsPresentation(song, LyricsState.Found(result.lyrics, result.source))); return@channelFlow }
                        LyricsResult.NotFound -> { send(LyricsPresentation(song, LyricsState.NotFound)); return@channelFlow }
                        LyricsResult.Untagged -> { send(LyricsPresentation(song, LyricsState.Untagged)); return@channelFlow }
                        LyricsResult.LookupOff -> { send(LyricsPresentation(song, LyricsState.LookupOff)); return@channelFlow }
                        LyricsResult.Offline -> {
                            if (!embeddedShown) send(LyricsPresentation(song, LyricsState.Offline))
                            repository.online.filter { it }.first()
                        }
                        LyricsResult.Failed -> {
                            if (!embeddedShown) send(LyricsPresentation(song, LyricsState.Failed))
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

    fun show(song: LyricsRequest) { request.value = song }

    fun hide() { request.value = null }

    fun retry() { retries.value++ }

    private companion object {
        const val FIRST_RETRY_MS = 15_000L
        const val MAX_RETRY_MS = 5 * 60_000L
    }
}
