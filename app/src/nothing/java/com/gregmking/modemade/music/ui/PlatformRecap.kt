package com.gregmking.modemade.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppPlayButton
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.parity.RecapStory
import androidx.compose.ui.res.stringResource
import kotlin.math.sqrt

private val COVER = RoundedCornerShape(2.dp)

@Composable
private fun mono(size: Dp, tight: Float = -0.08f): TextStyle = with(LocalDensity.current) {
    Modemade.tokens.typography.readout.copy(fontSize = size.toSp(), lineHeight = size.toSp() * 0.87f, letterSpacing = size.toSp() * tight)
}
private fun fitted(text: String, most: Dp, width: Dp = 342.dp): Dp = minOf(most, width / (text.length * 0.53f).coerceAtLeast(1f))
private fun fittedWords(text: String, most: Dp): Dp = minOf(if (text.length > 24) most * 0.6f else if (text.length > 16) most * 0.8f else most,
    342.dp / (text.split(' ', '-').maxOf { it.length } * 0.5f).coerceAtLeast(1f))

@Composable
internal fun PlatformRecapPage(story: RecapStory, index: Int, count: Int, year: Int, shown: () -> Float, open: LabeledAction?, close: () -> Unit,
    card: @Composable (Modifier) -> Unit) {
    val type = Modemade.tokens.typography
    Column(Modifier.fillMaxSize().background(Modemade.tokens.colors.page).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            AppStyledText(year.toString(), type.numeric)
            AppIconButton(UiSymbol.Close, stringResource(R.string.ui_music_close), close, filled = true)
        }
        when (story) {
            is RecapStory.Time -> {
                Spacer(Modifier.height(10.dp))
                Days(story, 17, 20.dp, 20.4.dp, 20.dp, shown, Modifier.fillMaxWidth())
                Spacer(Modifier.weight(1f))
                AppStyledText(story.total.value, mono(fitted(story.total.value, 172.dp)), Modifier.offset(x = (-8).dp), maxLines = 1, spill = true)
                Foot(story.total.unit.capitalized()) {
                    if (story.busiestDay != null) { RedDot(10.dp); AppStyledText("${story.busiestDay}, ${story.busiestTime}", type.body) }
                }
            }
            is RecapStory.Artist -> {
                Spacer(Modifier.height(18.dp))
                AppStyledText(story.name, serif(fittedWords(story.name, 84.dp)), Modifier.opens(open).semantics { heading() }, maxLines = 3)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    AppStyledText(story.total.value, mono(fitted(story.total.value, 196.dp, 260.dp)), Modifier.offset(x = (-10).dp), maxLines = 1, spill = true)
                    AppStyledText(story.total.unit.capitalized(), strong(), Modifier.padding(start = 12.dp, bottom = 12.dp))
                }
                Spacer(Modifier.height(36.dp))
                story.ranked.forEachIndexed { i, (name, time) ->
                    Rule(i == 0)
                    Row(Modifier.fillMaxWidth().heightIn(min = 55.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppStyledText("${i + 1}", type.numeric, Modifier.width(40.dp), Modemade.tokens.colors.secondaryText)
                        AppStyledText(name, type.body.copy(fontSize = 18.sp, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal), Modifier.weight(1f), maxLines = 1)
                        AppStyledText(time, type.numeric.copy(fontSize = 16.sp), Modifier.padding(start = 12.dp))
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
            is RecapStory.Album -> Work(story.title, story.artist, story.artwork, story.plays.value, story.plays.unit, story.time, open, play = false)
            is RecapStory.Song -> Work(story.title, story.artist, story.artwork, story.plays.value, story.plays.unit, story.time, open, play = true)
            is RecapStory.Hour -> {
                Spacer(Modifier.height(18.dp))
                Hours(story, shown, Modifier.fillMaxWidth().height(306.dp))
                Spacer(Modifier.weight(1f))
                AppStyledText(story.name, mono(fitted(story.name, 172.dp)), Modifier.offset(x = (-8).dp), maxLines = 1, spill = true)
                Spacer(Modifier.height(20.dp))
                AppStyledText(story.days, type.body.copy(fontSize = 18.sp, lineHeight = 26.sp))
                Foot(story.label) { AppStyledText(story.time, type.numeric.copy(fontSize = 16.sp)) }
            }
            is RecapStory.Share -> {
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) {
                    card(Modifier.aspectRatio(9f / 16f).border(1.dp, Modemade.tokens.colors.line))
                }
                open?.let { AppButton(it.label, it.onClick, Modifier.fillMaxWidth().padding(bottom = 20.dp), enabled = it.enabled) }
            }
        }
    }
}

@Composable private fun strong() = Modemade.tokens.typography.body.copy(fontWeight = FontWeight.SemiBold)

@Composable
private fun serif(size: Dp): TextStyle = with(LocalDensity.current) {
    Modemade.tokens.typography.hero.copy(fontSize = size.toSp(), lineHeight = size.toSp() * 0.97f, letterSpacing = size.toSp() * -0.03f)
}

/** One album or one song, and how often. */
@Composable
private fun ColumnScope.Work(title: String, artist: String?, artwork: String?, value: String, unit: String, time: String, open: LabeledAction?, play: Boolean) {
    Row(Modifier.padding(top = 22.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
        MusicArtwork(artwork, Modifier.size(200.dp).clip(COVER).then(if (play) Modifier else Modifier.opens(open)), title = title)
        if (play && open != null) AppPlayButton(false, open.label, open.onClick, Modifier.size(80.dp), open.enabled, icon = 30.dp)
    }
    Spacer(Modifier.height(20.dp))
    AppStyledText(title, serif(fittedWords(title, 56.dp)), Modifier.semantics { heading() }, maxLines = 2)
    artist?.let { AppStyledText(it, Modemade.tokens.typography.body, Modifier.padding(top = 6.dp), Modemade.tokens.colors.secondaryText) }
    Spacer(Modifier.weight(1f))
    AppStyledText(value, mono(fitted(value, 268.dp)), Modifier.offset(x = (-14).dp), maxLines = 1, spill = true)
    Foot(unit.capitalized()) { AppStyledText(time, Modemade.tokens.typography.body.copy(fontFamily = Modemade.tokens.typography.numeric.fontFamily)) }
}

@Composable
private fun Rule(strong: Boolean = true) = Box(Modifier.fillMaxWidth().height(1.dp).background(if (strong) Modemade.tokens.colors.onPage else Modemade.tokens.colors.line))

@Composable
private fun Foot(label: String, end: @Composable () -> Unit) {
    Spacer(Modifier.height(14.dp))
    Rule()
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        AppStyledText(label, strong())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { end() }
    }
}

@Composable
private fun RedDot(size: Dp) = Box(Modifier.size(size).background(Modemade.tokens.colors.now, CircleShape))

private fun String.capitalized() = replaceFirstChar { it.titlecase() }

private fun Modifier.opens(action: LabeledAction?): Modifier =
    if (action == null) this else clickable(action.enabled, action.label, onClick = action.onClick)

/** The year, a dot a day. The busiest is as large as a dot gets, and the only red one. */
@Composable
private fun Days(story: RecapStory.Time, columns: Int, across: Dp, down: Dp, largest: Dp, shown: () -> Float, modifier: Modifier, ink: Color = Modemade.tokens.colors.onPage) {
    val colors = Modemade.tokens.colors
    val rows = (story.days.size + columns - 1) / columns
    Canvas(modifier.height(down * (rows - 1) + largest).semantics { contentDescription = story.picture }) {
        val x = minOf(across.toPx(), (size.width - largest.toPx()) / (columns - 1))
        val most = largest.toPx() / 2
        // The year fills in from January.
        val upTo = shown() * story.days.size
        story.days.forEachIndexed { day, amount ->
            if (day > upTo) return@forEachIndexed
            val at = Offset(day % columns * x + most, day / columns * down.toPx() + most)
            // By area, so twice the listening looks like twice the dot.
            val radius = if (day == story.busiest) most else most * (0.12f + 0.66f * sqrt(amount ?: 0f))
            drawCircle(if (day == story.busiest) colors.now else if (amount == null) colors.line else ink, radius, at)
        }
    }
}

/** A day, a column of dots an hour. */
@Composable
private fun Hours(story: RecapStory.Hour, shown: () -> Float, modifier: Modifier) {
    val ink = Modemade.tokens.colors.onPage
    val off = Modemade.tokens.colors.line
    Canvas(modifier.semantics { contentDescription = story.picture }) {
        val rows = 20
        val x = size.width / 24
        val y = size.height / rows
        story.hours.forEachIndexed { hour, amount ->
            val lit = if (hour / 24f > shown()) 0 else (amount * rows).toInt().coerceAtLeast(if (amount > 0f) 1 else 0)
            repeat(rows) { row ->
                val on = rows - row <= lit
                drawCircle(if (on) ink else off, if (on) x * (if (hour == story.peak) 0.44f else 0.32f) else x * 0.12f, Offset((hour + 0.5f) * x, (row + 0.5f) * y))
            }
        }
    }
}

/** What leaves the app: the year and four facts. */
@Composable
internal fun PlatformRecapCard(story: RecapStory.Share, modifier: Modifier) {
    val type = Modemade.tokens.typography
    val ink = Modemade.tokens.colors.onPage
    Column(modifier.background(Modemade.tokens.colors.page).padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.SpaceBetween) {
            AppStyledText(story.year.toString(), type.numeric)
            AppStyledText(stringResource(R.string.ui_recap_share_days, story.time.days.size), type.numeric)
        }
        Spacer(Modifier.height(18.dp))
        Days(story.time, 21, 16.1.dp, 20.2.dp, 16.dp, { 1f }, Modifier.fillMaxWidth(), ink)
        Spacer(Modifier.weight(1f))
        val facts = listOfNotNull(story.time.total.let { it.value to it.unit.capitalized() }, story.artist?.let { it.ranked.first().second to it.name },
            story.album?.let { it.plays.value to it.title }, story.time.busiestDay?.let { story.time.busiestTime.orEmpty() to it })
        facts.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().height(100.dp), Arrangement.spacedBy(20.dp)) {
                pair.forEachIndexed { i, (value, label) ->
                    Column(Modifier.weight(1f)) {
                        Rule()
                        Box(Modifier.height(58.dp).padding(bottom = 4.dp), Alignment.BottomStart) { AppStyledText(value, mono(fitted(value, 44.dp, 156.dp), -0.07f), maxLines = 1, spill = true) }
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (label == story.time.busiestDay && row * 2 + i == facts.lastIndex) RedDot(9.dp)
                            AppStyledText(label, type.body.copy(fontSize = 15.sp, lineHeight = 21.sp), color = Modemade.tokens.colors.secondaryText, maxLines = 1)
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
