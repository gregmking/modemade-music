package com.gregmking.modemade.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.oneui.OneUiSky
import com.gregmking.modemade.design.oneui.OneUiStoryButton
import com.gregmking.modemade.design.oneui.OneUiStoryPage
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.pages.RecapFigure
import com.gregmking.modemade.music.ui.pages.RecapStory

private val CoverShape = RoundedCornerShape(34.dp)

private val RecapStory.sky: OneUiSky
    get() = when (this) {
        is RecapStory.Time -> OneUiSky.Ember
        is RecapStory.Artist -> OneUiSky.Blue
        is RecapStory.Album -> OneUiSky.Green
        is RecapStory.Song -> OneUiSky.Rose
        is RecapStory.Hour -> OneUiSky.Dusk
        is RecapStory.Share -> OneUiSky.Violet
    }

@Composable
internal fun PlatformRecapPage(story: RecapStory, index: Int, count: Int, year: Int, shown: () -> Float, open: LabeledAction?, close: () -> Unit,
    card: @Composable (Modifier) -> Unit) = OneUiStoryPage(story.sky, index, count, stringResource(R.string.ui_music_close), close) {
    Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 72.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (story is RecapStory.Share) Box(Modifier.weight(1f), Alignment.Center) { card(Modifier.aspectRatio(9f / 16f).clip(CoverShape)) }
        // Scrolls where large text needs more than the page.
        else Box(Modifier.weight(1f), Alignment.Center) { Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            when (story) {
                is RecapStory.Time -> {
                    Said(year.toString())
                    Figure(story.total.value, 120.dp, Modifier.rising(shown).padding(vertical = 12.dp))
                    Said(story.line)
                    story.busiestLine?.let { Said(it, Modifier.padding(top = 32.dp)) }
                }
                is RecapStory.Artist -> Pictured(story.line, story.artwork, story.name, null, story.total, shown, UiSymbol.Artists)
                is RecapStory.Album -> Pictured(story.line, story.artwork, story.title, story.artist, story.plays, shown)
                is RecapStory.Song -> Pictured(story.line, story.artwork, story.title, story.artist, story.plays, shown)
                is RecapStory.Hour -> {
                    Said(story.line)
                    Figure(story.name, 84.dp, Modifier.padding(top = 12.dp, bottom = 28.dp).semantics { heading() })
                    Hours(story, shown)
                    Said(story.days, Modifier.padding(top = 32.dp))
                }
                is RecapStory.Share -> Unit
            }
        } }
        // The sign says what kind of thing the button does: it plays, sends, or opens a page.
        open?.let {
            OneUiStoryButton(when (story) {
                is RecapStory.Song -> it.copy(icon = { AppSymbol(UiSymbol.Play, modifier = Modifier.size(20.dp)) })
                is RecapStory.Share -> it.copy(icon = { AppSymbol(UiSymbol.Share, modifier = Modifier.size(20.dp)) })
                else -> it
            }, Modifier.padding(top = 20.dp))
        }
    }
}

private fun Modifier.rising(shown: () -> Float) = graphicsLayer { alpha = shown(); translationY = (1 - shown()) * 24.dp.toPx() }

@Composable
private fun Dp.asText(): TextUnit = with(LocalDensity.current) { toSp() }

@Composable
private fun bold(size: TextUnit): TextStyle = Modemade.tokens.typography.hero.copy(fontSize = size, lineHeight = size * 1.1f, letterSpacing = size * -0.02f)

@Composable
private fun Said(text: String, modifier: Modifier = Modifier) =
    AppStyledText(text, Modemade.tokens.typography.body.copy(fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold), modifier, Color.White, align = TextAlign.Center)

/** As large as [most] allows, and smaller where the number is long. */
@Composable
private fun Figure(text: String, most: Dp, modifier: Modifier = Modifier) =
    AppStyledText(text, bold(minOf(most, 334.dp / (text.length * 0.62f).coerceAtLeast(1f)).asText()), modifier, Color.White, align = TextAlign.Center, maxLines = 1)

/** What was played most, with its picture, and how much. */
@Composable
private fun Pictured(line: String, artwork: String?, name: String, by: String?, much: RecapFigure, shown: () -> Float, symbol: UiSymbol = UiSymbol.Albums) {
    Said(line)
    MusicArtwork(artwork, Modifier.rising(shown).padding(vertical = 26.dp).size(230.dp).clip(if (symbol == UiSymbol.Artists) CircleShape else CoverShape), symbol, name)
    AppStyledText(name, bold(if (name.length > 24) 26.sp else 34.sp), Modifier.semantics { heading() }, Color.White, align = TextAlign.Center, maxLines = 2)
    by?.let { Said(it, Modifier.padding(top = 4.dp)) }
    Figure(much.value, 64.dp, Modifier.padding(top = 20.dp))
    Said(much.unit)
}

/** A day as 24 round bars. */
@Composable
private fun Hours(story: RecapStory.Hour, shown: () -> Float) =
    Row(Modifier.fillMaxWidth().height(150.dp).clearAndSetSemantics { contentDescription = story.picture }, Arrangement.spacedBy(4.dp), Alignment.Bottom) {
        story.hours.forEachIndexed { hour, much ->
            Box(Modifier.weight(1f).fillMaxHeight(much.coerceAtLeast(0.06f)).graphicsLayer { scaleY = shown(); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                .background(Color.White.copy(alpha = if (hour == story.peak) 1f else 0.4f), CircleShape))
        }
    }

/** What leaves the app: the same sky, and what the year came to. */
@Composable
internal fun PlatformRecapCard(story: RecapStory.Share, modifier: Modifier) = Column(
    modifier.then(with(OneUiSky.Violet) { Modifier.sky(dark = false) }).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Said(story.title)
    Column(Modifier.weight(1f), Arrangement.Center, Alignment.CenterHorizontally) {
        Figure(story.time.total.value, 120.dp)
        Said(story.time.total.unit)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
        story.artist?.let { Pick(it.name, it.time, Modifier.weight(1f)) { place -> MusicArtwork(it.artwork, place.clip(CircleShape), UiSymbol.Artists, it.name) } }
        story.album?.let { Pick(it.title, "${it.plays.value} ${it.plays.unit}", Modifier.weight(1f)) { place -> MusicArtwork(it.artwork, place.clip(RoundedCornerShape(26.dp)), title = it.title) } }
    }
}

@Composable
private fun Pick(name: String, detail: String, modifier: Modifier, picture: @Composable (Modifier) -> Unit) = Column(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
    picture(Modifier.padding(bottom = 8.dp).size(132.dp))
    AppStyledText(name, bold(20.sp).copy(lineHeight = 25.sp), color = Color.White, align = TextAlign.Center, maxLines = 2)
    Said(detail)
}
