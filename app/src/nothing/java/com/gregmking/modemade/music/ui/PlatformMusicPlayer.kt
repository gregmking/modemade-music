package com.gregmking.modemade.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.parity.LyricPlace

private val Cut = tween<IntOffset>(180, easing = LinearEasing)

@Composable
internal fun PlatformMusicBackdrop(parts: MusicPlayerParts, lyrics: Boolean, content: @Composable () -> Unit) =
    AppSurface(Modifier.fillMaxSize(), SurfaceTone.Page) { content() }

/** The cover beside what's written on its sleeve, then the time, as big as it goes. */
@Composable
internal fun PlatformMusicPlayer(parts: MusicPlayerParts) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            parts.Close()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { parts.topActions().forEach { AppIconGroup(listOf(it)) } }
        }
        Gap(26f)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val side = maxWidth * 0.655f
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                MusicSkipSlide(parts.cover, Cut, Modifier.size(side).clip(Modemade.tokens.shapes.artwork)) { MusicCover(it, Modifier.size(side)) }
                Facts(parts, Modifier.weight(1f).heightIn(min = side))
            }
        }
        Gap(20f)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                AppStyledText(parts.track.title, type.hero, Modifier.semantics { heading() }.basicMarquee(), maxLines = 1)
                AppStyledText(parts.artistLine(), type.body.copy(fontSize = 16.sp, lineHeight = 23.sp), parts.artistLink(), colors.secondaryText, maxLines = 1)
            }
            parts.Like()
        }
        parts.Problems()
        Gap(19f)
        Readout(parts)
        Gap(26f)
        parts.Seek(Modifier.fillMaxWidth())
        Gap(24f)
        parts.Transport(Modifier.fillMaxWidth())
        Gap(20f)
        AppPlayerActions(listOfNotNull(parts.shuffle(), parts.repeat(), parts.lyrics()))
    }
}

/** Gaps share what's left in these proportions, so a shorter phone tightens evenly. */
@Composable
private fun ColumnScope.Gap(share: Float) = Spacer(Modifier.weight(share))

/** The time played. It gets smaller only when an hour makes it wider than the page. */
@Composable
private fun Readout(parts: MusicPlayerParts) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val style = Modemade.tokens.typography.readout
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val left = parts.remaining.orEmpty()
        val room = with(LocalDensity.current) { (maxWidth - (left.length * 9 + 12).dp).toPx() / (style.fontSize.toPx() * 0.54f) }
        val fit = (room / parts.elapsed.length).coerceIn(0.4f, 1f)
        Row(Modifier.fillMaxWidth().height(100.dp).offset(x = (-4).dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
            AppStyledText(parts.elapsed, style.copy(fontSize = style.fontSize * fit, lineHeight = 100.sp * fit, letterSpacing = style.letterSpacing * fit), maxLines = 1, spill = true)
            AppStyledText(left, Modemade.tokens.typography.numeric, Modifier.padding(bottom = 9.dp).offset(x = 4.dp), Modemade.tokens.colors.secondaryText, maxLines = 1)
        }
    }
}

@Composable
private fun Facts(parts: MusicPlayerParts, modifier: Modifier) {
    val facts = parts.facts
    val colors = Modemade.tokens.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(13.dp)) {
        facts.number?.let { number ->
            Fact(stringResource(R.string.ui_music_fact_track), colors.onPage) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnimatedContent(number, Modifier.clip(androidx.compose.ui.graphics.RectangleShape), transitionSpec = {
                        val up = targetState >= initialState
                        slideInVertically(Cut) { if (up) it else -it } togetherWith slideOutVertically(Cut) { if (up) -it else it }
                    }, label = "track") { AppStyledText(padded(it), Modemade.tokens.typography.numeric) }
                    facts.count?.let { AppStyledText(stringResource(R.string.ui_music_fact_of, padded(it)), Modemade.tokens.typography.numeric, color = colors.secondaryText) }
                }
            }
        }
        facts.length?.let { Fact(stringResource(R.string.ui_music_fact_length), if (facts.number == null) colors.onPage else colors.line) { AppStyledText(it, Modemade.tokens.typography.numeric) } }
        if (facts.format != null && facts.quality != null) Fact(facts.format, colors.line) { AppStyledText(facts.quality, Modemade.tokens.typography.numeric, maxLines = 1) }
        facts.year?.let { Fact(stringResource(R.string.ui_parity_meta_year), colors.line) { AppStyledText(it, Modemade.tokens.typography.numeric) } }
    }
}

private fun padded(number: Int) = number.toString().padStart(2, '0')

@Composable
private fun Fact(label: String, line: androidx.compose.ui.graphics.Color, value: @Composable () -> Unit) = Column(Modifier.fillMaxWidth()
    .drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }.padding(top = 8.dp).semantics(mergeDescendants = true) {}) {
    AppStyledText(label, Modemade.tokens.typography.numeric.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Modemade.tokens.colors.secondaryText, maxLines = 1)
    value()
}

@Composable
internal fun PlatformMusicLyrics(parts: MusicPlayerParts) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 8.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            parts.Close()
            AppStyledText(parts.track.title, type.body.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
                Modifier.weight(1f).semantics { heading() }, maxLines = 1)
        }
        parts.Lyrics(Modifier.weight(1f).fillMaxWidth().padding(top = 16.dp, bottom = 16.dp, start = 24.dp, end = 24.dp))
        parts.Seek(Modifier.fillMaxWidth().padding(horizontal = 24.dp))
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            AppStyledText(parts.elapsed, type.readout.copy(fontSize = 40.sp, lineHeight = 48.sp, letterSpacing = (-2).sp), maxLines = 1)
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
    AppStyledText(text, type.headline.copy(fontSize = 25.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp, fontWeight = FontWeight.Medium),
        Modifier.weight(1f), if (now) colors.onPage else colors.secondaryText)
}
