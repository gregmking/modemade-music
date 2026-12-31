package com.gregmking.modemade.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.design.material.MaterialPlayer
import com.gregmking.modemade.design.material.MaterialPlayerStage
import com.gregmking.modemade.design.material.MaterialTool
import com.gregmking.modemade.design.material.MaterialToolbar
import com.gregmking.modemade.design.material.PlayerCorner
import com.gregmking.modemade.design.material.onQuietContainer
import com.gregmking.modemade.design.material.playerPage
import com.gregmking.modemade.design.material.quietContainer
import com.gregmking.modemade.music.ui.pages.LyricPlace

private val Skip = spring(dampingRatio = 0.86f, stiffness = 260f, visibilityThreshold = IntOffset.VisibilityThreshold)

/** One quiet color from the cover, a stronger one under lyrics. */
@Composable
internal fun PlatformMusicBackdrop(@Suppress("UNUSED_PARAMETER") parts: MusicPlayerParts, lyrics: Boolean, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val strong = quietContainer
    val page by animateColorAsState(if (lyrics) strong else playerPage, tween(300), label = "player-page")
    Box(Modifier.fillMaxSize().background(page)) {
        CompositionLocalProvider(LocalContentColor provides if (lyrics) onQuietContainer else scheme.onSurface) { content() }
    }
}

@Composable
internal fun PlatformMusicPlayer(parts: MusicPlayerParts) {
    val type = MaterialTheme.typography
    val colors = Modemade.tokens.colors
    MaterialPlayer(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).navigationBarsPadding(),
        top = {
            parts.Close()
            val top = parts.topActions()
            if (top.isNotEmpty()) AppIconGroup(top)
        },
        stage = {
            MaterialPlayerStage(parts.track.title, { side ->
                MusicSkipSlide(parts.cover, Skip, Modifier.size(side).clip(RoundedCornerShape(PlayerCorner))) { MusicCover(it, Modifier.size(side)) }
            }, beside = { parts.Like() }, titleModifier = parts.albumLink()) {
                // The time under the finger takes this line's place.
                val quiet by animateFloatAsState(if (parts.scrubbing) 0f else 1f, tween(140), label = "artist")
                AppStyledText(parts.artistLine(), type.bodyLarge, parts.artistLink(Modifier.alpha(quiet)), colors.secondaryText, maxLines = 1)
                parts.Problems(Modifier.padding(top = 4.dp))
            }
        },
        controls = {
            parts.Seek(Modifier.fillMaxWidth())
            val time = type.bodyMedium.copy(fontFeatureSettings = "tnum")
            PlaybackTimeRow(
                elapsed = { AppStyledText(parts.elapsed, time, color = colors.secondaryText) },
                remaining = { AppStyledText(parts.remaining.orEmpty(), time, color = colors.secondaryText) })
            Spacer(Modifier.height(16.dp))
            parts.Transport(Modifier.fillMaxWidth().height(88.dp))
        },
        tools = { MaterialToolbar { listOfNotNull(parts.shuffle(), parts.lyrics(), parts.output(), parts.repeat()).forEach { MaterialTool(it) } } })
}

@Composable
internal fun PlatformMusicLyrics(parts: MusicPlayerParts) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            parts.Close()
            Column(Modifier.weight(1f)) {
                AppStyledText(parts.track.title, MaterialTheme.typography.titleMedium, Modifier.semantics { heading() }, onQuietContainer, maxLines = 1)
                AppStyledText(parts.artistLine(), MaterialTheme.typography.bodyMedium, color = onQuietContainer.copy(alpha = 0.8f), maxLines = 1)
            }
        }
        parts.Lyrics(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 8.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.07f to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            })
        Row(Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(PlayerCorner)).background(Modemade.tokens.colors.page)
            .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                parts.Seek(Modifier.weight(1f))
                AppPlayButton(parts.playback.showPause, parts.toggleLabel, parts.actions::togglePlaying, Modifier.size(72.dp, 56.dp), parts.playback.connected, 28.dp)
            }
        }
    }
}

/** The line being sung stands out in weight and ink; its size stays, so the lines around it don't move. */
@Composable
internal fun PlatformLyricLine(text: String, time: String, place: LyricPlace, modifier: Modifier) {
    val now = place == LyricPlace.Current
    val alpha by animateFloatAsState(if (now) 1f else 0.74f, tween(240), label = "lyric-ink")
    AppStyledText(text, MaterialTheme.typography.headlineMedium.copy(lineHeight = 36.sp, fontWeight = if (now) FontWeight.Bold else FontWeight.Medium),
        modifier.padding(horizontal = 12.dp, vertical = 10.dp), onQuietContainer.copy(alpha = alpha))
}
