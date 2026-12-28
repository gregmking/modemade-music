package com.gregmking.modemade.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicSearchUiState
import com.gregmking.modemade.music.ui.parity.LocalMusicParity
import com.gregmking.modemade.music.ui.parity.MusicLyricsStage

@Composable
internal fun PlatformMusicContent(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, playbackPosition: () -> Long, searchState: MusicSearchUiState) {
    MusicLibraryScaffold(library, playback, actions, nav, splitDetails = true, playbackPosition = playbackPosition, searchState = searchState)
}

@Composable
internal fun PlatformMusicIcon(symbol: UiSymbol, label: String, enabled: Boolean = true, selected: Boolean? = null,
    symbolModifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = Modemade.tokens.colors
    val haptic = rememberUiHaptics()
    val feedback = { haptic(UiHaptic.Select); onClick() }
    val modifier = if (selected != null)
        Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { feedback() })
    else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = feedback)
    Box(Modifier.size(48.dp).alpha(if (enabled) 1f else 0.38f).clip(CircleShape)
        .background(if (selected == true) colors.raised else colors.surface)
        .semantics { contentDescription = label }.then(modifier), contentAlignment = Alignment.Center) {
        AppSymbol(symbol, modifier = symbolModifier.size(22.dp))
        if (selected == true) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(6.dp).clip(CircleShape).background(colors.accent))
    }
}

@Composable
internal fun PlatformMusicHeading(title: String, count: String?, shuffle: LabeledAction? = null,
    sortLabels: List<String> = emptyList(), selectedSort: Int = -1, onSort: (Int) -> Unit = {}, grid: Boolean? = null, onGrid: (Boolean) -> Unit = {}) {
    var showSort by remember { mutableStateOf(false) }
    val large = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val titleSlot: @Composable (Modifier) -> Unit = { m -> AppText(title, m.semantics { heading() }, TextRole.Display) }
            val shuffleSlot: @Composable () -> Unit = { shuffle?.let { AppButton(it.label, it.onClick, enabled = it.enabled) } }
            if (large || maxWidth < 280.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                titleSlot(Modifier.fillMaxWidth()); shuffleSlot()
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                titleSlot(Modifier.weight(1f)); shuffleSlot()
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val controls: @Composable () -> Unit = {
                if (sortLabels.isNotEmpty()) PlatformMusicIcon(UiSymbol.Sort, stringResource(R.string.ui_music_sort)) { showSort = true }
                if (grid != null) AppChoice(
                    listOf(Choice(stringResource(R.string.ui_music_grid), { AppSymbol(UiSymbol.Grid) }, iconOnly = true),
                        Choice(stringResource(R.string.ui_music_list), { AppSymbol(UiSymbol.List) }, iconOnly = true)),
                    if (grid) 0 else 1, { onGrid(it == 0) }, Modifier.width(144.dp))
            }
            if (large || maxWidth < 260.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                count?.let { AppText(it, role = TextRole.Caption, tone = TextTone.Secondary) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { controls() }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                AppText(count.orEmpty(), Modifier.weight(1f), TextRole.Caption, TextTone.Secondary)
                controls()
            }
        }
    }
    if (showSort) PlatformMusicPanel(stringResource(R.string.ui_music_sort), { showSort = false }) {
        AppListGroup {
            sortLabels.forEachIndexed { i, label ->
                AppListRow(label, selected = selectedSort == i, groupPosition = GroupPosition(i, sortLabels.size),
                    onClick = { onSort(i); showSort = false })
            }
        }
    }
}

@Composable
internal fun PlatformMusicSection(title: String) {
    AppText(title, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, role = TextRole.Section)
}

@Composable
internal fun PlatformMusicRowGap(index: Int, count: Int) = Unit

@Composable
internal fun PlatformMusicDetailHero(title: String, subtitle: String, artwork: String?, metadata: String,
    play: LabeledAction, shuffle: LabeledAction, artist: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val shape = if (artist) CircleShape else Modemade.tokens.shapes.artwork
            val info: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppText(title, modifier = Modifier.semantics { heading() }, role = TextRole.Headline)
                    AppText(subtitle, role = TextRole.Title)
                    AppText(metadata, role = TextRole.Numeric, tone = TextTone.Secondary)
                }
            }
            if (maxWidth < 310.dp || LocalDensity.current.fontScale >= 1.4f) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MusicArtwork(artwork, Modifier.widthIn(max = 160.dp).fillMaxWidth().aspectRatio(1f).clip(shape), if (artist) UiSymbol.Artists else UiSymbol.Albums)
                info()
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                MusicArtwork(artwork, Modifier.size(124.dp).clip(shape), if (artist) UiSymbol.Artists else UiSymbol.Albums)
                Box(Modifier.weight(1f)) { info() }
            }
        }
        AppActionPair(play, shuffle)
    }
}

@Composable
internal fun PlatformMusicMode(symbol: UiSymbol, active: Boolean) {
    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
        AppSymbol(symbol)
        if (active) Box(Modifier.align(Alignment.TopEnd).size(6.dp).clip(CircleShape).background(Modemade.tokens.colors.accent))
    }
}

@Composable
internal fun PlatformMusicPlayer(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, playbackPosition: () -> Long) {
    val parity = LocalMusicParity.current
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val width = maxWidth
            val height = maxHeight
            val wide = width >= 600.dp && width > height
            val compact = height < (if (parity != null) 760.dp else 650.dp) || LocalDensity.current.fontScale >= 1.3f
            val shape = Modemade.tokens.shapes.artwork
            val art: @Composable (Modifier) -> Unit = { m -> MusicPlayerArtwork(library, playback, m.clip(shape)) }
            if (wide) Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    MusicPlayerTop(library,playback,nav)
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        if (nav.lyricsOpen && parity != null) MusicLyricsStage(playback,playbackPosition,actions,Modifier.fillMaxSize())
                        else art(Modifier.size(minOf(maxWidth,maxHeight,440.dp)))
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)) { MusicPlayerControls(library, playback, actions, nav, playbackPosition) }
            } else if (compact) Column(Modifier.widthIn(max = 540.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MusicPlayerTop(library,playback,nav)
                if (nav.lyricsOpen && parity != null) MusicLyricsStage(playback,playbackPosition,actions,Modifier.fillMaxWidth().height(300.dp))
                else art(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f))
                MusicPlayerControls(library, playback, actions, nav, playbackPosition)
            } else Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MusicPlayerTop(library,playback,nav)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    if (nav.lyricsOpen && parity != null) MusicLyricsStage(playback,playbackPosition,actions,Modifier.fillMaxSize())
                    else art(Modifier.size(minOf(maxWidth,maxHeight,440.dp)))
                }
                MusicPlayerControls(library, playback, actions, nav, playbackPosition)
            }
        }
    }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            val panelHeight = maxHeight
            AppSurface(Modifier.widthIn(max = 540.dp).fillMaxWidth().heightIn(max = minOf(panelHeight, 640.dp))) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AppText(title, Modifier.weight(1f).semantics { heading() }, TextRole.Headline)
                        PlatformMusicIcon(UiSymbol.Close, stringResource(R.string.ui_music_close), onClick = close)
                    }
                    body()
                }
            }
        }
    }
}
