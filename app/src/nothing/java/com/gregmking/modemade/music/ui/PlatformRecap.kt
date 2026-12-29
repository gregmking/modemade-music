package com.gregmking.modemade.music.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.modemade.design.api.AppButton
import com.gregmking.modemade.design.api.AppIconButton
import com.gregmking.modemade.design.api.AppListGroup
import com.gregmking.modemade.design.api.AppListRow
import com.gregmking.modemade.design.api.GroupPosition
import com.gregmking.modemade.design.nothing.NothingFigure
import com.gregmking.modemade.design.nothing.NothingHourDots
import com.gregmking.modemade.design.nothing.NothingYearDots
import com.gregmking.modemade.design.api.AppPlayButton
import com.gregmking.modemade.design.api.AppStyledText
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.parity.RecapStory
import androidx.compose.ui.res.stringResource

private val COVER = RoundedCornerShape(16.dp)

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
                NothingYearDots(story.days, story.busiest, story.picture, shown = shown)
                Spacer(Modifier.weight(1f))
                NothingFigure(story.total.value, 172.dp)
                Foot(story.total.unit.capitalized()) {
                    if (story.busiestDay != null) { RedDot(10.dp); AppStyledText("${story.busiestDay}, ${story.busiestTime}", type.body) }
                }
            }
            is RecapStory.Artist -> {
                Spacer(Modifier.height(18.dp))
                AppStyledText(story.name, serif(fittedWords(story.name, 48.dp)), Modifier.opens(open).semantics { heading() }, maxLines = 3)
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.Bottom) {
                    NothingFigure(story.total.value, 160.dp, Modifier.weight(1f, fill = false))
                    AppStyledText(story.total.unit.capitalized(), strong(), Modifier.padding(start = 16.dp))
                }
                Spacer(Modifier.height(36.dp))
                AppListGroup {
                    story.ranked.forEachIndexed { i, (name, time) ->
                        AppListRow(name, trailingText = time, leading = { AppStyledText("${i + 1}", type.body, color = Modemade.tokens.colors.secondaryText) },
                            groupPosition = GroupPosition(i, story.ranked.size))
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
            is RecapStory.Album -> Work(story.title, story.artist, story.artwork, story.plays.value, story.plays.unit, story.time, open, play = false)
            is RecapStory.Song -> Work(story.title, story.artist, story.artwork, story.plays.value, story.plays.unit, story.time, open, play = true)
            is RecapStory.Hour -> {
                Spacer(Modifier.height(18.dp))
                NothingHourDots(story.hours, story.peak, story.picture, Modifier.height(306.dp), shown)
                Spacer(Modifier.weight(1f))
                NothingFigure(story.name, 172.dp)
                Spacer(Modifier.height(20.dp))
                AppStyledText(story.days, type.body.copy(fontSize = 18.sp, lineHeight = 26.sp))
                Foot(story.label) { AppStyledText(story.time, type.numeric.copy(fontSize = 16.sp)) }
            }
            is RecapStory.Share -> {
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) {
                    card(Modifier.aspectRatio(9f / 16f).clip(COVER).border(1.dp, Modemade.tokens.colors.line, COVER))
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
    AppStyledText(title, serif(fittedWords(title, 40.dp)), Modifier.semantics { heading() }, maxLines = 2)
    artist?.let { AppStyledText(it, Modemade.tokens.typography.body, Modifier.padding(top = 6.dp), Modemade.tokens.colors.secondaryText) }
    Spacer(Modifier.weight(1f))
    NothingFigure(value, 220.dp)
    Foot(unit.capitalized()) { AppStyledText(time, Modemade.tokens.typography.body.copy(fontFamily = Modemade.tokens.typography.numeric.fontFamily)) }
}

@Composable
private fun Foot(label: String, end: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        AppStyledText(label, strong())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { end() }
    }
}

@Composable
private fun RedDot(size: Dp) = Box(Modifier.size(size).background(Modemade.tokens.colors.now, CircleShape))

private fun String.capitalized() = replaceFirstChar { it.titlecase() }

private fun Modifier.opens(action: LabeledAction?): Modifier =
    if (action == null) this else clickable(action.enabled, action.label, onClick = action.onClick)

/** What leaves the app: the year and four facts. */
@Composable
internal fun PlatformRecapCard(story: RecapStory.Share, modifier: Modifier) {
    val type = Modemade.tokens.typography
    Column(modifier.background(Modemade.tokens.colors.page).padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.SpaceBetween) {
            AppStyledText(story.year.toString(), type.numeric)
            AppStyledText(stringResource(R.string.ui_recap_share_days, story.time.days.size), type.numeric)
        }
        Spacer(Modifier.height(18.dp))
        NothingYearDots(story.time.days, story.time.busiest, story.time.picture, columns = 21, across = 16.1.dp, down = 20.2.dp, largest = 16.dp)
        Spacer(Modifier.weight(1f))
        val facts = listOfNotNull(story.time.total.let { it.value to it.unit.capitalized() }, story.artist?.let { it.ranked.first().second to it.name },
            story.album?.let { it.plays.value to it.title }, story.time.busiestDay?.let { story.time.busiestTime.orEmpty() to it })
        facts.chunked(2).forEachIndexed { row, pair ->
            Row(Modifier.fillMaxWidth().height(100.dp), Arrangement.spacedBy(20.dp)) {
                pair.forEachIndexed { i, (value, label) ->
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.height(58.dp).padding(bottom = 4.dp), Alignment.BottomStart) { NothingFigure(value, 44.dp) }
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
