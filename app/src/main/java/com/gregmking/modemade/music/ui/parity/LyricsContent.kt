package com.gregmking.modemade.music.ui.parity

import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.lyrics.*
import com.gregmking.modemade.music.ui.PlatformLyricLine
import com.gregmking.modemade.music.ui.mediaTime
import kotlin.coroutines.coroutineContext

/** Where a line is in the song. */
internal enum class LyricPlace { Past, Current, Next }

/** Display only the current track's actual keyed lyrics result. No generated or sample lyrics. */
@Composable
internal fun MusicLyricsContent(
    request: LyricsRequest?, result: LyricsPresentation, position: ()->Long, durationMs: Long,
    canSeek: Boolean, seek: (Long)->Unit, allowOnline: ()->Unit, retry: ()->Unit,
    modifier: Modifier = Modifier,
    onlineSettingEnabled:Boolean = true,
) {
    if (request == null) {
        Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_lyrics_unavailable))
        }
        return
    }
    val current = result.takeIf { it.request == request }?.state ?: LyricsState.Loading
    var requestedOnline by remember(request) { mutableStateOf(false) }
    var confirmEnable by remember(request) { mutableStateOf(false) }
    val authorize = { if(onlineSettingEnabled) {requestedOnline=true;allowOnline()} else confirmEnable=true }
    if(confirmEnable) AppDialog(stringResource(R.string.ui_parity_lyrics_enable_title),stringResource(R.string.ui_parity_lyrics_enable_detail),
        stringResource(R.string.ui_parity_lyrics_enable_confirm),stringResource(R.string.ui_parity_cancel),
        onConfirm={confirmEnable=false;requestedOnline=true;allowOnline()},onDismiss={confirmEnable=false})
    when (current) {
        is LyricsState.Found -> Column(modifier.fillMaxSize()) {
            val sourceLabel = when (current.source) {
                LyricsSource.Embedded -> R.string.ui_parity_lyrics_source_embedded
                LyricsSource.Cached -> R.string.ui_parity_lyrics_source_cached
                LyricsSource.Online -> R.string.ui_parity_lyrics_source_online
            }
            if (canOfferSyncedLookup(request, current, requestedOnline)) {
                AppText(stringResource(R.string.ui_parity_lyrics_lookup_disclosure), Modifier.padding(horizontal = 16.dp),
                    role = TextRole.Supporting, tone = TextTone.Secondary)
                AppButton(stringResource(R.string.ui_parity_lyrics_lookup_synced), authorize,
                    modifier = Modifier.padding(horizontal = 16.dp), kind = ButtonKind.Text)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when (val lyrics = current.lyrics) {
                    is Lyrics.Synced -> SyncedLyrics(lyrics.lines,position,durationMs,canSeek,seek,stringResource(sourceLabel),Modifier.fillMaxSize())
                    is Lyrics.Plain -> LazyColumn(Modifier.fillMaxSize(),contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(lyrics.lines) { _, line -> AppText(line,role = TextRole.Title) }
                        item("source") { LyricsSourceNote(stringResource(sourceLabel)) }
                    }
                    Lyrics.Instrumental -> Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
                        AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_lyrics_instrumental))
                    }
                }
            }
        }
        LyricsState.LookupOff -> Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_lyrics_not_embedded),
                detail = stringResource(R.string.ui_parity_lyrics_lookup_disclosure),
                action = LabeledAction(stringResource(R.string.ui_parity_lyrics_allow_lookup),authorize))
        }
        LyricsState.Loading -> Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Loading,stringResource(R.string.ui_parity_lyrics_loading))
        }
        LyricsState.Offline -> Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Error,stringResource(R.string.ui_parity_lyrics_offline),
                action = LabeledAction(stringResource(R.string.ui_music_retry),retry))
        }
        LyricsState.Failed -> Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Error,stringResource(R.string.ui_parity_lyrics_failed),
                action = LabeledAction(stringResource(R.string.ui_music_retry),retry))
        }
        LyricsState.NotFound -> Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_lyrics_unavailable))
        }
        LyricsState.Untagged -> Box(modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            AppStatus(StatusKind.Empty,stringResource(R.string.ui_parity_lyrics_untagged))
        }
    }
}

internal fun canOfferSyncedLookup(request: LyricsRequest, state: LyricsState, requestedOnline: Boolean): Boolean =
    !requestedOnline && state is LyricsState.Found && state.lyrics is Lyrics.Plain &&
        state.source == LyricsSource.Embedded && LyricsRepository.canLookUpOnline(request)

@Composable
private fun SyncedLyrics(lines: List<LyricLine>, position: ()->Long, durationMs: Long, canSeek: Boolean,
    seek: (Long)->Unit, source: String, modifier: Modifier) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = Lrc.activeIndex(lines,position()).coerceAtLeast(0))
    val selectedIndex by remember(lines,position) {
        derivedStateOf(structuralEqualityPolicy()) { Lrc.activeIndex(lines,position()) }
    }
    val currentLabel = stringResource(R.string.ui_parity_lyrics_current)
    var manualUntil by remember { mutableLongStateOf(0L) }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if(dragging) manualUntil=Long.MAX_VALUE else if(manualUntil==Long.MAX_VALUE) manualUntil=android.os.SystemClock.elapsedRealtime()+3000L }
    LaunchedEffect(selectedIndex,manualUntil) {
        if(manualUntil==Long.MAX_VALUE) return@LaunchedEffect
        val wait=(manualUntil-android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        if(wait>0L) kotlinx.coroutines.delay(wait)
        if (selectedIndex >= 0 && !list.isScrollInProgress) {
            // The current line sits a third of the way down, with what comes next below it.
            val above = -list.layoutInfo.viewportSize.height / 4
            if ((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) == 0f) list.scrollToItem(selectedIndex, above)
            else list.animateScrollToItem(selectedIndex, above)
        }
    }
    BoxWithConstraints(modifier) {
        // The last line can be read a third of the way down, like every other one.
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(top = 24.dp, bottom = maxHeight * 0.6f)) {
            itemsIndexed(lines, key = { index, line -> "${line.timeMs}-$index" }) { i, line ->
                val selected = selectedIndex == i
                val action = if (canSeek && durationMs > 0L) Modifier.clickable(role = Role.Button) { seek(line.timeMs.coerceIn(0L, durationMs)) } else Modifier
                // A gap between verses is a blank line in the file; it keeps its room and says nothing.
                if (line.text.isBlank()) Spacer(Modifier.height(24.dp))
                else PlatformLyricLine(line.text, mediaTime(line.timeMs),
                    if (selected) LyricPlace.Current else if (i < selectedIndex) LyricPlace.Past else LyricPlace.Next,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
                        .semantics { this.selected = selected; if (selected) stateDescription = currentLabel }.then(action))
            }
            item("source") { LyricsSourceNote(source) }
        }
    }
}

@Composable
private fun LyricsSourceNote(source: String) = AppText(source, Modifier.padding(horizontal = 12.dp, vertical = 24.dp), TextRole.Caption, TextTone.Secondary)
