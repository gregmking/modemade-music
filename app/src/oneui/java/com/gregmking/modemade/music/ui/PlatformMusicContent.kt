package com.gregmking.modemade.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppActionPair
import com.gregmking.modemade.design.api.AppBusyMark
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppEmptyPage
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppPageIntro
import com.gregmking.modemade.design.api.AppPanel
import com.gregmking.modemade.design.api.AppSection
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppToggle
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.EmptyScene
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.bleed
import com.gregmking.modemade.design.oneui.OneUiMenu
import com.gregmking.modemade.design.oneui.OneUiMenuItem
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

/** A tab says its name at the top already, so its page starts with the order and shuffle. Other pages have their name large in the middle. */
@Composable
internal fun PlatformMusicHeading(title: String, count: String?, shuffle: LabeledAction? = null, sort: MusicSortMenu? = null) {
    val scan = if (shuffle != null) scanLine() else null
    val inset = Modemade.tokens.spacing.textInset
    Column(Modifier.fillMaxWidth().padding(horizontal = inset)) {
        if (LocalMusicPageBar.current != null) {
            PageName(title)
            count?.let { AppText(it, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 16.dp), TextRole.Supporting, TextTone.Secondary) }
        }
        // How far a scan is stands in the same line, so nothing under it moves.
        if (sort != null || shuffle != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (sort != null && sort.labels.isNotEmpty()) Order(sort)
            Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
                if (scan != null) {
                    AppBusyMark(progress = scan.progress, size = 18.dp)
                    AppText(scan.label, Modifier.weight(1f, fill = false), TextRole.Supporting, TextTone.Secondary, maxLines = 1)
                }
            }
            if (shuffle != null) MusicIconButton(UiSymbol.Shuffle, shuffle.label, shuffle.enabled, onClick = shuffle.onClick)
        }
    }
}

@Composable
private fun ColumnScope.PageName(title: String) = AppStyledText(title, Modemade.tokens.typography.hero,
    Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp, bottom = 16.dp).namesPage(title).semantics { heading() }, align = TextAlign.Center)

@Composable
private fun Order(sort: MusicSortMenu) = Box {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(if (sort.grid != null) R.string.ui_music_sort_and_view else R.string.ui_music_sort)
    Row(Modifier.clip(CircleShape).clickable(onClickLabel = label, role = Role.Button) { open = true }.heightIn(min = 48.dp).padding(end = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        AppSymbol(UiSymbol.Sort, modifier = Modifier.size(18.dp), tint = Modemade.tokens.colors.secondaryText)
        AppText(sort.labels.getOrNull(sort.selected).orEmpty(), role = TextRole.Supporting, tone = TextTone.Secondary)
    }
    if (open) {
        fun pick(action: () -> Unit): () -> Unit = { open = false; action() }
        OneUiMenu(listOf(
            sort.labels.mapIndexed { i, name -> OneUiMenuItem(name, pick { sort.onSelect(i) }, sort.selected == i) },
            sort.grid?.let { grid -> listOf(OneUiMenuItem(stringResource(R.string.ui_music_grid), pick { sort.onGrid(true) }, grid),
                OneUiMenuItem(stringResource(R.string.ui_music_list), pick { sort.onGrid(false) }, !grid)) }.orEmpty(),
        ), { open = false }, Alignment.TopStart)
    }
}

/** The settings are behind the sign for more, as in Samsung's apps. */
@Composable
internal fun PlatformMusicActions(openSettings: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    MusicIconButton(UiSymbol.More, stringResource(R.string.ui_more_options)) { open = true }
    if (open) OneUiMenu(listOf(listOf(OneUiMenuItem(stringResource(R.string.ui_settings), { open = false; openSettings() }))), { open = false })
}

/** What is said under an album's cover. */
@Composable
internal fun PlatformAlbumLine(album: MusicAlbumUi): String = albumLine(album)

/** The lists the app keeps have a color of their own, and not a cover. */
@Composable
internal fun PlatformSmartCover(list: SmartList?, artwork: String?, symbol: UiSymbol) = Box(Modifier.fillMaxSize().background(when (list) {
    SmartList.Liked -> Color(0xFFC8385A)
    SmartList.RecentlyAdded -> Color(0xFF2F63D8)
    else -> Color(0xFF5B4BC4)
}), Alignment.Center) { AppSymbol(symbol, modifier = Modifier.size(24.dp), tint = Color.White) }

/** Under a line, straight on the page. */
@Composable
internal fun PlatformMusicBrowse(rows: List<BrowseRow>) = Column(Modifier.padding(vertical = 8.dp)) {
    Box(Modifier.padding(horizontal = Modemade.tokens.spacing.textInset, vertical = 8.dp).fillMaxWidth().height(1.dp).background(Modemade.tokens.colors.line))
    for (row in rows) AppListRow(row.title, subtitle = row.detail, artwork = { Box(Modifier.fillMaxSize(), Alignment.Center) { AppSymbol(row.symbol) } }, artworkSize = 28.dp, onClick = row.onClick)
}

@Composable
internal fun PlatformPlaylistsHeading(create: LabeledAction, import: LabeledAction) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    AppSection(stringResource(R.string.ui_your_playlists), Modifier.weight(1f))
    Box {
        var open by remember { mutableStateOf(false) }
        MusicIconButton(UiSymbol.Add, stringResource(R.string.ui_add_playlist)) { open = true }
        if (open) OneUiMenu(listOf(listOf(create, import).map { OneUiMenuItem(it.label, { open = false; it.onClick() }, enabled = it.enabled) }), { open = false })
    }
}

/** More is in the bar at the top. A playlist with songs has its button under play and shuffle. */
@Composable
internal fun PlatformPlaylistTools(add: LabeledAction?, @Suppress("UNUSED_PARAMETER") more: (() -> Unit)?, empty: Boolean) {
    val plus = add?.copy(icon = { AppSymbol(UiSymbol.Add) })
    if (empty) AppStatus(StatusKind.Empty, stringResource(R.string.ui_empty_playlist), Modifier.padding(top = 148.dp), action = plus)
    else if (add != null) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), Alignment.Center) { AppButton(add.label, add.onClick, kind = ButtonKind.Text, enabled = add.enabled) }
}

/** Over the player a menu, without what the player has buttons for where there's room for them. Elsewhere a panel low on the screen. */
@Composable
internal fun PlatformSongMenu(title: String, tools: List<SongTool>, overPlayer: Boolean, close: () -> Unit) {
    if (!overPlayer) return MusicSongPanel(title, tools, close)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val buttons = roomyPlayer(maxWidth, maxHeight, LocalDensity.current.fontScale)
        Box(Modifier.align(Alignment.TopEnd).safeDrawingPadding()) {
            OneUiMenu(listOf(tools.filter { !it.inPlayer || !buttons }.map { OneUiMenuItem(it.label, it.onClick, removes = it.removes, enabled = it.enabled, detail = it.detail) }), close)
        }
    }
}

@Composable
internal fun PlatformMusicSection(title: String, @Suppress("UNUSED_PARAMETER") count: Int? = null) = AppSection(title, Modifier.padding(top = 12.dp, bottom = 8.dp))

/** The top of the page has said it. */
@Composable
internal fun PlatformMusicListFoot(@Suppress("UNUSED_PARAMETER") count: Int, @Suppress("UNUSED_PARAMETER") durationMs: Long) = Unit

/** A few words on the page itself, under a title or a list. */
@Composable
internal fun PlatformMusicNote(text: String, modifier: Modifier = Modifier) = AppPageIntro(text, modifier)

/** The cover stands at the top of the page, and the page stays plain. */
@Composable
internal fun PlatformMusicPageBackdrop(@Suppress("UNUSED_PARAMETER") artwork: String?, @Suppress("UNUSED_PARAMETER") scroll: () -> Int?) = Unit

@Composable
internal fun PlatformMusicDetailHero(hero: MusicHero, play: LabeledAction, shuffle: LabeledAction) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.textInset).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (hero.count == 0) return@Column PageName(hero.title)
        MusicArtwork(hero.artwork, Modifier.padding(bottom = 18.dp).size(212.dp).clip(if (hero.artist) CircleShape else RoundedCornerShape(24.dp)),
            if (hero.artist) UiSymbol.Artists else UiSymbol.Albums, hero.title)
        AppStyledText(hero.title, Modemade.tokens.typography.display, Modifier.namesPage(hero.title).semantics { heading() }, align = TextAlign.Center)
        hero.byline?.let {
            AppText(it, (if (hero.onByline != null) Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = hero.onByline) else Modifier)
                .padding(horizontal = 12.dp, vertical = 4.dp), TextRole.RowTitle)
        }
        AppText(listOfNotNull(hero.year?.takeIf { it > 0 }?.toString(), pluralStringResource(R.plurals.ui_music_song_count, hero.count, hero.count),
            if (hero.durationMs > 0L) durationWords(hero.durationMs) else null).joinToString(" · "), role = TextRole.Supporting, tone = TextTone.Secondary)
        AppActionPair(play, shuffle, Modifier.padding(top = 16.dp))
    }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    AppPanel(close, stringResource(R.string.ui_music_close), 540.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp)) {
            AppText(title, Modifier.padding(horizontal = 12.dp).semantics { heading() }, TextRole.Headline)
            body()
        }
    }
}

/** The tab has said which page this is. */
@Composable
internal fun PlatformMusicEmpty(@Suppress("UNUSED_PARAMETER") page: String, title: String, detail: String, action: LabeledAction) =
    AppEmptyPage(title, detail, action, EmptyScene.Library, Modifier.bleed(Modemade.tokens.spacing.page))

internal val PlatformFolderSide = 12.dp

internal val PlatformWays = MusicWays(lengthsInLists = false, letterHeadings = false, rowCover = 48.dp, leadsOn = false, themeHeading = false, queueInMini = true, moreInBar = true, moreIsButton = true)

@Composable
internal fun PlatformFolderIntro(title: String, intro: String) = Column(Modifier.fillMaxWidth().padding(horizontal = Modemade.tokens.spacing.textInset).padding(bottom = 20.dp)) {
    PageName(title)
    AppPageIntro(intro)
}

@Composable
internal fun PlatformFolderRow(position: GroupPosition, label: String, on: Boolean, set: (Boolean) -> Unit, detail: String) =
    AppToggle(label, on, set, detail = detail, groupPosition = position)

@Composable
internal fun PlatformSleepStatus(status: String, on: Boolean, modifier: Modifier) =
    AppText(status, modifier.padding(horizontal = Modemade.tokens.spacing.textInset), TextRole.Supporting, if (on) TextTone.Accent else TextTone.Secondary)
