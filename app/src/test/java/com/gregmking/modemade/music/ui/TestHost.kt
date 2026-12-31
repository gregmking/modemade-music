package com.gregmking.modemade.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.lyrics.LyricsPresentation
import com.gregmking.modemade.music.presentation.MusicCollectionsUiState
import com.gregmking.modemade.music.ui.pages.LocalMusicPages
import com.gregmking.modemade.music.ui.pages.MusicPageActions
import com.gregmking.modemade.music.ui.pages.MusicPagesHost
import com.gregmking.modemade.music.ui.pages.MusicPagesState
import kotlinx.coroutines.flow.emptyFlow
import java.lang.reflect.Proxy

/** The app's theme and host around a screen, for tests that are about neither. [calls] collects "name:arguments". */
@Composable
internal fun MusicTestTheme(mode: ThemeMode = ThemeMode.Light, state: MusicPagesState = MusicPagesState(collections = MusicCollectionsUiState(loading = false)),
    calls: MutableList<String> = mutableListOf(), content: @Composable () -> Unit) {
    ModemadeTheme(SelectedSkin, mode, dynamicColor = false) {
        CompositionLocalProvider(LocalMusicPages provides testHost(state, calls), content = content)
    }
}

internal fun testHost(state: MusicPagesState, calls: MutableList<String>): MusicPagesHost {
    val actions = Proxy.newProxyInstance(MusicPageActions::class.java.classLoader, arrayOf(MusicPageActions::class.java)) { proxy, method, args ->
        when (method.name) {
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "Test actions"
            "artistLikedTracks" -> emptyFlow<Any>()
            "backUp", "restore" -> false
            else -> { calls += (listOf(method.name) + args.orEmpty()).joinToString(":"); null }
        }
    } as MusicPageActions
    return MusicPagesHost(state, actions, LyricsPresentation(), {}, {}, {}, {}, null, {}, {})
}
