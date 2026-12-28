@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.gregmking.modemade.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import java.io.File
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
    if (selected == null) IconButton(onClick, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
        AppSymbol(symbol, label, symbolModifier)
    } else IconToggleButton(checked = selected, onCheckedChange = { onClick() }, enabled = enabled,
        shapes = IconButtonDefaults.toggleableShapes()) { AppSymbol(symbol, label, symbolModifier) }
}

@Composable
internal fun PlatformMusicHeading(title: String, count: String?, shuffle: LabeledAction? = null,
    sortLabels: List<String> = emptyList(), selectedSort: Int = -1, onSort: (Int) -> Unit = {}, grid: Boolean? = null, onGrid: (Boolean) -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    val large = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val titleSlot: @Composable (Modifier) -> Unit = { m -> Text(title, m.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }
            val shuffleButton: @Composable () -> Unit = {
                shuffle?.let {
                    Button(it.onClick, enabled = it.enabled, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                        AppSymbol(UiSymbol.Shuffle, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp)); Text(it.label)
                    }
                }
            }
            if (large || maxWidth < 280.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                titleSlot(Modifier.fillMaxWidth()); shuffleButton()
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                titleSlot(Modifier.weight(1f)); shuffleButton()
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val controls: @Composable () -> Unit = {
                if (sortLabels.isNotEmpty()) Box {
                    FilledTonalIconButton(onClick = { menu = true }, shapes = IconButtonDefaults.shapes()) {
                        AppSymbol(UiSymbol.Sort, stringResource(R.string.ui_music_sort))
                    }
                    DropdownMenu(menu, { menu = false }) {
                        sortLabels.forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label) },
                                onClick = { onSort(index); menu = false },
                                trailingIcon = if (selectedSort == index) ({ AppSymbol(UiSymbol.Check) }) else null)
                        }
                    }
                }
                if (grid != null) AppChoice(listOf(
                    Choice(stringResource(R.string.ui_music_grid), { AppSymbol(UiSymbol.Grid) }, iconOnly = true),
                    Choice(stringResource(R.string.ui_music_list), { AppSymbol(UiSymbol.List) }, iconOnly = true)),
                    if (grid) 0 else 1, { onGrid(it == 0) }, Modifier.width(144.dp))
            }
            if (large || maxWidth < 270.dp) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                count?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { controls() }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(count.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                controls()
            }
        }
    }
}

@Composable
internal fun PlatformMusicSection(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 8.dp).semantics { heading() })
}

@Composable
internal fun PlatformMusicRowGap(index: Int, count: Int) {
    if (index < count - 1) Spacer(Modifier.height(2.dp))
}

@Composable
internal fun PlatformMusicDetailHero(title: String, subtitle: String, artwork: String?, metadata: String,
    play: LabeledAction, shuffle: LabeledAction, artist: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val shape = if (artist) CircleShape else RoundedCornerShape(28.dp)
        MusicArtwork(artwork, Modifier.padding(top = 4.dp).widthIn(max = 224.dp).fillMaxWidth(0.70f).aspectRatio(1f)
            .shadow(12.dp, shape, clip = false).clip(shape), if (artist) UiSymbol.Artists else UiSymbol.Albums)
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() },
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(subtitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(metadata, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppActionPair(play, shuffle, Modifier.fillMaxWidth().padding(vertical = 8.dp))
    }
}

@Composable
internal fun PlatformMusicMode(symbol: UiSymbol, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(14.dp)).background(if (active) colors.secondaryContainer else Color.Transparent),
        contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides if (active) colors.onSecondaryContainer else colors.onSurfaceVariant) { AppSymbol(symbol) }
    }
}

@Composable
internal fun PlatformMusicPlayer(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, playbackPosition: () -> Long) {
    val parity = LocalMusicParity.current
    val colors = MaterialTheme.colorScheme
    val current = playback.current
    val track = remember(current?.id,library.tracks) { library.tracks.firstOrNull { it.id == current?.id && current?.isExternal != true } }
    val path = track?.largeArtworkPath ?: track?.artworkPath ?: localArtworkPath(current?.artworkUri)
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) {
        Box(Modifier.fillMaxSize().clipToBounds()) {
            if (parity != null) MaterialMusicAmbient(path,nav.lyricsOpen)
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val width = maxWidth
            val height = maxHeight
            val wide = width >= 600.dp && width > height
            val compact = height < (if (parity != null) 760.dp else 650.dp) || LocalDensity.current.fontScale >= 1.3f
            val scale by animateFloatAsState(if (parity != null && !playback.playing) .94f else 1f,label="music-art-scale")
            val art: @Composable (Modifier) -> Unit = { m ->
                val frame = if (parity != null) m.graphicsLayer { scaleX=scale;scaleY=scale }
                    .shadow(18.dp,RoundedCornerShape(22.dp),clip=false,ambientColor=colors.primary,spotColor=colors.primary).clip(RoundedCornerShape(22.dp))
                    else m.shadow(16.dp,RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp))
                MusicPlayerArtwork(library,playback,frame)
            }
            if (wide) Row(Modifier.fillMaxSize().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    MusicPlayerTop(library,playback,nav)
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        if (nav.lyricsOpen && parity != null) MusicLyricsStage(playback,playbackPosition,actions,Modifier.fillMaxSize())
                        else art(Modifier.size(minOf(maxWidth,maxHeight,440.dp)))
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)) { MusicPlayerControls(library, playback, actions, nav, playbackPosition) }
            } else if (compact) Column(Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MusicPlayerTop(library,playback,nav)
                if (nav.lyricsOpen && parity != null) MusicLyricsStage(playback,playbackPosition,actions,Modifier.fillMaxWidth().height(300.dp))
                else art(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f))
                MusicPlayerControls(library, playback, actions, nav, playbackPosition)
            } else Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MusicPlayerTop(library,playback,nav)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    if (nav.lyricsOpen && parity != null) MusicLyricsStage(playback,playbackPosition,actions,Modifier.fillMaxSize())
                    else art(Modifier.size(minOf(maxWidth,maxHeight,480.dp)))
                }
                MusicPlayerControls(library, playback, actions, nav, playbackPosition)
            }
        }
        }
    }
}

/** The approved expressive player uses the actual local cover as a blurred tonal field. */
@Composable
private fun MaterialMusicAmbient(artPath: String?, lyrics: Boolean) {
    val surface = MaterialTheme.colorScheme.surfaceDim
    Box(Modifier.fillMaxSize().background(surface)) {
        AnimatedContent(artPath,modifier=Modifier.fillMaxSize(),transitionSpec={ fadeIn() togetherWith fadeOut() },label="music-ambient-cover") { path ->
            if (!path.isNullOrBlank()) AsyncImage(
                model=remember(path){ File(path) },contentDescription=null,contentScale=ContentScale.Crop,
                modifier=Modifier.fillMaxSize().blur(78.dp).graphicsLayer { scaleX=1.25f;scaleY=1.25f })
        }
        // Match the approved design's strong tonal scrim; lyrics remain on a high-contrast surface.
        Box(Modifier.fillMaxSize().background(surface.copy(alpha=if(lyrics) .96f else .87f)))
    }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = 560.dp).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).semantics { heading() })
                PlatformMusicIcon(UiSymbol.Close, stringResource(R.string.ui_music_close), onClick = close)
            }
            body()
        }
    }
}
