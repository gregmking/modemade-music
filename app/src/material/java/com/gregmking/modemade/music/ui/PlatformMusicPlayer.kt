package com.gregmking.modemade.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.ui.parity.LyricPlace
import kotlin.math.PI
import kotlin.math.cos

private val Skip = spring(dampingRatio = 0.86f, stiffness = 260f, visibilityThreshold = IntOffset.VisibilityThreshold)

/** The cover, out of focus, colors the whole page and drifts while the music plays. */
@Composable
internal fun PlatformMusicBackdrop(parts: MusicPlayerParts, lyrics: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val page = if (lyrics) scheme.primaryContainer else Modemade.tokens.colors.page
    val drift = rememberDrift(parts.playback.playing)
    val dark = scheme.onSurface.luminance() > 0.5f
    Box(Modifier.fillMaxSize().clipToBounds().background(page)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val field = maxOf(maxWidth, 390.dp) * 1.56f
            val top = if (lyrics) 0.dp else maxHeight * 0.415f
            // The size comes first, so the blur can spread past the picture instead of ending at a line.
            AnimatedContent(parts.cover, Modifier.align(Alignment.TopCenter), contentKey = { it.path },
                transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) using null }, label = "cover-field") { shown ->
                if (shown.path != null) MusicCover(shown, Modifier.requiredSize(field, if (lyrics) maxHeight * 1.16f else field).graphicsLayer {
                    translationX = (-26 + 52 * drift.floatValue).dp.toPx()
                    translationY = (top + (-22 * drift.floatValue).dp).toPx()
                    rotationZ = -6f + 14f * drift.floatValue
                    alpha = if (lyrics) 0.75f else if (dark) 0.38f else 0.6f
                }.blur(if (lyrics) 70.dp else 58.dp, BlurredEdgeTreatment.Unbounded))
            }
        }
        // Keeps every word readable whatever the cover is.
        Box(Modifier.fillMaxSize().background(if (lyrics) Brush.verticalGradient(listOf(page.copy(alpha = 0.62f), page.copy(alpha = 0.62f)))
            else Brush.verticalGradient(0.44f to page.copy(alpha = 0f), 0.67f to page.copy(alpha = 0.74f), 1f to page.copy(alpha = 0.84f))))
        CompositionLocalProvider(LocalContentColor provides if (lyrics) scheme.onPrimaryContainer else scheme.onSurface) { content() }
    }
}

/** Back and forth in 32 seconds. It stops where it is, and does nothing with animations off. */
@Composable
private fun rememberDrift(moving: Boolean) = remember { mutableFloatStateOf(0.5f) }.also { drift ->
    val time = remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(moving) {
        if (!moving || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = -1L
        while (true) withInfiniteAnimationFrameNanos { now ->
            if (last >= 0L) time.floatValue = (time.floatValue + (now - last) / 16e9f) % 2f
            last = now
            drift.floatValue = 0.5f - 0.5f * cos(time.floatValue * PI.toFloat())
        }
    }
}

@Composable
internal fun PlatformMusicPlayer(parts: MusicPlayerParts) {
    val type = Modemade.tokens.typography
    val colors = Modemade.tokens.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bottom = with(androidx.compose.ui.platform.LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() } + 8.dp
        // The cover runs into the status bar and out to both edges, and gives way at its foot.
        val cover = (maxHeight - bottom - CONTROLS + 16.dp).coerceAtMost(maxWidth * 1.3f)
        MusicSkipSlide(parts.cover, Skip, Modifier.fillMaxWidth().height(cover)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.66f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }) { MusicCover(it, Modifier.fillMaxWidth().height(cover)) }
        Box(Modifier.fillMaxWidth().height(64.dp).background(Brush.verticalGradient(listOf(colors.page.copy(alpha = 0.42f), colors.page.copy(alpha = 0f)))))
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            parts.Close()
            val top = parts.topActions()
            if (top.isNotEmpty()) AppIconGroup(top)
        }
        Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = cover - 16.dp, bottom = bottom)) {
            Row(Modifier.fillMaxWidth().height(70.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AppStyledText(parts.track.title, type.hero.copy(fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight(720), letterSpacing = (-0.6).sp),
                        Modifier.semantics { heading() }.basicMarquee(), maxLines = 1)
                    // The time under the finger takes this line's place.
                    val quiet by animateFloatAsState(if (parts.scrubbing) 0f else 1f, tween(140), label = "artist")
                    AppStyledText(parts.artistLine(), type.title.copy(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight(500)),
                        parts.artistLink(Modifier.alpha(quiet)), colors.secondaryText, maxLines = 1)
                }
                parts.Like()
            }
            parts.Problems(Modifier.padding(top = 4.dp))
            Flex(18f)
            parts.Seek(Modifier.fillMaxWidth())
            val time = type.numeric.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight(550))
            PlaybackTimeRow(
                elapsed = { AppStyledText(parts.elapsed, time, color = colors.secondaryText) },
                remaining = { AppStyledText(parts.remaining.orEmpty(), time, color = colors.secondaryText) })
            Flex(14f)
            parts.Transport(Modifier.fillMaxWidth())
            Flex(16f)
            AppPlayerActions(listOfNotNull(parts.shuffle(), parts.lyrics(), parts.output(), parts.repeat()))
        }
    }
}

/** At least [least], and its share of whatever a taller phone has left. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Flex(least: Float) {
    Spacer(Modifier.height(least.dp))
    Spacer(Modifier.weight(least))
}

/** From the title to the last row, with the smallest gaps between them. */
private val CONTROLS = 351.dp

@Composable
internal fun PlatformMusicLyrics(parts: MusicPlayerParts) {
    val scheme = MaterialTheme.colorScheme
    val colors = Modemade.tokens.colors
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            parts.Close()
            AppStyledText(parts.track.title, Modemade.tokens.typography.title.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight(700)),
                Modifier.weight(1f).semantics { heading() }, scheme.onPrimaryContainer, maxLines = 1)
        }
        parts.Lyrics(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 8.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.07f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            })
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(84.dp).clip(RoundedCornerShape(42.dp)).background(colors.page)
            .padding(start = 24.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            parts.Seek(Modifier.weight(1f))
            AppPlayButton(parts.playback.showPause, parts.toggleLabel, parts.actions::togglePlaying, Modifier.size(76.dp, 64.dp), parts.playback.connected, 34.dp)
        }
    }
}

/** The line being sung grows and gets heavier; the ones already sung step back. */
@Composable
internal fun PlatformLyricLine(text: String, time: String, place: LyricPlace, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    val base = Modemade.tokens.typography.headline
    val grow by animateFloatAsState(if (place == LyricPlace.Current) 1f else 0f, spring(0.82f, 420f), label = "lyric")
    val alpha by animateFloatAsState(if (place == LyricPlace.Past) 0.74f else 1f, tween(240), label = "lyric-ink")
    val rest = base.copy(fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight(if (place == LyricPlace.Past) 420 else 640))
    val sung = base.copy(fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.2).sp, fontWeight = FontWeight(860))
    AppStyledText(text, if (grow <= 0f) rest else lerp(rest, sung, grow.coerceIn(0f, 1f)), modifier.padding(horizontal = 12.dp, vertical = 10.dp), color.copy(alpha = alpha))
}
