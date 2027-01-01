package com.gregmking.modemade.music.ui.pages

import com.gregmking.modemade.music.ui.PlatformWays
import com.gregmking.modemade.music.ui.leadsOn

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.selectedSkinNotices
import com.gregmking.modemade.music.ui.MusicModalPanel
import com.gregmking.modemade.music.ui.MusicPanelLoading
import com.gregmking.modemade.music.ui.PlatformMusicSection
import com.gregmking.modemade.music.ui.PlatformSleepStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Date
import kotlin.math.roundToInt

/**
 * The service owns the timer and its deadline. The visual countdown is a clock display,
 * never a second timer or a command that could stop playback independently of the session.
 */
@Composable
internal fun MusicSleepTimerPanel(
    endsAt: Long, endOfSong: Boolean, timerOn: Boolean,
    setTimer: (Int) -> Unit, onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalResources.current.configuration.locales[0]
    val haptic = rememberUiHaptics()
    val now by produceState(System.currentTimeMillis(), endsAt) {
        if (endsAt > 0L) while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val remaining = ((endsAt - now).coerceAtLeast(0L) + 999L) / 1000L
    val status = when {
        endOfSong -> stringResource(R.string.ui_sleep_end_status)
        endsAt > 0L -> stringResource(R.string.ui_sleep_countdown,
            String.format(locale, "%d:%02d", remaining / 60L, remaining % 60L))
        else -> null
    }
    // Screen readers get the actual deadline only when the timer changes, not every tick.
    val announcement = if (endsAt > 0L) stringResource(R.string.ui_sleep_deadline,
        DateFormat.getTimeFormat(context).format(Date(endsAt))) else status
    val labels = listOf(
        15 to pluralStringResource(R.plurals.ui_minutes, 15, 15),
        30 to pluralStringResource(R.plurals.ui_minutes, 30, 30),
        45 to pluralStringResource(R.plurals.ui_minutes, 45, 45),
        60 to stringResource(R.string.ui_hour),
        -1 to stringResource(R.string.ui_sleep_end),
    )
    MusicModalPanel(stringResource(R.string.ui_sleep_timer), onDismiss) {
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status != null) item("status") {
                PlatformSleepStatus(status, timerOn, Modifier.clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite; contentDescription = announcement ?: status
                })
            }
            if (endsAt > 0L) item("extend") {
                AppActionPair(
                    LabeledAction(stringResource(R.string.ui_sleep_extend, 5), { haptic(UiHaptic.Select); setTimer(-5) }),
                    LabeledAction(stringResource(R.string.ui_sleep_extend, 15), { haptic(UiHaptic.Select); setTimer(-15) }),
                )
            }
            item("choices") {
                AppListGroup {
                    labels.forEachIndexed { i, (minutes, label) ->
                        val selected = minutes == -1 && endOfSong
                        AppListRow(label, selected = selected, trailing = if (selected) ({ AppSymbol(UiSymbol.Check) }) else null,
                            groupPosition = GroupPosition(i, labels.size),
                            onClick = { haptic(UiHaptic.Select); setTimer(minutes); onDismiss() })
                    }
                }
            }
            if (timerOn) item("off") {
                AppButton(stringResource(R.string.ui_sleep_off), { setTimer(0); onDismiss() },
                    Modifier.fillMaxWidth(), kind = ButtonKind.Secondary)
            }
        }
    }
}

/** Settings are passed as persisted model values; no local toggle can masquerade as a backend setting. */
@Composable
internal fun MusicPlaybackPreferences(
    normalizationEnabled: Boolean, setNormalization: (Boolean) -> Unit,
    crossfadeSeconds: Int, setCrossfade: (Int) -> Unit,
    lyricsOnline: Boolean?, setLyricsOnline: (Boolean) -> Unit,
    audioSessionId: Int,
) {
    val resources = LocalResources.current
    var preview by remember { mutableStateOf<Float?>(null) }
    val value = crossfadeSeconds.coerceIn(0, 12)
    val shown = preview?.let { (it * 12f).roundToInt() } ?: value
    val equalizer = rememberEqualizerIntent(audioSessionId)
    var equalizerFailed by remember(audioSessionId) { mutableStateOf(false) }
    val openEqualizer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val count = 2 + (if (lyricsOnline != null) 1 else 0) + (if (equalizer != null) 1 else 0)
    PlatformMusicSection(stringResource(R.string.ui_playback))
    AppListGroup {
        AppToggle(stringResource(R.string.ui_normalization), normalizationEnabled, setNormalization,
            detail = stringResource(R.string.ui_normalization_description), groupPosition = GroupPosition(0, count),
            leading = { AppSettingIcon(UiSymbol.Volume, SettingTone.Warm) })
        AppContentRow(GroupPosition(1, count)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Modemade.tokens.spacing.iconGap)) {
                    AppSettingIcon(UiSymbol.Songs, SettingTone.Warm)
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(stringResource(R.string.ui_crossfade), Modifier.weight(1f), TextRole.RowTitle)
                            AppText(if (shown == 0) stringResource(R.string.ui_off) else pluralStringResource(R.plurals.ui_seconds, shown, shown),
                                role = TextRole.Numeric, tone = TextTone.Accent)
                        }
                        AppText(stringResource(R.string.ui_crossfade_description), role = TextRole.Supporting, tone = TextTone.Secondary)
                    }
                }
                // Commit-only setting interaction. Preview updates the display without launching
                // a DataStore write per pixel; accessibility announces actual seconds, not percent.
                AppValueBar(position = { value / 12f }, label = stringResource(R.string.ui_crossfade),
                    onCommit = { setCrossfade((it * 12f).roundToInt().coerceIn(0,12)) },
                    onPreviewChange = { preview = it }, positionLabel = {
                        val seconds = (it * 12f).roundToInt()
                        if (seconds == 0) resources.getString(R.string.ui_off)
                        else resources.getQuantityString(R.plurals.ui_seconds, seconds, seconds)
                    })
            }
        }
        if (lyricsOnline != null) AppToggle(stringResource(R.string.ui_lyrics_online), lyricsOnline, setLyricsOnline,
            detail = stringResource(R.string.ui_lyrics_online_privacy), groupPosition = GroupPosition(2, count),
            leading = { AppSettingIcon(UiSymbol.Lyrics, SettingTone.Warm) })
        if (equalizer != null) AppListRow(stringResource(R.string.ui_equalizer),
            leading = { AppSettingIcon(UiSymbol.Equalizer, SettingTone.Warm) },
            trailing = leadsOn, groupPosition = GroupPosition(count - 1, count), onClick = {
                equalizerFailed = try { openEqualizer.launch(equalizer); false } catch (_: ActivityNotFoundException) { true } catch (_: SecurityException) { true }
            })
    }
    if (equalizerFailed) AppText(stringResource(R.string.ui_equalizer_unavailable), role = TextRole.Supporting, tone = TextTone.Error)
}

@Composable
internal fun MusicThemePreferences(
    mode: ThemeMode, onMode: (ThemeMode) -> Unit,
) {
    if (PlatformWays.themeHeading) PlatformMusicSection(stringResource(R.string.ui_appearance))
    else Spacer(Modifier.height(4.dp))
    AppListGroup {
        AppContentRow(GroupPosition(0, 1)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.ui_theme), role = TextRole.RowTitle)
                AppThemePreview(
                    mode = mode,
                    onMode = onMode,
                    labels = listOf(
                        stringResource(R.string.ui_theme_system),
                        stringResource(R.string.ui_theme_light),
                        stringResource(R.string.ui_theme_dark),
                    ),
                )
            }
        }
    }
}

/** Android manages effects for this actual Media3 session; null if there is no handler, so that the control is hidden. */
@Composable
private fun rememberEqualizerIntent(audioSessionId: Int): Intent? {
    val context = LocalContext.current
    return remember(context, audioSessionId) {
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            .takeIf { audioSessionId > 0 && it.resolveActivity(context.packageManager) != null }
    }
}

/** Exact license resources of the compiled skin, never the opposite flavor. */
@Composable
internal fun MusicNoticesContent() {
    val context = LocalContext.current
    val text by produceState<String?>(null, context) {
        value = withContext(Dispatchers.IO) { runCatching { selectedSkinNotices(context) }.getOrDefault("") }
    }
    when {
        text == null -> MusicPanelLoading(stringResource(R.string.ui_notices_loading))
        text.isNullOrBlank() -> AppStatus(StatusKind.Error, stringResource(R.string.ui_notices_unavailable))
        else -> SelectionContainer { AppText(text.orEmpty(), Modifier.fillMaxWidth().padding(16.dp), TextRole.Body) }
    }
}
