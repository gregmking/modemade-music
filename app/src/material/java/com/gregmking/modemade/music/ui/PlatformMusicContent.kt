@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.gregmking.modemade.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.bleed
import com.gregmking.modemade.design.material.CoverCorner
import com.gregmking.modemade.design.material.MaterialCoverHead
import com.gregmking.modemade.design.material.MaterialMenuButton
import com.gregmking.modemade.design.material.MaterialSection
import com.gregmking.modemade.design.material.MaterialSheet
import com.gregmking.modemade.design.material.MaterialTabHead
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicAlbumUi
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicSearchUiState
import com.gregmking.modemade.music.ui.pages.MusicSongPanel
import com.gregmking.modemade.music.ui.pages.SongTool

@Composable
internal fun PlatformMusicContent(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, playbackPosition: () -> Long, searchState: MusicSearchUiState) {
    MusicLibraryScaffold(library, playback, actions, nav, splitDetails = true, playbackPosition = playbackPosition, searchState = searchState)
}

/** A tab's name with its buttons beside it. A page's own name is larger, and moves into its bar. */
@Composable
internal fun PlatformMusicHeading(title: String, count: String?, shuffle: LabeledAction? = null, sort: MusicSortMenu? = null) {
    val menu = sort?.takeIf { it.labels.isNotEmpty() }
    val tab = LocalMusicPageBar.current == null
    Column(Modifier.fillMaxWidth().padding(start = if (tab) 8.dp else 0.dp, bottom = if (sort?.grid == true) 0.dp else 12.dp)) {
        if (tab) MaterialTabHead(title, action = shuffle?.copy(icon = { AppSymbol(UiSymbol.Shuffle) }), menu = menu?.let { { SortButton(it) } })
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f).namesPage(title).semantics { heading() }, style = Modemade.tokens.typography.hero)
            menu?.let { SortButton(it) }
        }
        if (count != null && shuffle == null) Text(count, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (count != null) updateTransition(scanLine(), "count").Crossfade(Modifier.padding(top = 4.dp), Modemade.tokens.motion.fadeSpec, { it != null }) { scan ->
            // As high with the ring as without, so nothing below moves.
            Row(Modifier.heightIn(min = 24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (scan != null) AppBusyMark(progress = scan.progress, size = 20.dp)
                Text(scan?.label ?: count, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SortButton(sort: MusicSortMenu) = Box {
    var menu by remember { mutableStateOf(false) }
    MaterialMenuButton(UiSymbol.Sort, stringResource(if (sort.grid != null) R.string.ui_music_sort_and_view else R.string.ui_music_sort)) { menu = true }
    DropdownMenuPopup(menu, { menu = false }) {
        val groups = if (sort.grid != null) 2 else 1
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groups)) {
            sort.labels.forEachIndexed { index, label ->
                SelectableDropdownMenuItem(sort.selected == index, { sort.onSelect(index); menu = false }, { Text(label) }, MenuDefaults.itemShape(index, sort.labels.size),
                    selectedLeadingIcon = { AppSymbol(UiSymbol.Check) })
            }
        }
        sort.grid?.let { grid ->
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, groups)) {
                listOf(true to R.string.ui_music_grid, false to R.string.ui_music_list).forEachIndexed { index, (value, label) ->
                    SelectableDropdownMenuItem(grid == value, { sort.onGrid(value); menu = false }, { Text(stringResource(label)) }, MenuDefaults.itemShape(index, 2),
                        selectedLeadingIcon = { AppSymbol(UiSymbol.Check) })
                }
            }
        }
    }
}

/** Beside the search: the way to the settings. */
@Composable
internal fun PlatformMusicActions(openSettings: () -> Unit) = MusicIconButton(UiSymbol.Settings, stringResource(R.string.ui_settings), onClick = openSettings)

/** What is said under an album's cover. */
@Composable
internal fun PlatformAlbumLine(album: MusicAlbumUi): String = album.artist

@Composable
internal fun PlatformSmartCover(@Suppress("UNUSED_PARAMETER") list: SmartList?, artwork: String?, symbol: UiSymbol) = MusicArtwork(artwork, Modifier.fillMaxSize(), symbol)

@Composable
internal fun PlatformMusicBrowse(rows: List<BrowseRow>) = MusicBrowseGroup(rows)

@Composable
internal fun PlatformPlaylistsHeading(create: LabeledAction, import: LabeledAction) = MusicPlaylistsHeading(create, import)

@Composable
internal fun PlatformPlaylistTools(add: LabeledAction?, more: (() -> Unit)?, empty: Boolean) = MusicPlaylistTools(add, more, empty)

@Composable
internal fun PlatformSongMenu(title: String, tools: List<SongTool>, @Suppress("UNUSED_PARAMETER") overPlayer: Boolean, close: () -> Unit) = MusicSongPanel(title, tools, close)

@Composable
internal fun PlatformMusicSection(title: String, @Suppress("UNUSED_PARAMETER") count: Int? = null) = MaterialSection(title)

/** The list itself says enough. */
@Composable
internal fun PlatformMusicListFoot(count: Int, durationMs: Long) = Unit

/** A few words on the page itself, under a title or a list. */
@Composable
internal fun PlatformMusicNote(text: String, modifier: Modifier = Modifier) = AppText(text, modifier, TextRole.Caption, TextTone.Secondary)

/** The page wears the colors of its cover, and needs no picture behind it. */
@Composable
internal fun PlatformMusicPageBackdrop(@Suppress("UNUSED_PARAMETER") artwork: String?, @Suppress("UNUSED_PARAMETER") scroll: () -> Int?) = Unit

@Composable
internal fun PlatformMusicDetailHero(hero: MusicHero, play: LabeledAction, shuffle: LabeledAction) {
    val colors = Modemade.tokens.colors
    val shape = if (hero.artist) appPortraitShape(0) else RoundedCornerShape(CoverCorner)
    MaterialCoverHead(hero.title, { side ->
        MusicArtwork(hero.artwork, Modifier.size(side).clip(shape),
            if (hero.artist) UiSymbol.Artists else UiSymbol.Albums, hero.title)
    }, Modifier.padding(bottom = 16.dp), Modifier.namesPage(hero.title), lines = {
        val style = MaterialTheme.typography.bodyMedium
        hero.byline?.let {
            Text(it, if (hero.onByline != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = hero.onByline) else Modifier,
                style = MaterialTheme.typography.titleMedium, color = if (hero.onByline != null) colors.accent else colors.secondaryText)
        }
        val songs = pluralStringResource(R.plurals.ui_music_song_count, hero.count, hero.count)
        Text(if (hero.durationMs > 0L) stringResource(R.string.ui_music_list_two, songs, durationWords(hero.durationMs)) else songs, style = style, color = colors.secondaryText)
    }) { AppActionPair(play, shuffle) }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) = MaterialSheet(title, close, content = body)

/** The page says it all, so the tab's name isn't repeated over it. */
@Composable
internal fun PlatformMusicEmpty(@Suppress("UNUSED_PARAMETER") page: String, title: String, detail: String, action: LabeledAction) =
    AppEmptyPage(title, detail, action, EmptyScene.Library, Modifier.bleed(Modemade.tokens.spacing.page).padding(top = 56.dp), colorResource(R.color.app_mark))

internal val PlatformFolderSide = 16.dp

internal val PlatformWays = MusicWays(settingIcons = true)

@Composable
internal fun PlatformFolderIntro(title: String, intro: String) = Column(Modifier.padding(bottom = 20.dp)) {
    Text(title, Modifier.namesPage(title).semantics { heading() }, style = Modemade.tokens.typography.hero)
    AppText(intro, Modifier.padding(top = 8.dp), TextRole.Body, TextTone.Secondary)
}

@Composable
internal fun PlatformFolderRow(position: GroupPosition, label: String, on: Boolean, set: (Boolean) -> Unit, detail: String) =
    AppToggle(label, on, set, Modifier.padding(bottom = if (position.index < position.count - 1) Modemade.tokens.spacing.groupGap else 0.dp), detail = detail, groupPosition = position)

@Composable
internal fun PlatformSleepStatus(status: String, on: Boolean, modifier: Modifier) =
    AppText(status, modifier, TextRole.Numeric, if (on) TextTone.Accent else TextTone.Secondary)
