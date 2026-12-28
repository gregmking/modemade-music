package com.gregmking.modemade.music.ui.parity

import java.time.temporal.WeekFields
import java.time.LocalTime
import android.text.format.DateFormat
import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.pluralStringResource
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import kotlin.coroutines.coroutineContext
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.content.FileProvider
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.BuildConfig
import com.gregmking.modemade.music.library.ListeningSummary
import com.gregmking.modemade.music.library.StatsPeriod
import com.gregmking.modemade.music.library.playedMinutes
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicStatisticsUiState
import com.gregmking.modemade.music.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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
            AppChoice(listOf(Choice(stringResource(R.string.ui_parity_week)), Choice(stringResource(R.string.ui_parity_month)),
                Choice(stringResource(R.string.ui_parity_year)), Choice(stringResource(R.string.ui_parity_all_time))),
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
                item("totals") { ListeningTotals(summary) }
                if (state.years.isNotEmpty() && !ready) item("recap") { RecapLinks(state,openRecap) }
                if (summary.topSongs.isNotEmpty()) {
                    item("songs-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_top_songs)) }
                    itemsIndexed(summary.topSongs,key = { i,song -> "top-song-${song.songId}-$i" }) { i,song ->
                        val track = bySong[song.songId]
                        AppListRow(stringResource(R.string.ui_parity_ranked_name,i+1,song.title),subtitle = listOfNotNull(song.artist,pluralStringResource(R.plurals.ui_parity_play_count,song.plays,song.plays)).joinToString(" · "), artwork = { MusicArtwork(track?.artworkPath,Modifier.fillMaxSize()) },
                            trailingText = stringResource(R.string.ui_parity_minutes_short,playedMinutes(song.ms)),
                            groupPosition = GroupPosition(i,summary.topSongs.size),
                            onClick = if (track != null && playback.connected) ({ basic.playTrack(track.id,track.albumId) }) else null)
                        PlatformMusicRowGap(i,summary.topSongs.size)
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
                        PlatformMusicRowGap(i,summary.topArtists.size)
                    }
                }
                if (summary.topAlbums.isNotEmpty()) {
                    item("albums-heading") { PlatformMusicSection(stringResource(R.string.ui_parity_top_albums)) }
                    itemsIndexed(summary.topAlbums,key = { i,album -> "top-album-$i-${album.title}" }) { i,album ->
                        val art = remember(album.artKey) { actions.statsArtworkPath(album.artKey) }
                        AppListRow(stringResource(R.string.ui_parity_ranked_name,i+1,album.title),subtitle=listOfNotNull(album.artist,pluralStringResource(R.plurals.ui_parity_play_count,album.plays,album.plays)).joinToString(" · "),artwork = { MusicArtwork(art,Modifier.fillMaxSize()) },
                            trailingText = stringResource(R.string.ui_parity_minutes_short,playedMinutes(album.ms)),
                            groupPosition = GroupPosition(i,summary.topAlbums.size),
                            onClick = album.albumId?.takeIf { it in albumIds }?.let { id -> { openAlbum(id) } })
                        PlatformMusicRowGap(i,summary.topAlbums.size)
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
    PlatformMusicSection(stringResource(R.string.ui_parity_listening_totals))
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

@Composable
internal fun MusicRecapScreen(
    state: MusicStatisticsUiState, requestedYear: Int, library: MusicLibraryUiState, playback: PlaybackState,
    basic: MusicActions, actions: MusicParityActions, onMessage: (String)->Unit,
    openAlbum: (Long)->Unit = {}, openArtist: (Long)->Unit = {},
) {
    val summary = state.recap?.takeIf { state.recapYear == requestedYear }
    if (summary == null) { AppStatus(StatusKind.Loading,stringResource(R.string.ui_music_loading)); return }
    if (summary.isEmpty) { AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_no_listening)); return }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val topSong = summary.topSongs.firstOrNull()
    val topTrack = remember(topSong?.songId,library.tracks) { library.tracks.firstOrNull { it.id == topSong?.songId } }
    val topAlbum = summary.topAlbums.firstOrNull()
    val topArtist = summary.topArtists.firstOrNull()
    val pages = remember(summary) { buildList {
        add(0); if (topSong != null) add(1); if (topAlbum != null) add(2); if (topArtist != null) add(3); if(summary.patterns.peakHour!=null || summary.patterns.peakMonth!=null) add(5); add(4)
    } }
    val pager = rememberPagerState { pages.size }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic=rememberUiHaptics()
    val latestHaptic by rememberUpdatedState(haptic)
    val surfaceSpec by rememberUpdatedState(Modemade.tokens.motion.surfaceSpec)
    val advanceStory:(Int,Boolean)->Unit=remember(pager,scope) { { delta,fromButton ->
        if(!pager.isScrollInProgress) {
            val previous=pager.currentPage
            val target=(previous+delta).coerceIn(0,pager.pageCount-1)
            if(target!=previous) scope.launch {
                if((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f)==0f) pager.scrollToPage(target)
                else pager.animateScrollToPage(target,animationSpec=surfaceSpec)
                if(pager.currentPage==target && recapNeedsExplicitTick(BuildConfig.FLAVOR,fromButton)) latestHaptic(UiHaptic.Select)
            }
        }
    } }
    val storyTap:(Int)->Unit=remember(advanceStory) { { delta -> advanceStory(delta,false) } }
    BackHandler(pager.currentPage>0) { advanceStory(-1,false) }
    Column(Modifier.fillMaxSize().padding(bottom = LocalDockPadding.current).padding(16.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(stringResource(R.string.ui_parity_recap_year,requestedYear),role = TextRole.Display,modifier = Modifier.semantics { heading() })
        AppText(stringResource(R.string.ui_parity_recap_page,pager.currentPage+1,pager.pageCount),role = TextRole.Numeric,tone = TextTone.Secondary)
        HorizontalPager(pager,Modifier.weight(1f).fillMaxWidth()) { pageIndex ->
            val page = pages[pageIndex]
            val layer = rememberGraphicsLayer()
            var sharing by remember { mutableStateOf(false) }
            val seed = if (page == 2) topAlbum?.seedColor?.let { androidx.compose.ui.graphics.Color(it) } else topTrack?.seedArgb?.let { androidx.compose.ui.graphics.Color(it) }
            Column(Modifier.fillMaxSize().recapStoryTaps(rtl,storyTap).verticalScroll(rememberScrollState()),horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppArtworkTheme(seed) {
                    AppSurface(Modifier.widthIn(max=540.dp).fillMaxWidth().drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }, SurfaceTone.Raised) {
                        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            AppText(stringResource(R.string.ui_parity_recap_card_title,requestedYear),role = TextRole.Title)
                            when (page) {
                                0 -> {
                                    AppText(NumberFormat.getIntegerInstance().format(playedMinutes(summary.totals.ms)),role = TextRole.Display)
                                    AppText(stringResource(R.string.ui_parity_minutes_listened),role = TextRole.Headline)
                                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Metric(summary.totals.plays.toString(),stringResource(R.string.ui_parity_plays),Modifier.weight(1f))
                                        Metric(summary.totals.artists.toString(),stringResource(R.string.ui_music_artists),Modifier.weight(1f))
                                    }
                                }
                                1 -> {
                                    AppText(stringResource(R.string.ui_parity_top_song),role = TextRole.Headline)
                                    MusicArtwork(topTrack?.largeArtworkPath ?: topTrack?.artworkPath,Modifier.fillMaxWidth().aspectRatio(1f).clip(Modemade.tokens.shapes.artwork))
                                    topSong?.let { AppText(it.title,role = TextRole.Headline); AppText(it.artist.orEmpty(),role = TextRole.Title) }
                                    RankedRecap(summary,true)
                                }
                                2 -> {
                                    AppText(stringResource(R.string.ui_parity_top_album),role = TextRole.Headline)
                                    val art = remember(topAlbum?.artKey) { actions.statsArtworkPath(topAlbum?.artKey,true) }
                                    MusicArtwork(art,Modifier.fillMaxWidth().aspectRatio(1f).clip(Modemade.tokens.shapes.artwork))
                                    topAlbum?.let { AppText(it.title,role = TextRole.Headline); AppText(it.artist.orEmpty(),role = TextRole.Title) }
                                }
                                3 -> {
                                    AppText(stringResource(R.string.ui_parity_top_artist),role = TextRole.Headline)
                                    val art = remember(topArtist?.artKey) { actions.statsArtworkPath(topArtist?.artKey,true) }
                                    MusicArtwork(art,Modifier.fillMaxWidth().aspectRatio(1f).clip(Modemade.tokens.shapes.artwork),UiSymbol.Artists)
                                    topArtist?.let { AppText(it.name,role = TextRole.Headline) }
                                    Metric(summary.newArtists.toString(),stringResource(R.string.ui_parity_new_artists))
                                    RankedRecap(summary,false)
                                }
                                5 -> { ListeningPatterns(summary) }
                                else -> {
                                    AppText(stringResource(R.string.ui_parity_your_year),role = TextRole.Headline)
                                    ListeningTotals(summary)
                                    Metric(summary.patterns.activeDays.toString(),stringResource(R.string.ui_parity_active_days))
                                    Metric(summary.patterns.longestStreak.toString(),stringResource(R.string.ui_parity_streak))
                                    RankedRecap(summary,true)
                                    RankedRecap(summary,false)
                                }
                            }
                            AppText(stringResource(R.string.app_name),role = TextRole.Label,tone = TextTone.Secondary)
                        }
                    }
                }
                if (page == 1 && topTrack != null) AppButton(stringResource(R.string.ui_parity_play_top_song),
                    { basic.playTrack(topTrack.id,topTrack.albumId) },enabled = playback.connected)
                if(page==2) topAlbum?.albumId?.takeIf { id -> library.albums.any { it.id==id } }?.let { id -> AppButton(stringResource(R.string.ui_parity_open_album),{ openAlbum(id) }) }
                if(page==3) topArtist?.artistId?.takeIf { id -> library.artists.any { it.id==id } }?.let { id -> AppButton(stringResource(R.string.ui_parity_open_artist),{ openArtist(id) }) }
                AppButton(stringResource(R.string.ui_parity_share_recap), {
                    if (sharing) return@AppButton
                    sharing = true
                    scope.launch {
                        val ok = shareRecapImage(context,layer,requestedYear)
                        if (!ok) onMessage(resources.getString(R.string.ui_parity_share_failed))
                        sharing = false
                    }
                },enabled = !sharing,kind = ButtonKind.Secondary)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppButton(stringResource(R.string.ui_parity_previous_card),{ advanceStory(-1,true) },
                Modifier.weight(1f),kind = ButtonKind.Secondary,enabled = pager.currentPage > 0)
            AppButton(stringResource(R.string.ui_parity_next_card),{ advanceStory(1,true) },
                Modifier.weight(1f),enabled = pager.currentPage < pager.pageCount-1)
        }
    }
}

@Composable private fun RankedRecap(summary: ListeningSummary,songs:Boolean) {
    val names=if(songs)summary.topSongs.take(5).map { Triple(listOfNotNull(it.title,it.artist).joinToString(" · "),it.plays,it.ms) } else summary.topArtists.take(5).map { Triple(it.name,it.plays,it.ms) }
    if(names.isNotEmpty()) {
        AppText(stringResource(if(songs) R.string.ui_parity_top_songs else R.string.ui_parity_top_artists),role=TextRole.Title)
        names.forEachIndexed { index,(name,plays,ms) ->
            AppText(stringResource(R.string.ui_parity_ranked_name,index+1,name),role=TextRole.Supporting)
            AppText(pluralStringResource(R.plurals.ui_parity_play_count,plays,plays)+" · "+stringResource(R.string.ui_parity_minutes_short,playedMinutes(ms)),role=TextRole.Caption,tone=TextTone.Secondary)
        }
    }
}

/** The chooser sends a real rendered card only after the user taps Share. */
private suspend fun shareRecapImage(context: Context,layer: GraphicsLayer,year: Int): Boolean = try {
    val bitmap = layer.toImageBitmap().asAndroidBitmap()
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir,"recap").apply { mkdirs() }
        val target = File.createTempFile("recap-$year-",".png",dir)
        try {
            target.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG,100,it)) error("PNG encode") }
            val cutoff = System.currentTimeMillis()-7L*24*60*60*1000
            dir.listFiles()?.filter { it != target && it.lastModified() < cutoff }?.forEach { it.delete() }
            target
        } catch (e: Exception) { target.delete(); throw e }
    }
    val title = context.getString(R.string.ui_parity_recap_year,year)
    val uri = FileProvider.getUriForFile(context,"${context.packageName}.share",file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newUri(context.contentResolver,title,uri) }
    context.startActivity(Intent.createChooser(send,title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    true
} catch (e: CancellationException) { throw e } catch (_: Exception) { false }

internal fun chartBucketIndex(index:Int,count:Int,rtl:Boolean):Int = if(rtl) count-1-index else index

/** Logical leading third moves back; remainder advances, mirroring the physical hit region in RTL. */
internal fun recapTapDelta(x:Float,width:Float,rtl:Boolean):Int {
    val logical = if(rtl) width-x else x
    return if(logical<width/3f)-1 else 1
}

/** Observe only unconsumed short single-finger taps after children and scrollable parents.
 * Do not consume pointer-down, drag, or child button events. Explicit accessible buttons remain
 * available below the story; horizontal swipes and vertical reading gestures are unmodified.
 */
internal fun Modifier.recapStoryTaps(rtl:Boolean,onStoryTap:(Int)->Unit):Modifier =
    pointerInput(rtl,onStoryTap) {
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Final)
            if(down.isConsumed)return@awaitEachGesture
            var valid=true
            while(true) {
                val event=awaitPointerEvent(PointerEventPass.Final)
                val change=event.changes.firstOrNull { it.id==down.id } ?: break
                if(change.isConsumed || event.changes.any { it.id!=down.id && it.pressed } ||
                    (change.position-down.position).getDistance()>viewConfiguration.touchSlop ||
                    change.uptimeMillis-down.uptimeMillis>viewConfiguration.longPressTimeoutMillis) valid=false
                if(!change.pressed) {
                    if(valid && size.width>0 && change.position.x in 0f..size.width.toFloat() &&
                        change.position.y in 0f..size.height.toFloat()) {
                        onStoryTap(recapTapDelta(change.position.x,size.width.toFloat(),rtl))
                    }
                    break
                }
            }
        }
    }

// Nothing AppButton supplies its own Select haptic. Other entry points and Material buttons
// need the actual successful-navigation tick from the app, not a duplicate on Nothing.
internal fun recapNeedsExplicitTick(flavor:String,fromButton:Boolean):Boolean = !(flavor=="nothing" && fromButton)
