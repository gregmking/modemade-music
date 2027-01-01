package com.gregmking.modemade.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppIconGroup
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.AppTransport
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.PlaybackTimeRow
import com.gregmking.modemade.design.api.PlayerAction
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.oneui.oneUiGlow
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.pages.LyricPlace

private enum class Stage { Cover, Queue, Lyrics }

/** The page is lit by the cover. */
@Composable
internal fun PlatformMusicBackdrop(parts: MusicPlayerParts, lyrics: Boolean, content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().oneUiGlow()) { content() }

/** The controls stay where they are. Above them is the cover, what plays next or the words. */
@Composable
internal fun PlatformMusicPlayer(parts: MusicPlayerParts) {
    val nav = parts.nav
    val stage = if (nav.queueOpen && !parts.track.isExternal) Stage.Queue else if (nav.lyricsOpen) Stage.Lyrics else Stage.Cover
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), Arrangement.SpaceBetween) {
            parts.Close()
            // What plays next has its button below.
            val top = parts.topActions().filter { it.symbol != UiSymbol.Queue }
            val output = parts.output()
            AppIconGroup(top.filter { it.symbol != UiSymbol.More } + listOfNotNull(output) + top.filter { it.symbol == UiSymbol.More })
        }
        AnimatedContent(stage, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { fadeIn(tween(200, 60)) togetherWith fadeOut(tween(100)) }, label = "stage") {
            when (it) {
                Stage.Cover -> Cover(parts)
                Stage.Queue -> parts.Queue(Modifier.fillMaxSize().padding(horizontal = 12.dp))
                Stage.Lyrics -> Words(parts)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 20.dp)) {
            parts.Problems()
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), Arrangement.SpaceBetween) {
                if (!parts.track.isExternal) AppIconButton(UiSymbol.Queue, stringResource(R.string.ui_music_queue), { nav.queueOpen = !nav.queueOpen; nav.lyricsOpen = false },
                    enabled = parts.playback.queue.isNotEmpty(), selected = stage == Stage.Queue)
                AppIconButton(UiSymbol.Lyrics, stringResource(R.string.ui_lyrics), { nav.lyricsOpen = stage != Stage.Lyrics; nav.queueOpen = false }, selected = stage == Stage.Lyrics)
                parts.Like()
                if (parts.known != null) AppIconButton(UiSymbol.Add, stringResource(R.string.ui_add_to_playlist), { nav.playerAdding = true })
            }
            parts.Seek(Modifier.fillMaxWidth().padding(top = 20.dp))
            // Up against the line, whose touch area reaches further than it shows.
            Box(Modifier.padding(horizontal = 8.dp).offset(y = (-14).dp)) {
                PlaybackTimeRow(
                    elapsed = { AppText(parts.elapsed, role = TextRole.Numeric, tone = TextTone.Secondary) },
                    remaining = { AppText(parts.total.orEmpty(), role = TextRole.Numeric, tone = TextTone.Secondary) })
            }
            Transport(parts, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Transport(parts: MusicPlayerParts, modifier: Modifier) {
    val playback = parts.playback
    AppTransport(playback.showPause, parts.toggleLabel, parts.actions::togglePlaying, modifier, enabled = playback.connected,
        before = if (parts.track.isExternal) null else LabeledAction(stringResource(R.string.ui_music_previous), parts.actions::previous, playback.canPrevious),
        after = if (parts.track.isExternal) null else LabeledAction(stringResource(R.string.ui_music_next), parts.actions::next, playback.canNext),
        leading = parts.shuffle()?.beside(), trailing = parts.repeat()?.beside())
}

/** A mode that is on stands on a circle. */
private fun PlayerAction.beside() = LabeledAction(label, onClick, enabled, icon = {
    Box(Modifier.size(42.dp).background(if (checked == true) Modemade.tokens.colors.onSurface.copy(alpha = 0.18f) else Color.Transparent, CircleShape), Alignment.Center) {
        AppSymbol(symbol, tint = Modemade.tokens.colors.onSurface)
    }
})

@Composable
private fun Cover(parts: MusicPlayerParts) = BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp), Alignment.Center) {
    val side = minOf(maxWidth, maxHeight - 130.dp, 236.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(26.dp)
        MusicSkipSlide(parts.cover, tween(300), Modifier.size(side).clip(shape)) { MusicCover(it, Modifier.size(side).clip(shape)) }
        AppStyledText(parts.track.title, Modemade.tokens.typography.display, parts.albumLink(Modifier.padding(top = 32.dp)).semantics { heading() }, align = TextAlign.Center, maxLines = 2)
        AppStyledText(parts.artistLine(), Modemade.tokens.typography.body.copy(fontSize = 17.sp), parts.artistLink(Modifier.padding(top = 2.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            Modemade.tokens.colors.secondaryText, maxLines = 1)
    }
}

@Composable
private fun Words(parts: MusicPlayerParts) = Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        MusicCover(parts.cover, Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)))
        Column(Modifier.weight(1f)) {
            AppText(parts.track.title, Modifier.semantics { heading() }, TextRole.Title, maxLines = 1)
            AppText(parts.artistLine(), role = TextRole.Supporting, tone = TextTone.Secondary, maxLines = 1)
        }
    }
    parts.Lyrics(Modifier.weight(1f).fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.06f to Color.Black, 0.88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    })
}

/** Lyrics are a part of the player here. */
@Composable
internal fun PlatformMusicLyrics(parts: MusicPlayerParts) = PlatformMusicPlayer(parts)

/** How much larger the line being sung is. Every line keeps that much room, so none breaks differently when its turn comes. */
private const val SUNG = 1.13f

@Composable
internal fun PlatformLyricLine(text: String, time: String, place: LyricPlace, modifier: Modifier) {
    val now = place == LyricPlace.Current
    val grown by animateFloatAsState(if (now) SUNG else 1f, tween(300), label = "lyric-size")
    val colors = Modemade.tokens.colors
    Box(modifier.padding(vertical = 9.dp), Alignment.CenterStart) {
        AppStyledText(text, Modemade.tokens.typography.headline.copy(fontSize = 22.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold),
            Modifier.fillMaxWidth(1f / SUNG).graphicsLayer { scaleX = grown; scaleY = grown; transformOrigin = TransformOrigin(0f, 0.5f) },
            if (now) colors.onPage else colors.secondaryText)
    }
}
