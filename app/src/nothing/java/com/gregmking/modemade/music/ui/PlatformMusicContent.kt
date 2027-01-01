package com.gregmking.modemade.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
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
import com.gregmking.modemade.design.nothing.NothingActionCard
import com.gregmking.modemade.design.nothing.NothingListHead
import com.gregmking.modemade.design.nothing.NothingSection
import com.gregmking.modemade.design.nothing.NothingTitle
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

/** The page's name, what can be done with all of it, then how much there is and how it's sorted. */
@Composable
internal fun PlatformMusicHeading(title: String, count: String?, shuffle: LabeledAction? = null, sort: MusicSortMenu? = null) {
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = if (shuffle != null) 20.dp else 4.dp, bottom = if (count == null) 12.dp else 0.dp)) {
        NothingTitle(title)
        if (shuffle != null) NothingActionCard(stringResource(R.string.shuffle_all), shuffle.onClick, Modifier.padding(top = 16.dp), shuffle.enabled) {
            AppSymbol(UiSymbol.Shuffle, modifier = Modifier.size(22.dp))
        }
        val scan = if (shuffle != null) scanLine() else null
        if (sort != null && sort.labels.isNotEmpty()) NothingListHead(scan?.label ?: count, sort.line, stringResource(R.string.ui_music_sort),
            mark = scan?.let { { AppProgressLine(it.progress, Modifier.width(49.dp)) } }) { choosing = true }
        else if (count != null) NothingListHead(count, null)
    }
    if (choosing && sort != null) PlatformMusicPanel(stringResource(if (sort.grid != null) R.string.ui_music_sort_and_view else R.string.ui_music_sort), { choosing = false }) {
        AppListGroup {
            sort.labels.forEachIndexed { i, label ->
                AppListRow(label, selected = sort.selected == i, groupPosition = GroupPosition(i, sort.labels.size), onClick = { sort.onSelect(i); choosing = false })
            }
        }
        sort.grid?.let { grid ->
            AppChoice(listOf(Choice(stringResource(R.string.ui_music_grid)), Choice(stringResource(R.string.ui_music_list))), if (grid) 0 else 1,
                { sort.onGrid(it == 0); choosing = false }, Modifier.fillMaxWidth())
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
internal fun PlatformMusicSection(title: String, count: Int? = null) = NothingSection(title, end = count?.toString())

/** What the list adds up to. */
@Composable
internal fun PlatformMusicListFoot(count: Int, durationMs: Long) =
    NothingListHead(pluralStringResource(R.plurals.ui_music_song_count, count, count), mediaTime(durationMs))

/** A few words on the page itself, under a title or a list. */
@Composable
internal fun PlatformMusicNote(text: String, modifier: Modifier = Modifier) =
    AppText(text, modifier.padding(horizontal = Modemade.tokens.spacing.textInset), TextRole.Supporting, TextTone.Secondary)

/** Paper stays paper. */
@Composable
internal fun PlatformMusicPageBackdrop(artwork: String?, scroll: () -> Int?) = Unit

@Composable
internal fun PlatformMusicDetailHero(hero: MusicHero, play: LabeledAction, shuffle: LabeledAction) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.textInset)) {
            val shape = Modemade.tokens.shapes.artwork
            val cover: @Composable () -> Unit = {
                MusicArtwork(hero.artwork, Modifier.size(120.dp).clip(shape),
                    if (hero.artist) UiSymbol.Artists else UiSymbol.Albums, hero.title)
            }
            val info: @Composable () -> Unit = {
                Column {
                    AppStyledText(hero.title, type.hero, Modifier.padding(bottom = 4.dp).semantics { heading() })
                    hero.byline?.let {
                        AppStyledText(it, type.body,
                            if (hero.onByline != null) Modifier.clickable(role = Role.Button, onClick = hero.onByline) else Modifier)
                    }
                    val facts = listOfNotNull(hero.year?.takeIf { it > 0 }?.toString(), hero.quality).joinToString(" · ")
                        .ifEmpty { pluralStringResource(R.plurals.ui_music_song_count, hero.count, hero.count) }
                    AppStyledText(facts, type.supporting, color = colors.secondaryText)
                }
            }
            if (maxWidth < 310.dp || LocalDensity.current.fontScale >= 1.4f) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { cover(); info() }
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { cover(); Box(Modifier.weight(1f)) { info() } }
        }
        AppActionPair(play, shuffle)
    }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    AppPanel(close, stringResource(R.string.ui_music_close), 540.dp) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppText(title, Modifier.weight(1f).semantics { heading() }, TextRole.Headline)
                MusicIconButton(UiSymbol.Close, stringResource(R.string.ui_music_close), onClick = close)
            }
            body()
        }
    }
}

@Composable
internal fun PlatformMusicEmpty(page: String, title: String, detail: String, action: LabeledAction) = Column(Modifier.padding(top = 20.dp)) {
    PlatformMusicHeading(page, null)
    AppEmptyPage(title, detail, action, EmptyScene.Library, Modifier.bleed(Modemade.tokens.spacing.page))
}

internal val PlatformFolderSide = 12.dp

internal val PlatformWays = MusicWays()

@Composable
internal fun PlatformFolderIntro(title: String, intro: String) = Column(Modifier.padding(bottom = 16.dp)) {
    NothingTitle(title)
    PlatformMusicNote(intro, Modifier.padding(top = 8.dp))
}

@Composable
internal fun PlatformFolderRow(position: GroupPosition, label: String, on: Boolean, set: (Boolean) -> Unit, detail: String) {
    AppToggle(label, on, set, detail = detail, groupPosition = position)
    MusicRowGap(position.index, position.count)
}

/** A countdown in figures, or a few words when it's off. */
@Composable
internal fun PlatformSleepStatus(status: String, on: Boolean, modifier: Modifier) =
    AppText(status, modifier.padding(horizontal = Modemade.tokens.spacing.textInset), if (on) TextRole.Numeric else TextRole.Supporting, if (on) TextTone.Accent else TextTone.Secondary)
