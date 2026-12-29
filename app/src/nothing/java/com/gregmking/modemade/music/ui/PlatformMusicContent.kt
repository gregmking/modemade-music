package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicSearchUiState

@Composable
internal fun PlatformMusicContent(library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation, playbackPosition: () -> Long, searchState: MusicSearchUiState) {
    MusicLibraryScaffold(library, playback, actions, nav, splitDetails = true, playbackPosition = playbackPosition, searchState = searchState)
}

/** The page's name and how much there is, both large. Sorting and shuffling are lines of text under them. */
@Composable
internal fun PlatformMusicHeading(title: String, count: String?, number: Int? = null, shuffle: LabeledAction? = null, sort: MusicSortMenu? = null) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    val large = LocalDensity.current.fontScale >= 1.3f
    // A short name gets the whole size. One that wouldn't fit beside its number gets less.
    val size = if (title.length <= 9 && !large) 64 else if (title.length <= 16) 46 else 34
    var choosing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = if (shuffle != null) 24.dp else 4.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(12.dp)) {
            AppStyledText(title, type.hero.copy(fontSize = size.sp, lineHeight = (size + 6).sp, letterSpacing = (-size * 0.025f).sp), Modifier.weight(1f).alignByBaseline())
            if (number != null) AppStyledText(number.toString(), type.readout.copy(fontSize = (size - 8).sp, lineHeight = (size + 6).sp, letterSpacing = (-(size - 8) * 0.071f).sp),
                Modifier.alignByBaseline().semantics { count?.let { contentDescription = it } }, maxLines = 1)
        }
        if (number == null) count?.let { AppStyledText(it, type.numeric, color = colors.secondaryText) }
        if (sort != null && sort.labels.isNotEmpty()) Row(Modifier.heightIn(min = 48.dp).clickable(onClickLabel = stringResource(R.string.ui_music_sort), role = Role.Button) { choosing = true },
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            AppStyledText(sort.line, type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = colors.secondaryText)
            AppSymbol(UiSymbol.Down, modifier = Modifier.size(18.dp), tint = colors.secondaryText)
        }
        if (shuffle != null) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).drawBehind { drawLine(colors.onPage, Offset.Zero, Offset(this.size.width, 0f), 1.dp.toPx()) }
            .clickable(shuffle.enabled, role = Role.Button, onClick = shuffle.onClick), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            AppStyledText(stringResource(R.string.ui_music_shuffle_what, count.orEmpty()), type.body.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                color = if (shuffle.enabled) colors.onPage else colors.secondaryText)
            AppSymbol(UiSymbol.Shuffle, modifier = Modifier.size(22.dp), tint = if (shuffle.enabled) colors.onPage else colors.secondaryText)
        }
    }
    if (choosing && sort != null) PlatformMusicPanel(stringResource(if (sort.grid != null) R.string.ui_music_sort_and_view else R.string.ui_music_sort), { choosing = false }) {
        sort.labels.forEachIndexed { i, label ->
            AppListRow(label, selected = sort.selected == i, groupPosition = GroupPosition(i, sort.labels.size), onClick = { sort.onSelect(i); choosing = false })
        }
        sort.grid?.let { grid ->
            AppChoice(listOf(Choice(stringResource(R.string.ui_music_grid)), Choice(stringResource(R.string.ui_music_list))), if (grid) 0 else 1,
                { sort.onGrid(it == 0); choosing = false }, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }
}

/** With a count, a strong line, the name and the number. The rows under it start with a thin one. */
@Composable
internal fun PlatformMusicSection(title: String, count: Int? = null) {
    val type = Modemade.tokens.typography
    val ink = Modemade.tokens.colors.onPage
    val name = type.label.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    if (count == null) AppStyledText(title, name, Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() })
    else Row(Modifier.fillMaxWidth().padding(top = 14.dp).drawBehind { drawLine(ink, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(vertical = 8.dp)
        .semantics(mergeDescendants = true) { heading() }, Arrangement.SpaceBetween) {
        AppStyledText(title, name)
        AppStyledText(count.toString(), type.numeric)
    }
}

/** What the list adds up to. */
@Composable
internal fun PlatformMusicListFoot(count: Int, durationMs: Long) {
    val ink = Modemade.tokens.colors.onPage
    Row(Modifier.fillMaxWidth().drawBehind { drawLine(ink, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(top = 10.dp), Arrangement.SpaceBetween) {
        AppStyledText(pluralStringResource(R.plurals.ui_music_track_count, count, count), Modemade.tokens.typography.numeric)
        AppStyledText(mediaTime(durationMs), Modemade.tokens.typography.numeric)
    }
}

/** Paper stays paper. */
@Composable
internal fun PlatformMusicPageBackdrop(artwork: String?, scroll: () -> Int?) = Unit

@Composable
internal fun PlatformMusicDetailHero(hero: MusicHero, play: LabeledAction, shuffle: LabeledAction) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val shape = Modemade.tokens.shapes.artwork
            val cover: @Composable () -> Unit = {
                MusicArtwork(hero.artwork, Modifier.size(104.dp).then(if (hero.coverKey != null) Modifier.pageCover(hero.coverKey, shape) else Modifier).clip(shape),
                    if (hero.artist) UiSymbol.Artists else UiSymbol.Albums, hero.title)
            }
            val info: @Composable () -> Unit = {
                Column {
                    val size = if (hero.title.length <= 11) 46 else if (hero.title.length <= 24) 34 else 27
                    AppStyledText(hero.title, type.hero.copy(fontSize = size.sp, lineHeight = (size + 4).sp, letterSpacing = (-size * 0.022f).sp),
                        Modifier.offset(y = (-4).dp).semantics { heading() })
                    hero.byline?.let {
                        AppStyledText(it, type.body.copy(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
                            if (hero.onByline != null) Modifier.clickable(role = Role.Button, onClick = hero.onByline) else Modifier)
                    }
                    val facts = listOfNotNull(hero.year?.takeIf { it > 0 }?.toString(), hero.quality).joinToString(" ")
                        .ifEmpty { pluralStringResource(R.plurals.ui_music_track_count, hero.count, hero.count) }
                    AppStyledText(facts, type.numeric, color = colors.secondaryText)
                }
            }
            if (maxWidth < 310.dp || LocalDensity.current.fontScale >= 1.4f) Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { cover(); info() }
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) { cover(); Box(Modifier.weight(1f)) { info() } }
        }
        AppActionPair(play, shuffle)
    }
}

@Composable
internal fun PlatformMusicPanel(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    AppPanel(close, stringResource(R.string.ui_music_close), 540.dp) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppText(title, Modifier.weight(1f).semantics { heading() }, TextRole.Headline)
                MusicIconButton(UiSymbol.Close, stringResource(R.string.ui_music_close), onClick = close)
            }
            body()
        }
    }
}

@Composable
internal fun PlatformMusicEmpty(page: String, title: String, detail: String, action: LabeledAction) = Column(Modifier.padding(top = 20.dp)) {
    PlatformMusicHeading(page, null, 0)
    AppEmptyPage(title, detail, action, Modifier.bleed(Modemade.tokens.spacing.page), scene = EmptyScene.Library)
}
