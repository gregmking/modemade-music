package com.gregmking.modemade.music.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.R
import kotlinx.coroutines.delay

/** A short message about something that just happened, with an optional way to take it back. */
internal class MusicNotice(val text: String, val undo: (() -> Unit)? = null, val unlikedId: Long? = null)

/** The one message on screen. A newer one replaces it, since an old Undo is easy to misread. */
@Stable
internal class MusicNotices {
    var current by mutableStateOf<MusicNotice?>(null)
        private set
    fun show(notice: MusicNotice) { current = notice }
    fun show(text: String) = show(MusicNotice(text))
    fun dismiss() { current = null }
}

internal val LocalMusicNotices = staticCompositionLocalOf<MusicNotices?> { null }

/** Takes the message away in time, allowing for the longer reading time set in Accessibility. */
@Composable
internal fun MusicNoticeTimeout(notices: MusicNotices) {
    val notice = notices.current
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        val usual = if (notice.undo == null) SHORT_MS else UNDO_MS
        delay(accessibility?.calculateRecommendedTimeoutMillis(usual, containsIcons = true, containsText = true,
            containsControls = notice.undo != null) ?: usual)
        if (notices.current === notice) notices.dismiss()
    }
}

/**
 * Draws the current message. Whatever is in front draws it: the library above its mini player,
 * the player, search or an open panel.
 */
@Composable
internal fun MusicNoticeBar(modifier: Modifier = Modifier) {
    val notices = LocalMusicNotices.current ?: return
    val notice = notices.current ?: return
    AppSurface(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), SurfaceTone.Raised) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AppText(notice.text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, TextRole.Supporting)
            notice.undo?.let { undo ->
                AppButton(stringResource(R.string.ui_parity_undo), { notices.dismiss(); undo() }, kind = ButtonKind.Text)
            }
            PlatformMusicIcon(UiSymbol.Close, stringResource(R.string.ui_music_close), onClick = notices::dismiss)
        }
    }
}

private const val SHORT_MS = 4_000L
private const val UNDO_MS = 10_000L
