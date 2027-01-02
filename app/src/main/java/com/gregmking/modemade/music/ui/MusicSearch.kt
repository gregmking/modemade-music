package com.gregmking.modemade.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.common.matchRanges
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.design.api.ArtworkShape
import com.gregmking.modemade.design.api.bleed
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.model.TagNormalizer
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicAlbumUi
import com.gregmking.modemade.music.presentation.MusicArtistUi
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicSearchUiState
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.pages.LocalMusicPages

/** Songs shown before the rest are asked for, so that artists and albums stay in sight. */
private const val FEW_SONGS = 4

/** The search over the whole library. Its results are what Back returns to from a page opened there. */
@Composable
internal fun MusicSearchPage(found: MusicSearchUiState, library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions, nav: MusicNavigation,
    position: () -> Long) {
    val search = nav.search
    val query = search.field.text.toString()
    AppSearchPage(
        search, stringResource(R.string.ui_music_search_hint), stringResource(R.string.ui_music_back), stringResource(R.string.ui_music_clear), onSearch = {},
        resultCount = found.takeIf { it.query == query.trim() && it.query.isNotEmpty() && !it.loading }?.count,
    ) {
        val keyboard = LocalSoftwareKeyboardController.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            var playerHeight by remember { mutableIntStateOf(0) }
            val above = LocalDockPadding.current
            // Beside a keyboard on a low screen the results come first.
            val player = Modemade.decisions.playerInSearch && maxHeight - above >= 240.dp
            CompositionLocalProvider(LocalDockPadding provides above + with(LocalDensity.current) { playerHeight.toDp() }) {
                MusicSearchResults(found, library, playback, actions, nav, query, hideKeyboard = { keyboard?.hide() })
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = above), horizontalAlignment = Alignment.CenterHorizontally) {
                AppMessageBar(stringResource(R.string.ui_music_close))
                if (player) Box(Modifier.onSizeChanged { playerHeight = it.height }.padding(horizontal = 14.dp).widthIn(max = 540.dp)) {
                    MusicMiniPlayer(library, playback, actions, nav, position)
                }
            }
        }
    }
}

/** What a search found. Songs lead: they're what people type. A skin shows the rest as faces and covers, or as lines. */
@Composable
internal fun MusicSearchResults(latest: MusicSearchUiState, library: MusicLibraryUiState, playback: PlaybackState, actions: MusicActions,
    nav: MusicNavigation, raw: String, hideKeyboard: () -> Unit) {
    val query = raw.trim()
    // The last results stay up until the next ones are ready, rather than flashing at each letter.
    val shown = remember { arrayOfNulls<MusicSearchUiState>(1) }
    if (query.isEmpty()) { shown[0] = null; return }
    val ready = latest.query == query && !latest.loading
    if (ready) shown[0] = latest
    val search = if (ready) latest else shown[0]?.takeUnless { it.isEmpty }
    if (search == null) {
        AppLoadingPage(stringResource(R.string.ui_music_search_loading))
        return
    }
    val pages = LocalMusicPages.current
    val gallery = Modemade.decisions.searchGallery
    val figures = Modemade.decisions.resultFigures
    val words = remember(search.query) { TagNormalizer.searchWords(search.query) }
    val genres = search.genres
    val playlists = search.playlists
    var all by rememberSaveable(search.query) { mutableStateOf(false) }
    val best = if (gallery) search.tracks.firstOrNull() else null
    val songs = search.tracks.drop(if (best == null) 0 else 1)
    val rows = SearchRows(library, playback, actions, nav, words, hideKeyboard)
    val page = Modemade.tokens.spacing.page
    MusicSwipeList(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = page, end = page, top = if (gallery) 16.dp else 0.dp,
        bottom = 24.dp + LocalDockPadding.current)) {
        if (best != null) item("best") { BestMatch(best, playback, actions, hideKeyboard) }
        if (songs.isNotEmpty()) {
            item("tracks-heading") { PlatformMusicSection(stringResource(R.string.ui_music_songs), songs.size) }
            songRows(if (all) songs else songs.take(FEW_SONGS), songs.size > FEW_SONGS && !all, rows)
            if (songs.size > FEW_SONGS && !all) item("tracks-all") {
                val name = pluralStringResource(R.plurals.ui_music_all_songs, songs.size, songs.size)
                val showAll = { hideKeyboard(); all = true }
                if (PlatformWays.moreIsButton) AppButton(name, showAll, Modifier.fillMaxWidth(), ButtonKind.Text)
                else AppListRow(name, trailing = { AppSymbol(UiSymbol.ChevronRight) }, groupPosition = GroupPosition(FEW_SONGS, FEW_SONGS + 1), onClick = showAll)
            }
        }
        if (search.artists.isNotEmpty()) {
            item("artists-heading") { PlatformMusicSection(stringResource(R.string.ui_music_artists), search.artists.size) }
            if (gallery) item("artists") {
                LazyRow(Modifier.bleed(page), contentPadding = PaddingValues(horizontal = page + 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(search.artists, key = { _, artist -> artist.id }) { i, artist ->
                        Portrait(artist, i, { hideKeyboard(); nav.groupMenu = artistGroup(artist, library, actions, pages.actions) }) { nav.open(MusicRoute.Artist, artist.id) }
                    }
                }
            } else itemsIndexed(search.artists, key = { _, x -> "search-artist-${x.id}" }) { i, artist ->
                AppListRow(artist.name, subtitle = pluralStringResource(R.plurals.ui_music_album_count, artist.albumCount, artist.albumCount),
                    artwork = if (figures) null else ({ MusicArtwork(artist.artworkPath, Modifier.fillMaxSize(), UiSymbol.Artists, artist.name) }), artworkSize = 48.dp,
                    artworkShape = ArtworkShape.Circle, titleMatchRanges = rows.matches(artist.name), trailingText = if (figures) artist.trackCount.toString() else null,
                    groupPosition = GroupPosition(i, search.artists.size), onClick = { nav.open(MusicRoute.Artist, artist.id) },
                    onLongClick = { hideKeyboard(); nav.groupMenu = artistGroup(artist, library, actions, pages.actions) })
                MusicRowGap(i, search.artists.size)
            }
        }
        if (search.albums.isNotEmpty()) {
            item("albums-heading") { PlatformMusicSection(stringResource(R.string.ui_music_albums), search.albums.size) }
            if (gallery) item("albums") {
                LazyRow(Modifier.bleed(page), contentPadding = PaddingValues(horizontal = page + 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(search.albums, key = MusicAlbumUi::id) { album ->
                        AppMediaTile(album.title, { MusicArtwork(album.artworkPath, Modifier.fillMaxSize(), title = album.title) }, { nav.open(MusicRoute.Album, album.id) },
                            Modifier.width(112.dp), subtitle = album.artist,
                            onLongClick = { hideKeyboard(); nav.groupMenu = albumGroup(album, library, actions, pages.actions, nav) })
                    }
                }
            } else itemsIndexed(search.albums, key = { _, x -> "search-album-${x.id}" }) { i, album ->
                AppListRow(album.title, subtitle = if (figures) album.artist else albumLine(album), titleMatchRanges = rows.matches(album.title), subtitleMatchRanges = rows.matches(album.artist),
                    artwork = { MusicArtwork(album.artworkPath, Modifier.fillMaxSize(), title = album.title) }, artworkSize = 48.dp, trailingText = if (figures) album.trackCount.toString() else null,
                    groupPosition = GroupPosition(i, search.albums.size), onClick = { nav.open(MusicRoute.Album, album.id) },
                    onLongClick = { hideKeyboard(); nav.groupMenu = albumGroup(album, library, actions, pages.actions, nav) })
                MusicRowGap(i, search.albums.size)
            }
        }
        if (genres.isNotEmpty()) {
            item("genre-heading") { PlatformMusicSection(stringResource(R.string.ui_genres), genres.size) }
            itemsIndexed(genres, key = { _, genre -> "search-genre-${genre.id}" }) { i, genre ->
                AppListRow(genre.name, titleMatchRanges = rows.matches(genre.name), artwork = { MusicArtwork(genre.artworkPath, Modifier.fillMaxSize(), UiSymbol.Equalizer, genre.name) },
                    artworkSize = 48.dp, groupPosition = GroupPosition(i, genres.size), onClick = { nav.open(MusicRoute.Genre, genre.id) })
                MusicRowGap(i, genres.size)
            }
        }
        if (playlists.isNotEmpty()) {
            item("playlist-heading") { PlatformMusicSection(stringResource(R.string.ui_your_playlists), playlists.size) }
            itemsIndexed(playlists, key = { _, list -> "search-playlist-${list.id}" }) { i, list ->
                AppListRow(list.name, titleMatchRanges = rows.matches(list.name), artwork = { MusicArtwork(list.artworkPath, Modifier.fillMaxSize(), UiSymbol.Playlists, list.name) },
                    artworkSize = 48.dp, groupPosition = GroupPosition(i, playlists.size), onClick = { nav.open(MusicRoute.Playlist, list.id) })
                MusicRowGap(i, playlists.size)
            }
        }
        if (search.isEmpty || !gallery && search.count == 0) item("empty") { AppStatus(StatusKind.Empty, stringResource(R.string.ui_music_no_results)) }
    }
}

private class SearchRows(val library: MusicLibraryUiState, val playback: PlaybackState, val actions: MusicActions, val nav: MusicNavigation,
    val words: List<String>, val hideKeyboard: () -> Unit) {
    @Composable fun matches(text: String) = remember(text, words) { matchRanges(text, words) }
}

private fun LazyListScope.songRows(tracks: List<MusicTrackUi>, more: Boolean, rows: SearchRows) {
    val count = tracks.size + if (more) 1 else 0
    itemsIndexed(tracks, key = { _, x -> "search-track-${x.id}" }) { i, t ->
        val playback = rows.playback
        val actions = rows.actions
        val liked = t.id in rows.library.likedIds
        val current = playback.current?.id == t.id
        // Without the length at its end there's room for the album.
        val detail = if (PlatformWays.lengthsInLists) t.artist else stringResource(R.string.ui_music_two_parts, t.artist, t.album)
        AppListRow(t.title, subtitle = detail, titleMatchRanges = rows.matches(t.title), subtitleMatchRanges = rows.matches(detail),
            artwork = { MusicArtwork(t.artworkPath, Modifier.fillMaxSize(), title = t.album) }, artworkSize = 48.dp,
            trailingText = if (PlatformWays.lengthsInLists) t.lengthLabel() else null, stateDescription = songState(t, rows.library, playback),
            groupPosition = GroupPosition(i, count), current = current, liked = liked,
            playing = current && playback.playing, interactionKey = t.id,
            onClick = if (playback.connected) ({ rows.hideKeyboard(); actions.playTrack(t.id, t.albumId) }) else null,
            onLongClick = { rows.hideKeyboard(); rows.nav.trackMenu = TrackMenuRequest(t.id) { actions.playTrack(t.id, t.albumId) } },
            swipeStart = LabeledAction(stringResource(if (liked) R.string.ui_music_unlike else R.string.ui_music_like),
                { actions.setLiked(t.id, !liked) }, icon = { AppSymbol(if (liked) UiSymbol.Like else UiSymbol.LikeFilled) }),
            swipeEnd = if (playback.connected && !playback.externalPlaying)
                LabeledAction(stringResource(R.string.ui_music_queue_add), { actions.enqueue(t.id, false) }, icon = { AppSymbol(UiSymbol.Queue) }) else null)
        MusicRowGap(i, count)
    }
}

/** The song most likely meant, in the colors of its cover, one tap from playing. */
@Composable
private fun BestMatch(track: MusicTrackUi, playback: PlaybackState, actions: MusicActions, hideKeyboard: () -> Unit) {
    val current = playback.current?.id == track.id
    val playing = current && playback.showPause
    val play = { hideKeyboard(); if (current) actions.togglePlaying() else actions.playTrack(track.id, track.albumId) }
    AppArtworkTheme(track.seedArgb?.let { Color(it) }) {
        val type = Modemade.tokens.typography
        AppSurface(Modifier.fillMaxWidth().padding(horizontal = 4.dp).clip(RoundedCornerShape(32.dp)).clickable(playback.connected, role = Role.Button, onClick = play), SurfaceTone.Selected) {
            Row(Modifier.heightIn(min = 156.dp)) {
                MusicArtwork(track.largeArtworkPath ?: track.artworkPath, Modifier.size(156.dp).clip(RoundedCornerShape(32.dp)), title = track.album)
                Column(Modifier.weight(1f).heightIn(min = 156.dp).padding(16.dp), Arrangement.SpaceBetween) {
                    Column {
                        AppStyledText(track.title, type.headline.copy(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight(740)), maxLines = 2)
                        AppStyledText(track.artist, type.body.copy(fontSize = 15.sp, lineHeight = 22.sp), maxLines = 1)
                    }
                    AppPlayButton(playing, stringResource(if (playing) R.string.ui_music_pause else R.string.ui_music_play), play,
                        Modifier.align(Alignment.End).size(56.dp, 48.dp), playback.connected, 24.dp)
                }
            }
        }
    }
}

@Composable
private fun Portrait(artist: MusicArtistUi, index: Int, onLongClick: () -> Unit, onClick: () -> Unit) =
    Column(Modifier.width(110.dp).clip(RoundedCornerShape(24.dp)).combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
        .padding(vertical = 4.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MusicArtwork(artist.artworkPath, Modifier.size(98.dp).clip(appPortraitShape(index)), UiSymbol.Artists, artist.name)
        AppStyledText(artist.name, Modemade.tokens.typography.label.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight(650)), Modifier.fillMaxWidth(), maxLines = 1, align = TextAlign.Center)
    }
