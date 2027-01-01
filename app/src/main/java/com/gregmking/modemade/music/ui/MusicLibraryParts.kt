package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppListGroup
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.ButtonKind
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.StripCover
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicAlbumUi
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicTrackMetadata
import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.ui.pages.LocalMusicPages
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/** What the top of a page about some music has to say. The skin chooses which of it to say, and how. */
internal class MusicHero(
    val title: String,
    /** Whose music it is, or how many albums. */
    val byline: String?,
    val artwork: String?,
    val count: Int,
    val durationMs: Long,
    val year: Int? = null,
    val quality: String? = null,
    val artist: Boolean = false,
    val onByline: (() -> Unit)? = null,
)

/** The orders a list can be in, and whether it shows covers or rows. [line] says the current order in words. */
internal class MusicSortMenu(
    val labels: List<String>, val selected: Int, val onSelect: (Int) -> Unit, val line: String,
    val grid: Boolean? = null, val onGrid: (Boolean) -> Unit = {},
)

/** Who an album is by, and how many songs of it there are. */
@Composable
internal fun albumLine(album: MusicAlbumUi): String =
    stringResource(R.string.ui_music_two_parts, album.artist, pluralStringResource(R.plurals.ui_music_song_count, album.trackCount, album.trackCount))

/** One way into the library from its tab. */
internal class BrowseRow(val title: String, val symbol: UiSymbol, val onClick: () -> Unit, val detail: String? = null)

/** The ways into the library under a heading, as rows that lead on. */
@Composable
internal fun MusicBrowseGroup(rows: List<BrowseRow>) {
    PlatformMusicSection(stringResource(R.string.ui_browse))
    AppListGroup {
        rows.forEachIndexed { i, row ->
            AppListRow(row.title, subtitle = row.detail, leading = { AppSymbol(row.symbol) }, trailing = { AppSymbol(UiSymbol.ChevronRight) },
                groupPosition = GroupPosition(i, rows.size), onClick = row.onClick)
        }
    }
}

/** The heading over someone's own playlists, with buttons for more of them under it. */
@Composable
internal fun MusicPlaylistsHeading(create: LabeledAction, import: LabeledAction) {
    PlatformMusicSection(stringResource(R.string.ui_your_playlists))
    FlowRow(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppButton(create.label, create.onClick, kind = ButtonKind.Secondary)
        AppButton(import.label, import.onClick, enabled = import.enabled, kind = ButtonKind.Text)
    }
}

/** What can be done with a playlist, in a row under its name, and that it is empty. */
@Composable
internal fun MusicPlaylistTools(add: LabeledAction?, more: (() -> Unit)?, empty: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (add != null) AppButton(add.label, add.onClick, kind = ButtonKind.Secondary, enabled = add.enabled)
        Spacer(Modifier.weight(1f))
        if (more != null) MusicIconButton(UiSymbol.More, stringResource(R.string.ui_more_options), onClick = more)
    }
    if (empty) AppStatus(StatusKind.Empty, stringResource(R.string.ui_empty_playlist))
}

/** The space the skin leaves between rows of a group. */
@Composable
internal fun MusicRowGap(index: Int, count: Int) {
    if (index < count - 1) Spacer(Modifier.height(Modemade.tokens.spacing.groupGap))
}

/** "FLAC 24/96", when every song could be asked, going by the first one. */
@Composable
internal fun albumQuality(tracks: List<MusicTrackUi>): String? {
    val pages = LocalMusicPages.current
    val first = tracks.firstOrNull()?.id
    val metadata by produceState<MusicTrackMetadata?>(null, first, pages.actions) {
        value = first?.let { pages.actions.metadata(it) }
    }
    val info = metadata?.takeIf { it.track.id == first } ?: return null
    return listOfNotNull(audioFormatName(info.mime, info.fileName, info.bitsPerSample), audioQuality(info.bitsPerSample, info.sampleRateHz, info.bitrate))
        .joinToString(" ").ifBlank { null }
}

/** "39 minutes", or "1 hour 12 minutes". */
@Composable
internal fun durationWords(durationMs: Long): String {
    val minutes = (durationMs / 60_000).toInt().coerceAtLeast(1)
    val hours = minutes / 60
    val rest = minutes % 60
    val restWords = pluralStringResource(R.plurals.ui_music_minutes, rest, rest)
    if (hours == 0) return restWords
    val hourWords = pluralStringResource(R.plurals.ui_music_hours, hours, hours)
    return if (rest == 0) hourWords else stringResource(R.string.ui_music_hours_and, hourWords, restWords)
}

/** The albums played last, for the strip at the top of the library. */
@Composable
internal fun recentCovers(library: MusicLibraryUiState, nav: MusicNavigation): List<StripCover> =
    library.recentAlbums.map { (album, playedAt) ->
        StripCover("recent-${album.id}", album.title, playedWhen(playedAt), { nav.pick(MusicRoute.Album, album.id) }) {
            MusicArtwork(album.largeArtworkPath ?: album.artworkPath, Modifier.fillMaxSize(), title = album.title)
        }
    }

@Composable
private fun playedWhen(playedAt: Long): String = when (val when_ = listenedWhen(playedAt, System.currentTimeMillis(), ZoneId.systemDefault())) {
    ListenedWhen.Today -> stringResource(R.string.ui_music_played_today)
    ListenedWhen.LastNight -> stringResource(R.string.ui_music_played_last_night)
    ListenedWhen.Yesterday -> stringResource(R.string.ui_music_played_yesterday)
    is ListenedWhen.Weekday -> stringResource(R.string.ui_music_played_on, when_.day.getDisplayName(TextStyle.FULL, LocalResources.current.configuration.locales[0]))
    ListenedWhen.Earlier -> stringResource(R.string.ui_music_played_earlier)
}

internal sealed interface ListenedWhen {
    data object Today : ListenedWhen
    data object LastNight : ListenedWhen
    data object Yesterday : ListenedWhen
    data class Weekday(val day: java.time.DayOfWeek) : ListenedWhen
    data object Earlier : ListenedWhen
}

/** How someone would put it: an evening goes on until four in the morning. */
internal fun listenedWhen(playedAt: Long, now: Long, zone: ZoneId): ListenedWhen {
    val played = LocalDateTime.ofInstant(Instant.ofEpochMilli(playedAt), zone)
    val current = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
    val today = current.toLocalDate()
    val evening = today.minusDays(1).atTime(LocalTime.of(18, 0))
    val days = ChronoUnit.DAYS.between(played.toLocalDate(), today)
    return when {
        current.hour >= 4 && !played.isBefore(evening) && played.isBefore(today.atTime(4, 0)) -> ListenedWhen.LastNight
        days <= 0L -> ListenedWhen.Today
        days == 1L -> ListenedWhen.Yesterday
        days < 7L -> ListenedWhen.Weekday(played.dayOfWeek)
        else -> ListenedWhen.Earlier
    }
}

/** What a screen reader adds to a song's row: whether it is the one playing, and whether it is liked. */
@Composable
internal fun songState(track: MusicTrackUi, library: MusicLibraryUiState, playback: PlaybackState): String? = listOfNotNull(
    if (playback.current?.id != track.id) null
    else stringResource(if (playback.buffering) R.string.ui_music_buffering else if (playback.playing) R.string.ui_music_playing else R.string.ui_music_paused),
    if (track.id in library.likedIds) stringResource(R.string.ui_music_liked) else null,
).joinToString(", ").ifBlank { null }

/** A song's length for its row, or null if the file doesn't say. */
internal fun MusicTrackUi.lengthLabel(): String? = if (durationMs > 0L) mediaTime(durationMs) else null
