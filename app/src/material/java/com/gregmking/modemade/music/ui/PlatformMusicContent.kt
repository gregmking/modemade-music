@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.*
import androidx.compose.ui.res.colorResource
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicSearchUiState

@Composable
internal fun PlatformMusicContent(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, playbackPosition: () -> Long, searchState: MusicSearchUiState) {
    MusicLibraryScaffold(library, playback, actions, nav, splitDetails = true, playbackPosition = playbackPosition, searchState = searchState)
}

/** The title with its buttons beside it. A second line only for pages that have no buttons to say it all. */
@Composable
internal fun PlatformMusicHeading(title: String, count: String?, shuffle: LabeledAction? = null, sort: MusicSortMenu? = null) {
    val large = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = if (sort?.grid == true) 0.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val titleSlot: @Composable (Modifier) -> Unit = { m -> Text(title, m.semantics { heading() }, style = Modemade.tokens.typography.hero.copy(fontWeight = FontWeight(740))) }
            val buttons: @Composable () -> Unit = {
                shuffle?.let {
                    val haptic = rememberUiHaptics()
                    Button({ haptic(UiHaptic.Press); it.onClick() }, enabled = it.enabled, shapes = ButtonDefaults.shapes(RoundedCornerShape(28.dp), RoundedCornerShape(18.dp)),
                        contentPadding = PaddingValues(start = 18.dp, end = 24.dp), modifier = Modifier.heightIn(min = 56.dp)) {
                        AppSymbol(UiSymbol.Shuffle, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp)); Text(it.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight(700)))
                    }
                }
                sort?.takeIf { it.labels.isNotEmpty() }?.let { SortButton(it) }
            }
            if (large || maxWidth < 330.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                titleSlot(Modifier.fillMaxWidth()); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
            } else Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                titleSlot(Modifier.weight(1f)); buttons()
            }
        }
        if (count != null && shuffle == null) Text(count, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SortButton(sort: MusicSortMenu) = Box {
    var menu by remember { mutableStateOf(false) }
    FilledTonalIconButton({ menu = true }, Modifier.size(48.dp, 56.dp), shape = RoundedCornerShape(20.dp)) {
        AppSymbol(UiSymbol.Sort, stringResource(if (sort.grid != null) R.string.ui_music_sort_and_view else R.string.ui_music_sort))
    }
    DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(24.dp)) {
        sort.labels.forEachIndexed { index, label ->
            DropdownMenuItem(text = { Text(label) }, onClick = { sort.onSelect(index); menu = false },
                trailingIcon = if (sort.selected == index) ({ AppSymbol(UiSymbol.Check) }) else null)
        }
        sort.grid?.let { grid ->
            HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 12.dp))
            listOf(true to R.string.ui_music_grid, false to R.string.ui_music_list).forEach { (value, label) ->
                DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = { sort.onGrid(value); menu = false },
                    leadingIcon = { AppSymbol(if (value) UiSymbol.Grid else UiSymbol.List) }, trailingIcon = if (grid == value) ({ AppSymbol(UiSymbol.Check) }) else null)
            }
        }
    }
}

@Composable
internal fun PlatformMusicSection(title: String, count: Int? = null) {
    Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight(700)),
        modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 10.dp).semantics { heading() })
}

/** The list itself says enough. */
@Composable
internal fun PlatformMusicListFoot(count: Int, durationMs: Long) = Unit

/** A few words on the page itself, under a title or a list. */
@Composable
internal fun PlatformMusicNote(text: String, modifier: Modifier = Modifier) = AppText(text, modifier, TextRole.Caption, TextTone.Secondary)

/** The cover's light on the wall behind it, gone by the time the list starts. */
@Composable
internal fun PlatformMusicPageBackdrop(artwork: String?, scroll: () -> Int?) {
    if (artwork == null) return
    val page = Modemade.tokens.colors.page
    Box(Modifier.fillMaxWidth().height(620.dp).graphicsLayer {
        val by = scroll()
        translationY = -(by ?: 0).toFloat()
        alpha = if (by == null) 0f else 1f
    }.clipToBounds()) {
        MusicArtwork(artwork, Modifier.align(Alignment.TopCenter).requiredSize(590.dp).graphicsLayer { translationY = -140.dp.toPx(); alpha = 0.55f }
            .blur(60.dp, BlurredEdgeTreatment.Unbounded))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 0.35f to page.copy(alpha = 0.3f), 0.7f to page)))
    }
}

@Composable
internal fun PlatformMusicDetailHero(hero: MusicHero, play: LabeledAction, shuffle: LabeledAction) {
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = if (hero.artist) appPortraitShape(0) else RoundedCornerShape(44.dp)
        MusicArtwork(hero.artwork, Modifier.size(212.dp).then(if (hero.coverKey != null) Modifier.pageCover(hero.coverKey, shape) else Modifier).clip(shape),
            if (hero.artist) UiSymbol.Artists else UiSymbol.Albums, hero.title)
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 16.dp)) {
            val long = hero.title.length > 22
            Text(hero.title, Modifier.semantics { heading() }, color = colors.onPage, style = Modemade.tokens.typography.hero.copy(fontSize = if (long) 34.sp else 46.sp,
                lineHeight = if (long) 40.sp else 52.sp, fontWeight = FontWeight(760), letterSpacing = (-1.2).sp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 2.dp)) {
                val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp)
                hero.byline?.let {
                    Text(it, if (hero.onByline != null) Modifier.clickable(role = Role.Button, onClick = hero.onByline) else Modifier,
                        style = style.copy(fontWeight = FontWeight(700)), color = colors.accent)
                }
                val songs = pluralStringResource(R.plurals.ui_music_song_count, hero.count, hero.count)
                Text(if (hero.durationMs > 0L) stringResource(R.string.ui_music_list_two, songs, durationWords(hero.durationMs)) else songs,
                    Modifier.align(Alignment.CenterVertically), style = style, color = colors.secondaryText)
            }
            AppActionPair(play, shuffle, Modifier.fillMaxWidth().padding(top = 14.dp))
        }
    }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = 560.dp).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f).semantics { heading() })
                MusicIconButton(UiSymbol.Close, stringResource(R.string.ui_music_close), onClick = close)
            }
            body()
        }
    }
}

/** The page says it all, so the tab's name isn't repeated over it. */
@Composable
internal fun PlatformMusicEmpty(@Suppress("UNUSED_PARAMETER") page: String, title: String, detail: String, action: LabeledAction) =
    AppEmptyPage(title, detail, action, EmptyScene.Library, Modifier.bleed(Modemade.tokens.spacing.page).padding(top = 56.dp), colorResource(R.color.app_mark))

internal val PlatformFolderSide = 16.dp

@Composable
internal fun PlatformFolderIntro(title: String, intro: String) = Column(Modifier.padding(bottom = 8.dp)) {
    AppText(title, role = TextRole.Display, modifier = Modifier.semantics { heading() })
    AppText(intro, Modifier.padding(top = 8.dp), TextRole.Body, TextTone.Secondary)
}

@Composable
internal fun PlatformFolderRow(position: GroupPosition, label: String, on: Boolean, set: (Boolean) -> Unit, detail: String) =
    AppSurface(Modifier.fillMaxWidth().padding(bottom = if (position.index < position.count - 1) 8.dp else 0.dp)) { AppToggle(label, on, set, detail = detail) }

@Composable
internal fun PlatformSleepStatus(status: String, on: Boolean, modifier: Modifier) =
    AppText(status, modifier, TextRole.Numeric, if (on) TextTone.Accent else TextTone.Secondary)
