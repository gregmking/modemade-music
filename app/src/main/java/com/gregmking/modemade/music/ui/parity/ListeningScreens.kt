package com.gregmking.modemade.music.ui.parity

import java.time.temporal.WeekFields
import java.time.LocalTime
import android.text.format.DateFormat
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.ListeningSummary
import com.gregmking.modemade.music.library.StatsPeriod
import com.gregmking.modemade.music.library.playedMinutes
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicStatisticsUiState
import com.gregmking.modemade.music.ui.*
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun MusicStatisticsScreen(
    state: MusicStatisticsUiState, library: MusicLibraryUiState, playback: PlaybackState,
    basic: MusicActions, actions: MusicParityActions,
    openAlbum: (Long)->Unit, openArtist: (Long)->Unit, openRecap: (Int)->Unit,
) {
    val summary = state.summary
    val bySong = remember(library.tracks) { library.tracks.associateBy { it.id } }
    val artistIds = remember(library.artists) { library.artists.mapTo(HashSet()) { it.id } }
    val albumIds = remember(library.albums) { library.albums.mapTo(HashSet()) { it.id } }
    LazyColumn(Modifier.fillMaxSize(),contentPadding = musicPagePadding()) {
        item("header") {
            PlatformMusicHeading(stringResource(R.string.ui_parity_listening),null)
            AppChoice(listOf(R.string.ui_parity_week,R.string.ui_parity_month,R.string.ui_parity_year,R.string.ui_parity_all_time).map { Choice(stringResource(it)) },
                state.period.ordinal,{ actions.selectStatsPeriod(StatsPeriod.entries[it]) })
        }
        // A finished year is news; otherwise the figures asked for come first.
        val ready = state.recapReadyYear != null
        if (state.years.isNotEmpty() && ready) item("recap") { RecapLinks(state,openRecap) }
        when {
            summary == null -> item("loading") { AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_loading)) }
            summary.isEmpty -> item("empty") { AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_no_listening),
                detail = stringResource(R.string.ui_parity_listening_private)) }
            else -> {
                item("totals") {
                    // Right under the time ranges the totals need no heading; under a Recap they do.
                    if (state.years.isNotEmpty() && ready) PlatformMusicSection(stringResource(R.string.ui_parity_totals))
                    else Spacer(Modifier.height(16.dp))
                    ListeningTotals(summary)
                }
                if (state.years.isNotEmpty() && !ready) item("recap") { RecapLinks(state,openRecap) }
                if (summary.topSongs.isNotEmpty()) {
                    item("songs-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_top_songs)) }
                    itemsIndexed(summary.topSongs,key = { i,song -> "top-song-${song.songId}-$i" }) { i,song ->
                        val track = bySong[song.songId]
                        AppListRow(stringResource(R.string.ui_parity_ranked_name,i+1,song.title),subtitle = listOfNotNull(song.artist,pluralStringResource(R.plurals.ui_parity_play_count,song.plays,song.plays)).joinToString(" · "), artwork = { MusicArtwork(track?.artworkPath,Modifier.fillMaxSize(),title = track?.album ?: song.title) },
                            trailingText = stringResource(R.string.ui_parity_minutes_short,playedMinutes(song.ms)),
                            groupPosition = GroupPosition(i,summary.topSongs.size),
                            onClick = if (track != null && playback.connected) ({ basic.playTrack(track.id,track.albumId) }) else null)
                        MusicRowGap(i,summary.topSongs.size)
                    }
                }
                if (summary.topArtists.isNotEmpty()) {
                    item("artists-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_top_artists)) }
                    itemsIndexed(summary.topArtists,key = { i,artist -> "top-artist-$i-${artist.name}" }) { i,artist ->
                        val art = remember(artist.artKey) { actions.statsArtworkPath(artist.artKey) }
                        AppListRow(stringResource(R.string.ui_parity_ranked_name,i+1,artist.name),subtitle=pluralStringResource(R.plurals.ui_parity_play_count,artist.plays,artist.plays),artwork = { MusicArtwork(art,Modifier.fillMaxSize(),UiSymbol.Artists) },
                            artworkShape = ArtworkShape.Circle,trailingText = stringResource(R.string.ui_parity_minutes_short,playedMinutes(artist.ms)),
                            groupPosition = GroupPosition(i,summary.topArtists.size),
                            onClick = artist.artistId?.takeIf { it in artistIds }?.let { id -> { openArtist(id) } })
                        MusicRowGap(i,summary.topArtists.size)
                    }
                }
                if (summary.topAlbums.isNotEmpty()) {
                    item("albums-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_top_albums)) }
                    itemsIndexed(summary.topAlbums,key = { i,album -> "top-album-$i-${album.title}" }) { i,album ->
                        val art = remember(album.artKey) { actions.statsArtworkPath(album.artKey) }
                        AppListRow(stringResource(R.string.ui_parity_ranked_name,i+1,album.title),subtitle=listOfNotNull(album.artist,pluralStringResource(R.plurals.ui_parity_play_count,album.plays,album.plays)).joinToString(" · "),artwork = { MusicArtwork(art,Modifier.fillMaxSize(),title = album.title) },
                            trailingText = stringResource(R.string.ui_parity_minutes_short,playedMinutes(album.ms)),
                            groupPosition = GroupPosition(i,summary.topAlbums.size),
                            onClick = album.albumId?.takeIf { it in albumIds }?.let { id -> { openAlbum(id) } })
                        MusicRowGap(i,summary.topAlbums.size)
                    }
                }
                item("patterns") { ListeningPatterns(summary, newArtists = state.period != StatsPeriod.AllTime) }
            }
        }
        item("privacy") {
            AppText(stringResource(R.string.ui_parity_listening_private),Modifier.padding(vertical = 16.dp),TextRole.Caption,TextTone.Secondary)
        }
    }
}

@Composable
private fun RecapLinks(state: MusicStatisticsUiState, openRecap: (Int)->Unit) {
    PlatformMusicSection(stringResource(R.string.ui_parity_recap))
    AppListGroup {
        state.years.forEachIndexed { i,year ->
            AppListRow(stringResource(R.string.ui_parity_recap_year,year),
                subtitle = if (year == state.recapReadyYear) stringResource(R.string.ui_parity_recap_ready,year) else null,
                leading = { AppSymbol(UiSymbol.History) },trailing = { AppSymbol(UiSymbol.ChevronRight) },
                groupPosition = GroupPosition(i,state.years.size),onClick = { openRecap(year) })
        }
    }
}

@Composable
private fun ListeningTotals(summary: ListeningSummary) {
    val format = remember { NumberFormat.getIntegerInstance() }
    AppSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppText(format.format(playedMinutes(summary.totals.ms)),role = TextRole.Display)
            AppText(stringResource(R.string.ui_parity_minutes_listened),role = TextRole.Title,tone = TextTone.Secondary)
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(format.format(summary.totals.plays),stringResource(R.string.ui_parity_plays),Modifier.weight(1f))
                Metric(format.format(summary.totals.songs),stringResource(R.string.ui_music_songs),Modifier.weight(1f))
                Metric(format.format(summary.totals.artists),stringResource(R.string.ui_music_artists),Modifier.weight(1f))
            }
            if (summary.totals.estimated) AppText(stringResource(R.string.ui_parity_estimated_history),role = TextRole.Caption,tone = TextTone.Secondary)
        }
    }
}

@Composable
private fun Metric(value: String,label: String,modifier: Modifier = Modifier) {
    Column(modifier,verticalArrangement = Arrangement.spacedBy(2.dp)) {
        AppText(value,role = TextRole.Headline)
        AppText(label,role = TextRole.Caption,tone = TextTone.Secondary)
    }
}

@Composable
private fun ListeningPatterns(summary: ListeningSummary, newArtists: Boolean = true) {
    val p = summary.patterns
    val locale = LocalResources.current.configuration.locales[0]
    val context = LocalContext.current
    val hours = remember(context,locale) { hourFormat(locale,DateFormat.is24HourFormat(context)) }
    val week = remember(locale) { weekFrom(WeekFields.of(locale).firstDayOfWeek) }
    PlatformMusicSection(stringResource(R.string.ui_parity_listening_patterns))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Metric(p.activeDays.toString(),stringResource(R.string.ui_parity_active_days),Modifier.weight(1f))
                    Metric(p.longestStreak.toString(),stringResource(R.string.ui_parity_streak),Modifier.weight(1f))
                    // Over all time, every artist was new.
                    if (newArtists) Metric(summary.newArtists.toString(),stringResource(R.string.ui_parity_new_artists),Modifier.weight(1f))
                }
                p.busiestDay?.let {
                    AppText(stringResource(R.string.ui_parity_busiest_day,it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
                        playedMinutes(p.busiestDayMs)),role = TextRole.Supporting,tone = TextTone.Secondary)
                }
            }
        }
        StatsBars(stringResource(R.string.ui_parity_by_hour),p.byHour,
            listOf(0,6,12,18,23).map { hours.format(LocalTime.of(it,0)) },
            p.peakHour?.let { hour -> stringResource(R.string.ui_parity_peak_hour,hours.format(LocalTime.of(hour,0)),playedMinutes(p.byHour[hour])) })
        StatsBars(stringResource(R.string.ui_parity_by_day),week.map { p.byWeekday[it.ordinal] },
            week.map { it.getDisplayName(TextStyle.SHORT,locale) },
            p.byWeekday.indices.maxByOrNull { p.byWeekday[it] }?.takeIf { p.byWeekday[it] > 0 }?.let { i ->
                stringResource(R.string.ui_parity_peak_day,DayOfWeek.values()[i].getDisplayName(TextStyle.FULL,locale),playedMinutes(p.byWeekday[i]))
            })
        if (p.byMonth.any { it > 0L }) StatsBars(stringResource(R.string.ui_parity_by_month),p.byMonth,
            listOf(Month.JANUARY,Month.APRIL,Month.JULY,Month.OCTOBER,Month.DECEMBER).map { it.getDisplayName(TextStyle.SHORT,locale) },
            p.peakMonth?.let { month -> stringResource(R.string.ui_parity_peak_month,Month.of(month).getDisplayName(TextStyle.FULL,locale),playedMinutes(p.byMonth[month-1])) })
    }
}

internal fun hourFormat(locale: Locale,is24Hour: Boolean): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale,if (is24Hour) "HH" else "ha"),locale)

internal fun weekFrom(first: DayOfWeek): List<DayOfWeek> = List(7) { first.plus(it.toLong()) }

/** Charts use the same real time buckets in both skins; palette, typography and surfaces belong to the skin. */
@Composable
private fun StatsBars(title: String,values: List<Long>,labels: List<String>,description: String?) {
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val c = Modemade.tokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AppSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppText(title,role = TextRole.Title)
            Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = description ?: title }) {
                val pitch = size.width / values.size.coerceAtLeast(1)
                val width = pitch * .67f
                val radius = minOf(width * .18f,4.dp.toPx())
                values.forEachIndexed { i,value ->
                    val h = ((value.toDouble() / max).coerceIn(0.0,1.0) * size.height).toFloat()
                    val height = if (value > 0L) h.coerceAtLeast(2.dp.toPx()) else 1.dp.toPx()
                    drawRoundRect(if (value == max && value > 0L) c.accent else c.outline,
                        topLeft = Offset(chartBucketIndex(i,values.size,rtl)*pitch + (pitch-width)/2f,size.height-height),
                        size = Size(width,height),cornerRadius = CornerRadius(radius))
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                labels.forEach { AppText(it,role = TextRole.Caption,tone = TextTone.Secondary,maxLines = 1) }
            }
            description?.let { AppText(it,role = TextRole.Supporting,tone = TextTone.Secondary) }
        }
    }
}

internal fun chartBucketIndex(index:Int,count:Int,rtl:Boolean):Int = if(rtl) count-1-index else index
