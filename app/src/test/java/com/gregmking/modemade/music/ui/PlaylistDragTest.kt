package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicCollectionsUiState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicPlaylistDetailUiState
import com.gregmking.modemade.music.presentation.MusicPlaylistEntryUi
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.parity.MusicParityActions
import com.gregmking.modemade.music.ui.parity.MusicParityState
import com.gregmking.modemade.music.ui.parity.MusicPlaylistDetailScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h1800dp-420dpi")
class PlaylistDragTest {
    @get:Rule val rule = createComposeRule()

    private val calls = mutableListOf<Pair<String, List<Any?>>>()
    private inline fun <reified T> recording(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "Recording"
                else -> { calls.add(method.name to args.orEmpty().toList()); null }
            }
        } as T

    @Test fun draggingTheHandleMovesTheSong() {
        val tracks = List(4) {
            MusicTrackUi(it.toLong(), "Song $it", "Artist", "Album", 10L, 20L, 60_000L, "content://test/$it", null, null, 1, 1)
        }
        val playlist = MusicPlaylistDetailUiState(5L, "Road trip", loading = false,
            entries = tracks.mapIndexed { i, track -> MusicPlaylistEntryUi(i, track) }, editable = true, slotIds = tracks.map { it.id })
        val state = MusicParityState(collections = MusicCollectionsUiState(loading = false), playlist = playlist)
        rule.setContent {
            ModemadeTheme(SelectedSkin, ThemeMode.Light, dynamicColor = false) {
                MusicPlaylistDetailScreen(5L, state, MusicLibraryUiState(tracks = tracks), PlaybackState(connected = true),
                    recording<MusicActions>(), recording<MusicParityActions>(), {}, {}, { _, _ -> })
            }
        }
        rule.dragFirstHandleDown(rows = 1.2f)
        rule.runOnIdle {
            assertEquals(listOf<Any?>(5L, listOf(1, 0, 2, 3), listOf(0L, 1L, 2L, 3L)), calls.single().second.take(3))
        }
    }
}
