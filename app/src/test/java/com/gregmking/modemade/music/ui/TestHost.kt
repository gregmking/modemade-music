package com.gregmking.modemade.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.lyrics.LyricsPresentation
import com.gregmking.modemade.music.presentation.MusicCollectionsUiState
import com.gregmking.modemade.music.ui.parity.LocalMusicParity
import com.gregmking.modemade.music.ui.parity.MusicParityActions
import com.gregmking.modemade.music.ui.parity.MusicParityHost
import com.gregmking.modemade.music.ui.parity.MusicParityState
import kotlinx.coroutines.flow.emptyFlow
import java.lang.reflect.Proxy

/** The app's theme and host around a screen, for tests that are about neither. [calls] collects "name:arguments". */
@Composable
internal fun MusicTestTheme(mode: ThemeMode = ThemeMode.Light, state: MusicParityState = MusicParityState(collections = MusicCollectionsUiState(loading = false)),
    calls: MutableList<String> = mutableListOf(), content: @Composable () -> Unit) {
    ModemadeTheme(SelectedSkin, mode, dynamicColor = false) {
        CompositionLocalProvider(LocalMusicParity provides testHost(state, calls), content = content)
    }
}

internal fun testHost(state: MusicParityState, calls: MutableList<String>): MusicParityHost {
    val actions = Proxy.newProxyInstance(MusicParityActions::class.java.classLoader, arrayOf(MusicParityActions::class.java)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "Test actions"
            "artistLikedTracks" -> emptyFlow<Any>()
            "backUp", "restore" -> false
            else -> { calls += (listOf(method.name) + args.orEmpty()).joinToString(":"); null }
        }
    } as MusicParityActions
    return MusicParityHost(state, actions, LyricsPresentation(), {}, {}, {}, {}, null, {}, {})
}
