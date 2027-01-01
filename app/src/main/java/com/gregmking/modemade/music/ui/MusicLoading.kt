package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.AppBusyMark
import com.gregmking.modemade.design.api.AppLoading
import com.gregmking.modemade.design.api.AppLoadingPage
import com.gregmking.modemade.design.api.AppSettingBadge
import com.gregmking.modemade.design.api.AppSymbol
import com.gregmking.modemade.design.api.EmptyScene
import com.gregmking.modemade.design.api.LoadingStage
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.SettingTone
import com.gregmking.modemade.design.api.UiSlot
import com.gregmking.modemade.design.api.UiSymbol
import com.gregmking.modemade.design.api.ink
import com.gregmking.modemade.design.api.rememberLoadingStage
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.presentation.MusicScanUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How far the current scan is. Only what shows it reads it, so that a count doesn't redraw whole pages. */
internal val LocalMusicScan = staticCompositionLocalOf<StateFlow<MusicScanUi>> { MutableStateFlow(MusicScanUi.Idle) }

/** A scan in one line, for beside the count of what is there already. */
internal class ScanLine(val label: String, val progress: () -> Float)

/** Null while nothing is scanned, and for a scan over before anyone could read about it. */
@Composable
internal fun scanLine(): ScanLine? {
    val scan by LocalMusicScan.current.collectAsStateWithLifecycle()
    val stage = rememberLoadingStage(scan == MusicScanUi.Idle)
    var last by remember { mutableStateOf(scan) }
    if (scan != MusicScanUi.Idle && last != scan) last = scan
    if (stage != LoadingStage.Shown) return null
    return when (val now = last) {
        MusicScanUi.Idle -> null
        is MusicScanUi.Tags -> ScanLine(stringResource(R.string.ui_music_scan_tags, now.done, now.total)) { share(now.done, now.total) }
        is MusicScanUi.Artwork -> ScanLine(stringResource(R.string.ui_music_scan_artwork, now.done, now.total)) { share(now.done, now.total) }
    }
}

private fun share(done: Int, total: Int) = if (total > 0) done / total.toFloat() else 0f

/** The first look at the music on the phone: the songs fill the picture, and then the library is set up from them. */
@Composable
internal fun MusicImportPage() {
    val scan by LocalMusicScan.current.collectAsStateWithLifecycle()
    val reading = (scan as? MusicScanUi.Tags)?.takeIf { it.done < it.total }
    AppLoadingPage(
        stringResource(when {
            scan == MusicScanUi.Idle -> R.string.ui_music_loading
            reading != null -> R.string.ui_music_import_reading
            else -> R.string.ui_music_import_ending
        }),
        // An empty second line keeps its place, so the picture doesn't move when the count comes.
        detail = when {
            scan == MusicScanUi.Idle -> ""
            reading != null -> stringResource(R.string.ui_music_import_count, reading.done, reading.total)
            else -> stringResource(R.string.ui_music_import_almost)
        },
        progress = { if (scan == MusicScanUi.Idle) 0f else reading?.let { share(it.done, it.total) } ?: 1f },
        wait = false,
    )
}

/** Waiting for part of a list, in the middle of what the list has left. */
@Composable
internal fun LazyItemScope.MusicListLoading(title: String, scene: EmptyScene = EmptyScene.Library) =
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // At least this high, and higher where the words need it.
        Spacer(Modifier.fillParentMaxHeight(0.6f))
        AppLoading(title, Modifier.padding(vertical = 24.dp), scene = scene)
    }

/** Waiting inside a panel, which is only as high as what is in it. */
@Composable
internal fun MusicPanelLoading(title: String) = AppLoading(title, Modifier.fillMaxWidth().padding(vertical = 32.dp))

/** A setting's icon, which gives way to a sign that it is being carried out. See [musicSettingEnd] for rows without icons. */
@Composable
internal fun MusicSettingIcon(symbol: UiSymbol, tone: SettingTone, busy: Boolean, progress: (() -> Float)? = null) =
    AppSettingBadge(tone) { if (busy) AppBusyMark(progress = progress, size = 20.dp, color = Modemade.ink) else AppSymbol(symbol) }

/** The same sign at the end of the row, where a setting has no icon to take the place of. */
internal fun musicSettingEnd(busy: Boolean, progress: (() -> Float)? = null): UiSlot? =
    if (PlatformWays.settingIcons || !busy) null else ({ AppBusyMark(progress = progress, size = 20.dp) })
