package com.gregmking.modemade.music.ui.parity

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
import com.gregmking.modemade.music.OFFERS_WALLPAPER_COLORS
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.selectedSkinNotices
import com.gregmking.modemade.music.ui.MusicModalPanel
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
        endOfSong -> stringResource(R.string.ui_parity_sleep_end_status)
        endsAt > 0L -> stringResource(R.string.ui_parity_sleep_countdown,
            String.format(locale, "%d:%02d", remaining / 60L, remaining % 60L))
        else -> stringResource(R.string.ui_parity_sleep_description)
    }
    // Screen readers get the actual deadline only when the timer changes, not every tick.
    val announcement = if (endsAt > 0L) stringResource(R.string.ui_parity_sleep_deadline,
        DateFormat.getTimeFormat(context).format(Date(endsAt))) else status
    val labels = listOf(
        15 to pluralStringResource(R.plurals.ui_parity_minutes, 15, 15),
        30 to pluralStringResource(R.plurals.ui_parity_minutes, 30, 30),
        45 to pluralStringResource(R.plurals.ui_parity_minutes, 45, 45),
        60 to stringResource(R.string.ui_parity_hour),
        -1 to stringResource(R.string.ui_parity_sleep_end),
    )
    MusicModalPanel(stringResource(R.string.ui_parity_sleep_timer), onDismiss) {
        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("status") {
                PlatformSleepStatus(status, timerOn, Modifier.clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite; contentDescription = announcement
                })
            }
            if (endsAt > 0L) item("extend") {
                AppActionPair(
                    LabeledAction(stringResource(R.string.ui_parity_sleep_extend, 5), { haptic(UiHaptic.Select); setTimer(-5) }),
                    LabeledAction(stringResource(R.string.ui_parity_sleep_extend, 15), { haptic(UiHaptic.Select); setTimer(-15) }),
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
                AppButton(stringResource(R.string.ui_parity_sleep_off), { setTimer(0); onDismiss() },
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
    val count = if (lyricsOnline != null) 3 else 2
    PlatformMusicSection(stringResource(R.string.ui_parity_playback))
    AppListGroup {
        AppToggle(stringResource(R.string.ui_parity_normalization), normalizationEnabled, setNormalization,
            detail = stringResource(R.string.ui_parity_normalization_description), groupPosition = GroupPosition(0, count),
            leading = { AppSettingIcon(UiSymbol.Volume, SettingTone.Warm) })
        AppContentRow(GroupPosition(1, count)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Modemade.tokens.spacing.iconGap)) {
                    AppSettingIcon(UiSymbol.Songs, SettingTone.Warm)
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            AppText(stringResource(R.string.ui_parity_crossfade), Modifier.weight(1f), TextRole.RowTitle)
                            AppText(if (shown == 0) stringResource(R.string.ui_parity_off) else pluralStringResource(R.plurals.ui_parity_seconds, shown, shown),
                                role = TextRole.Numeric, tone = TextTone.Accent)
                        }
                        AppText(stringResource(R.string.ui_parity_crossfade_description), role = TextRole.Supporting, tone = TextTone.Secondary)
                    }
                }
                // Commit-only setting interaction. Preview updates the display without launching
                // a DataStore write per pixel; accessibility announces actual seconds, not percent.
                AppSeekBar(position = { value / 12f }, label = stringResource(R.string.ui_parity_crossfade),
                    onCommit = { setCrossfade((it * 12f).roundToInt().coerceIn(0,12)) },
                    onPreviewChange = { preview = it }, positionLabel = {
                        val seconds = (it * 12f).roundToInt()
                        if (seconds == 0) resources.getString(R.string.ui_parity_off)
                        else resources.getQuantityString(R.plurals.ui_parity_seconds, seconds, seconds)
                    })
            }
        }
        if (lyricsOnline != null) AppToggle(stringResource(R.string.ui_parity_lyrics_online), lyricsOnline, setLyricsOnline,
            detail = stringResource(R.string.ui_parity_lyrics_online_privacy), groupPosition = GroupPosition(2, count),
            leading = { AppSettingIcon(UiSymbol.Lyrics, SettingTone.Warm) })
    }
    MusicEqualizerAction(audioSessionId)
}

@Composable
internal fun MusicThemePreferences(
    mode: ThemeMode, onMode: (ThemeMode) -> Unit,
    wallpaperColors: Boolean?, defaultWallpaperColors: Boolean, onWallpaperColors: (Boolean?) -> Unit,
) {
    PlatformMusicSection(stringResource(R.string.ui_parity_appearance))
    AppListGroup {
        AppContentRow(GroupPosition(0, if (OFFERS_WALLPAPER_COLORS) 2 else 1)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppText(stringResource(R.string.ui_parity_theme), role = TextRole.RowTitle)
                AppThemePreview(
                    mode = mode,
                    onMode = onMode,
                    labels = listOf(
                        stringResource(R.string.ui_parity_theme_system),
                        stringResource(R.string.ui_parity_theme_light),
                        stringResource(R.string.ui_parity_theme_dark),
                    ),
                )
            }
        }
        if (OFFERS_WALLPAPER_COLORS) AppToggle(stringResource(R.string.ui_parity_wallpaper_colors), wallpaperColors ?: defaultWallpaperColors,
            { onWallpaperColors(it) }, groupPosition = GroupPosition(1, 2), leading = { AppSettingIcon(UiSymbol.Palette, SettingTone.Accent) })
    }
    if (OFFERS_WALLPAPER_COLORS && wallpaperColors != null) AppButton(stringResource(R.string.ui_parity_skin_default), { onWallpaperColors(null) }, kind = ButtonKind.Text)
}

/** Android manages effects for this actual Media3 session; hide the control if there is no handler. */
@Composable
internal fun MusicEqualizerAction(audioSessionId: Int) {
    val context = LocalContext.current
    var failed by remember(audioSessionId) { mutableStateOf(false) }
    val intent = remember(context, audioSessionId) {
        Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
    }
    val available = remember(context, audioSessionId) { audioSessionId > 0 && intent.resolveActivity(context.packageManager) != null }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    if (available) {
        AppListRow(stringResource(R.string.ui_parity_equalizer), leading = { AppSettingIcon(UiSymbol.Equalizer, SettingTone.Warm) },
            trailing = { AppSymbol(UiSymbol.ChevronRight) }, onClick = {
                failed = try { launcher.launch(intent); false } catch (_: ActivityNotFoundException) { true } catch (_: SecurityException) { true }
            })
        if (failed) AppText(stringResource(R.string.ui_parity_equalizer_unavailable), role = TextRole.Supporting, tone = TextTone.Error)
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
        text == null -> AppStatus(StatusKind.Loading, stringResource(R.string.ui_parity_notices_loading))
        text.isNullOrBlank() -> AppStatus(StatusKind.Error, stringResource(R.string.ui_parity_notices_unavailable))
        else -> SelectionContainer { AppText(text.orEmpty(), Modifier.fillMaxWidth().padding(16.dp), TextRole.Body) }
    }
}
