package com.gregmking.modemade.music.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.design.nothing.NothingDotReadout
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.pages.LyricPlace

private val Cut = tween<IntOffset>(180, easing = LinearEasing)

@Composable
internal fun PlatformMusicBackdrop(parts: MusicPlayerParts, lyrics: Boolean, content: @Composable () -> Unit) =
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) { content() }

/** The cover, what's playing, then the time in dots. */
@Composable
internal fun PlatformMusicPlayer(parts: MusicPlayerParts) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            parts.Close()
            AppIconGroup(parts.topActions())
        }
        // The cover takes what the rest leaves, so a shorter phone gets a smaller one.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
            val side = minOf(maxWidth - 16.dp, maxHeight, 320.dp)
            MusicSkipSlide(parts.cover, Cut, Modifier.size(side).clip(RoundedCornerShape(16.dp))) { MusicCover(it, Modifier.size(side)) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    AppStyledText(parts.track.title, type.headline, parts.albumLink().semantics { heading() }.basicMarquee(), maxLines = 1)
                    AppStyledText(parts.artistLine(), type.body, parts.artistLink(), colors.secondaryText, maxLines = 1)
                    facts(parts.facts)?.let { AppStyledText(it, type.supporting, color = colors.secondaryText, maxLines = 1) }
                }
                parts.Like()
            }
            parts.Problems()
            Readout(parts)
            parts.Seek(Modifier.fillMaxWidth())
            parts.Transport(Modifier.fillMaxWidth().padding(vertical = 16.dp))
        }
        AppPlayerActions(listOfNotNull(parts.shuffle(), parts.repeat(), parts.lyrics()))
    }
}

/** The time played, and what is left of it. */
@Composable
private fun Readout(parts: MusicPlayerParts) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
        NothingDotReadout(parts.elapsed, Modifier.weight(1f))
        AppStyledText(parts.remaining.orEmpty(), Modemade.tokens.typography.supporting, color = Modemade.tokens.colors.secondaryText, maxLines = 1)
    }
}

/** "Track 3 of 11 · FLAC 24/96 · 2019", or as much of it as the file says. */
@Composable
private fun facts(facts: SongFacts): String? {
    val number = facts.number
    val count = facts.count
    return listOfNotNull(
        if (number != null && count != null) stringResource(R.string.ui_music_fact_track, number, count) else null,
        listOfNotNull(facts.format, facts.quality).joinToString(" ").ifEmpty { null },
        facts.year,
    ).joinToString(" · ").ifEmpty { null }
}

@Composable
internal fun PlatformMusicLyrics(parts: MusicPlayerParts) {
    val type = Modemade.tokens.typography
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 8.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            parts.Close()
            AppStyledText(parts.track.title, type.body,
                Modifier.weight(1f).semantics { heading() }, maxLines = 1)
        }
        parts.Lyrics(Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp, bottom = 16.dp, start = 24.dp, end = 24.dp))
        parts.Seek(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            NothingDotReadout(parts.elapsed, Modifier.weight(1f), 5.dp)
            AppPlayButton(parts.playback.showPause, parts.toggleLabel, parts.actions::togglePlaying, Modifier.size(64.dp), parts.playback.connected, 23.dp)
        }
    }
}

/** Every line is the same size, with the minute it's sung. Only the ink changes. */
@Composable
internal fun PlatformLyricLine(text: String, time: String, place: LyricPlace, modifier: Modifier) = Row(modifier.fillMaxWidth().padding(vertical = 9.dp)) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    val now = place == LyricPlace.Current
    AppStyledText(time, type.numeric.copy(lineHeight = 32.sp), Modifier.width(58.dp), if (now) colors.onPage else colors.secondaryText)
    AppStyledText(text, type.headline.copy(lineHeight = 32.sp),
        Modifier.weight(1f), if (now) colors.onPage else colors.secondaryText)
}
