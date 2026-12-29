package com.gregmking.modemade.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.material.LobedShape
import com.gregmking.modemade.design.material.Poster
import com.gregmking.modemade.design.material.PosterBlob
import com.gregmking.modemade.design.material.PosterClock
import com.gregmking.modemade.design.material.PosterFigure
import com.gregmking.modemade.design.material.PosterFoot
import com.gregmking.modemade.design.material.PosterHead
import com.gregmking.modemade.design.material.PosterLead
import com.gregmking.modemade.design.material.PosterMiddle
import com.gregmking.modemade.design.material.PosterPage
import com.gregmking.modemade.design.material.PosterRising
import com.gregmking.modemade.design.material.fitted
import com.gregmking.modemade.design.material.fittedWords
import com.gregmking.modemade.design.material.lobed
import com.gregmking.modemade.design.material.posterFigure
import com.gregmking.modemade.design.material.posterFoot
import com.gregmking.modemade.design.material.posterText
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.parity.RecapStory

private val OnAlbumShape = Color(0xFFE4FBE6)

private val RecapStory.poster: Poster
    get() = when (this) {
        is RecapStory.Time -> Poster.Orange
        is RecapStory.Artist -> Poster.Purple
        is RecapStory.Album -> Poster.Green
        is RecapStory.Song -> Poster.Pink
        is RecapStory.Hour -> Poster.Yellow
        is RecapStory.Share -> Poster.Brown
    }

@Composable
internal fun PlatformRecapPage(story: RecapStory, index: Int, count: Int, year: Int, shown: () -> Float, open: LabeledAction?, close: () -> Unit,
    card: @Composable (Modifier) -> Unit) {
    val colors = story.poster
    PosterPage(colors) {
        when (story) {
            is RecapStory.Time -> {
                PosterBlob(580.dp, (-22).dp, 9, 0.09f, colors.shape, shown, turns = true)
                PosterFigure(story.total.value, 212.dp, (-60).dp, colors.ink, shown)
                PosterMiddle(58.dp) { Text(story.line, textAlign = TextAlign.Center, style = posterText(26.sp, 31.sp, 700)) }
                story.busiestLine?.let { PosterFoot(it) }
            }
            is RecapStory.Artist -> {
                PosterBlob(490.dp, (-73).dp, 6, 0.09f, colors.shape, shown)
                PosterRising(shown, (-73).dp) { MusicArtwork(story.artwork, Modifier.requiredSize(420.dp).clip(LobedShape(6, 0.09f)), UiSymbol.Artists, story.name) }
                Column(Modifier.align(Alignment.BottomStart).posterFoot(), Arrangement.spacedBy(18.dp)) {
                    Text(story.name, Modifier.opens(open).semantics { heading() }, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        style = posterFigure(fittedWords(story.name, 68.dp), 0.92f, -0.05f))
                    Text(story.line, style = posterText(19.sp, 26.sp, 600))
                }
            }
            is RecapStory.Album -> {
                PosterBlob(510.dp, 45.dp, 8, 0.055f, colors.shape, shown)
                PosterLead(story.line)
                PosterFigure(story.plays.value, 268.dp, (-13).dp, OnAlbumShape, shown)
                PosterMiddle(130.dp) { Text(story.plays.unit, color = OnAlbumShape, style = posterText(30.sp, 36.sp, 760)) }
                MusicArtwork(story.artwork, Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 22.dp, bottom = 16.dp)
                    .graphicsLayer { rotationZ = 7f * shown() }.size(156.dp).clip(RoundedCornerShape(36.dp)).opens(open), title = story.title)
            }
            is RecapStory.Song -> {
                PosterBlob(470.dp, (-50).dp, 4, 0.11f, colors.shape, shown, turns = true)
                PosterLead(story.line)
                PosterRising(shown, (-50).dp) { MusicArtwork(story.artwork, Modifier.size(236.dp).clip(RoundedCornerShape(54.dp)), title = story.title) }
                Column(Modifier.align(Alignment.BottomStart).posterFoot(), Arrangement.spacedBy(12.dp)) {
                    Text(story.title, Modifier.semantics { heading() }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = posterFigure(fittedWords(story.title, 52.dp), 0.98f, -0.04f))
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                        Text(listOfNotNull(story.artist, "${story.plays.value} ${story.plays.unit}").joinToString(", "), Modifier.weight(1f), style = posterText(19.sp, 26.sp, 600))
                        open?.let { Box(Modifier.size(72.dp, 60.dp).clip(CircleShape).background(colors.ink).clickable(it.enabled, it.label, onClick = it.onClick)
                            .semantics { contentDescription = it.label }, Alignment.Center) {
                            CompositionLocalProvider(LocalContentColor provides colors.page) { AppSymbol(UiSymbol.Play, modifier = Modifier.size(30.dp)) }
                        } }
                    }
                }
            }
            is RecapStory.Hour -> {
                PosterLead(story.line)
                PosterClock(story.hours, story.peak, story.picture, colors, shown)
                PosterMiddle((-12).dp) { Text(story.name, style = posterFigure(fitted(story.name, 64.dp, 176.dp), 1f, -0.04f), color = colors.ink, maxLines = 1) }
                PosterFoot(story.days)
            }
            is RecapStory.Share -> Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 72.dp, bottom = 20.dp),
                Arrangement.spacedBy(20.dp), Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f), Alignment.Center) { card(Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(32.dp))) }
                open?.let {
                    Button(it.onClick, Modifier.heightIn(min = 64.dp).widthIn(min = 220.dp), it.enabled, RoundedCornerShape(32.dp),
                        ButtonDefaults.buttonColors(Poster.Orange.shape, Poster.Orange.ink)) { Text(it.label, style = posterText(18.sp, 24.sp, 720)) }
                }
            }
        }
        PosterHead(colors, index, count, stringResource(R.string.ui_music_close), close)
    }
}

private fun Modifier.opens(action: LabeledAction?): Modifier =
    if (action == null) this else clickable(MutableInteractionSource(), ripple(), action.enabled, action.label, onClick = action.onClick)

/** What leaves the app: the same shapes, made to be looked at in a chat. */
@Composable
internal fun PlatformRecapCard(story: RecapStory.Share, modifier: Modifier) {
    val colors = Poster.Orange
    CompositionLocalProvider(LocalContentColor provides colors.ink) {
        Box(modifier.background(colors.page).clipToBounds()) {
            Canvas(Modifier.offset((-120).dp, (-50).dp).requiredSize(630.dp).align(Alignment.TopStart)) {
                drawPath(Path().apply { lobed(9, 0.09f, size.minDimension / 2, center) }, colors.shape)
            }
            Text(story.title, Modifier.padding(start = 24.dp, top = 28.dp), style = posterText(20.sp, 24.sp, 740))
            Text(story.time.total.value, Modifier.padding(start = 14.dp, top = 88.dp), maxLines = 1, softWrap = false, style = posterFigure(fitted(story.time.total.value, 200.dp, 362.dp), 0.9f))
            Text(story.time.total.unit, Modifier.padding(start = 24.dp, top = 284.dp), style = posterText(26.sp, 32.sp, 720))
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
        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = posterText(26.sp, 30.sp, 780))
        Text(detail, style = posterText(16.sp, 22.sp, 600))
    }
}
