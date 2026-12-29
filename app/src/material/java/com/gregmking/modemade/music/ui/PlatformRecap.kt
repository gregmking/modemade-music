package com.gregmking.modemade.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.ThemeSystemBarIcons
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.material.LobedShape
import com.gregmking.modemade.design.material.lobed
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.parity.RecapStory
import kotlin.coroutines.coroutineContext

/** Three flat colors to a page. They're the same in light and dark: this is a poster, not a settings page. */
private class Poster(val page: Color, val ink: Color, val shape: Color, val button: Color)

private val TimePoster = Poster(Color(0xFFFF7A4D), Color(0xFF3B0A00), Color(0xFFFFD9A0), Color(0xFFFF9A74))
private val ArtistPoster = Poster(Color(0xFF2F1B63), Color(0xFFF3EBFF), Color(0xFF8D6BE8), Color(0xFF4A3390))
private val AlbumPoster = Poster(Color(0xFFBFE9C6), Color(0xFF07270F), Color(0xFF2F7A46), Color(0xFFA3D9AD))
private val SongPoster = Poster(Color(0xFFFFC9DA), Color(0xFF40001F), Color(0xFFE0457B), Color(0xFFFFAEC8))
private val HourPoster = Poster(Color(0xFFFFD84F), Color(0xFF2B2100), Color(0xFFF2B400), Color(0xFFFFE795))
private val SharePoster = Poster(Color(0xFF3B0A00), Color(0xFFFFE9DF), Color(0xFF5E1D0B), Color(0xFF5E1D0B))
private val OnAlbumShape = Color(0xFFE4FBE6)

private val RecapStory.poster: Poster
    get() = when (this) {
        is RecapStory.Time -> TimePoster
        is RecapStory.Artist -> ArtistPoster
        is RecapStory.Album -> AlbumPoster
        is RecapStory.Song -> SongPoster
        is RecapStory.Hour -> HourPoster
        is RecapStory.Share -> SharePoster
    }

@Composable
private fun type(size: TextUnit, line: TextUnit, weight: Int, spacing: TextUnit = 0.sp): TextStyle =
    Modemade.tokens.typography.hero.copy(fontSize = size, lineHeight = line, fontWeight = FontWeight(weight), letterSpacing = spacing)

/** Type that's part of the picture, so it doesn't follow the text size. */
@Composable
private fun poster(size: Dp, line: Float = 0.92f, tight: Float = -0.066f): TextStyle = with(LocalDensity.current) {
    type(size.toSp(), size.toSp() * line, 850, size.toSp() * tight).copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
}

/** The largest size, up to [most], at which [text] fits [width] on one line. A bold digit is about .6 as wide as it's tall. */
private fun fitted(text: String, most: Dp, width: Dp = 350.dp): Dp = minOf(most, width / (text.length * 0.54f).coerceAtLeast(1f))
private fun fittedWords(text: String, most: Dp, width: Dp = 342.dp): Dp {
    val word = text.split(' ', '-').maxOf { it.length }
    val whole = if (text.length > 28) most * 0.62f else if (text.length > 18) most * 0.8f else most
    return minOf(whole, width / (word * 0.54f).coerceAtLeast(1f))
}

@Composable
internal fun PlatformRecapPage(story: RecapStory, index: Int, count: Int, year: Int, shown: () -> Float, open: LabeledAction?, close: () -> Unit,
    card: @Composable (Modifier) -> Unit) {
    val colors = story.poster
    ThemeSystemBarIcons(dark = colors.page.luminance() < 0.4f)
    CompositionLocalProvider(LocalContentColor provides colors.ink) {
        Box(Modifier.fillMaxSize().background(colors.page).clipToBounds()) {
            when (story) {
                is RecapStory.Time -> {
                    Blob(580.dp, (-22).dp, 9, 0.09f, colors.shape, shown, turns = true)
                    Figure(story.total.value, 212.dp, (-60).dp, colors.ink, shown)
                    Middle(58.dp) { Text(story.line, textAlign = TextAlign.Center, style = type(26.sp, 31.sp, 700)) }
                    story.busiestLine?.let { Foot(it) }
                }
                is RecapStory.Artist -> {
                    Blob(490.dp, (-73).dp, 6, 0.09f, colors.shape, shown)
                    Rising(shown, (-73).dp) { MusicArtwork(story.artwork, Modifier.requiredSize(420.dp).clip(LobedShape(6, 0.09f)), UiSymbol.Artists, story.name) }
                    Column(Modifier.align(Alignment.BottomStart).foot(), Arrangement.spacedBy(18.dp)) {
                        Text(story.name, Modifier.opens(open).semantics { heading() }, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            style = poster(fittedWords(story.name, 68.dp), 0.92f, -0.05f))
                        Text(story.line, style = type(19.sp, 26.sp, 600))
                    }
                }
                is RecapStory.Album -> {
                    Blob(510.dp, 45.dp, 8, 0.055f, colors.shape, shown)
                    Lead(story.line)
                    Figure(story.plays.value, 268.dp, (-13).dp, OnAlbumShape, shown)
                    Middle(130.dp) { Text(story.plays.unit, color = OnAlbumShape, style = type(30.sp, 36.sp, 760)) }
                    MusicArtwork(story.artwork, Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 22.dp, bottom = 16.dp)
                        .graphicsLayer { rotationZ = 7f * shown() }.size(156.dp).clip(RoundedCornerShape(36.dp)).opens(open), title = story.title)
                }
                is RecapStory.Song -> {
                    Blob(470.dp, (-50).dp, 4, 0.11f, colors.shape, shown, turns = true)
                    Lead(story.line)
                    Rising(shown, (-50).dp) { MusicArtwork(story.artwork, Modifier.size(236.dp).clip(RoundedCornerShape(54.dp)), title = story.title) }
                    Column(Modifier.align(Alignment.BottomStart).foot(), Arrangement.spacedBy(12.dp)) {
                        Text(story.title, Modifier.semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = poster(fittedWords(story.title, 52.dp), 0.98f, -0.04f))
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                            Text(listOfNotNull(story.artist, "${story.plays.value} ${story.plays.unit}").joinToString(", "), Modifier.weight(1f), style = type(19.sp, 26.sp, 600))
                            open?.let { Box(Modifier.size(72.dp, 60.dp).clip(CircleShape).background(colors.ink).clickable(it.enabled, it.label, onClick = it.onClick)
                                .semantics { contentDescription = it.label }, Alignment.Center) {
                                CompositionLocalProvider(LocalContentColor provides colors.page) { AppSymbol(UiSymbol.Play, modifier = Modifier.size(30.dp)) }
                            } }
                        }
                    }
                }
                is RecapStory.Hour -> {
                    Lead(story.line)
                    Clock(story, colors, shown)
                    Middle((-12).dp) { Text(story.name, style = poster(fitted(story.name, 64.dp, 176.dp), 1f, -0.04f), color = colors.ink, maxLines = 1) }
                    Foot(story.days)
                }
                is RecapStory.Share -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 72.dp, bottom = 20.dp),
                    Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                    Box(Modifier.weight(1f), Alignment.Center) { card(Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(32.dp))) }
                    open?.let {
                        Button(it.onClick, Modifier.heightIn(min = 64.dp).widthIn(min = 220.dp), it.enabled, RoundedCornerShape(32.dp),
                            ButtonDefaults.buttonColors(TimePoster.shape, TimePoster.ink)) { Text(it.label, style = type(18.sp, 24.sp, 720)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 20.dp, end = 16.dp, top = 4.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                    repeat(count) { Box(Modifier.weight(1f).height(8.dp).background(colors.ink.copy(alpha = if (it <= index) 1f else 0.3f), CircleShape)) }
                }
                Box(Modifier.size(48.dp).clip(CircleShape).background(colors.button).clickable(onClick = close), Alignment.Center) {
                    AppSymbol(UiSymbol.Close, stringResource(R.string.ui_music_close))
                }
            }
        }
    }
}

@Composable
private fun Modifier.foot() = windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 24.dp, end = 24.dp, bottom = 28.dp)

@Composable
private fun BoxScope.Foot(text: String) = Text(text, Modifier.align(Alignment.BottomStart).foot(), style = type(19.sp, 26.sp, 600))

@Composable
private fun BoxScope.Lead(text: String) = Text(text, Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing)
    .padding(start = 24.dp, top = 80.dp).widthIn(max = 320.dp).semantics { heading() }, style = type(26.sp, 31.sp, 720))

@Composable
private fun BoxScope.Middle(y: Dp, content: @Composable () -> Unit) = Box(Modifier.align(Alignment.Center).offset(y = y).padding(horizontal = 24.dp)) { content() }

@Composable
private fun BoxScope.Figure(value: String, most: Dp, y: Dp, color: Color, shown: () -> Float) = Rising(shown, y) {
    // The last digit's tightened spacing would pull the number off center.
    Text(value, Modifier.padding(end = most * 0.066f), color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible, style = poster(fitted(value, most)))
}

/** Lands a little past its size and settles, the way everything here arrives. */
@Composable
private fun BoxScope.Rising(shown: () -> Float, y: Dp, content: @Composable () -> Unit) = Box(Modifier.align(Alignment.Center).offset(y = y).graphicsLayer {
    val t = shown() - 1f
    val size = 1f + 2.1f * t * t * t + 1.1f * t * t
    scaleX = 0.7f + 0.3f * size; scaleY = scaleX
    alpha = (shown() * 4f).coerceAtMost(1f)
}) { content() }

private fun Modifier.opens(action: LabeledAction?): Modifier =
    if (action == null) this else clickable(MutableInteractionSource(), ripple(), action.enabled, action.label, onClick = action.onClick)

/** The shape behind a page's one number. It turns very slowly, or not at all with animations off. */
@Composable
private fun BoxScope.Blob(size: Dp, y: Dp, lobes: Int, depth: Float, color: Color, shown: () -> Float, turns: Boolean = false) {
    val turn = remember { mutableFloatStateOf(0f) }
    if (turns) LaunchedEffect(Unit) {
        if ((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) <= 0f) return@LaunchedEffect
        var last = -1L
        while (true) withInfiniteAnimationFrameNanos { now ->
            // Forty degrees in twenty-four seconds.
            if (last >= 0) turn.floatValue = (turn.floatValue + (now - last) / 1e9f * (40f / 24f)) % 360f
            last = now
        }
    }
    val path = remember(lobes, depth) { Path() }
    Canvas(Modifier.align(Alignment.Center).offset(y = y).requiredSize(size).graphicsLayer {
        rotationZ = turn.floatValue - 24f * (1f - shown()); scaleX = 0.82f + 0.18f * shown(); scaleY = scaleX
    }) {
        path.reset(); path.lobed(lobes, depth, this.size.minDimension / 2, center); drawPath(path, color)
    }
}

/** A day as a sun: one ray an hour, midnight at the top. */
@Composable
private fun BoxScope.Clock(story: RecapStory.Hour, colors: Poster, shown: () -> Float) {
    Canvas(Modifier.align(Alignment.Center).offset(y = (-12).dp).requiredSize(372.dp).semantics { contentDescription = story.picture }) {
        val inner = 104.dp.toPx()
        val width = 17.dp.toPx()
        story.hours.forEachIndexed { hour, amount ->
            val arrived = ((shown() * 1.6f) - hour / 24f * 0.6f).coerceIn(0f, 1f)
            val length = width + (size.minDimension / 2 - inner - width) * amount * arrived
            rotate(hour * 15f) {
                drawRoundRect(if (hour == story.peak) colors.ink else colors.shape, Offset(center.x - width / 2, center.y - inner - length), Size(width, length), CornerRadius(width / 2))
            }
        }
    }
}

/** What leaves the app: the same shapes, made to be looked at in a chat. */
@Composable
internal fun PlatformRecapCard(story: RecapStory.Share, modifier: Modifier) {
    val colors = TimePoster
    CompositionLocalProvider(LocalContentColor provides colors.ink) {
        Box(modifier.background(colors.page).clipToBounds()) {
            Canvas(Modifier.offset((-120).dp, (-50).dp).requiredSize(630.dp).align(Alignment.TopStart)) {
                drawPath(Path().apply { lobed(9, 0.09f, size.minDimension / 2, center) }, colors.shape)
            }
            Text(story.title, Modifier.padding(start = 24.dp, top = 28.dp), style = type(20.sp, 24.sp, 740))
            Text(story.time.total.value, Modifier.padding(start = 14.dp, top = 88.dp), maxLines = 1, softWrap = false, style = poster(fitted(story.time.total.value, 200.dp, 362.dp), 0.9f))
            Text(story.time.total.unit, Modifier.padding(start = 24.dp, top = 284.dp), style = type(26.sp, 32.sp, 720))
            Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp).padding(bottom = 28.dp), Arrangement.spacedBy(14.dp), Alignment.Bottom) {
                story.artist?.let { Pick(it.name, it.time, Modifier.weight(1f)) { MusicArtwork(it.artwork, Modifier.size(160.dp).clip(LobedShape(6, 0.09f)), UiSymbol.Artists, it.name) } }
                story.album?.let { Pick(it.title, "${it.plays.value} ${it.plays.unit}", Modifier.weight(1f)) { MusicArtwork(it.artwork, Modifier.size(150.dp).clip(RoundedCornerShape(34.dp)), title = it.title) } }
            }
        }
    }
}

@Composable
private fun Pick(name: String, detail: String, modifier: Modifier, picture: @Composable () -> Unit) = Column(modifier, Arrangement.spacedBy(14.dp)) {
    picture()
    Column {
        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = type(26.sp, 30.sp, 780))
        Text(detail, style = type(16.sp, 22.sp, 600))
    }
}
