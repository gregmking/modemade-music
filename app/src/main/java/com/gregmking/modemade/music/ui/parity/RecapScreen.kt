package com.gregmking.modemade.music.ui.parity

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.gregmking.modemade.design.api.AppStatus
import com.gregmking.modemade.design.api.AppLoading
import com.gregmking.modemade.design.api.LabeledAction
import com.gregmking.modemade.design.api.Modemade
import com.gregmking.modemade.design.api.StatusKind
import com.gregmking.modemade.design.api.UiHaptic
import com.gregmking.modemade.design.api.rememberUiHaptics
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import com.gregmking.modemade.music.presentation.MusicStatisticsUiState
import com.gregmking.modemade.music.ui.MusicActions
import com.gregmking.modemade.music.ui.PlatformRecapCard
import com.gregmking.modemade.music.ui.PlatformRecapPage
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The page the story is drawn on: every size in it is measured against this, so it fills any screen. */
private val RECAP_WIDTH = 390.dp
private val RECAP_HEIGHT = 800.dp

@Composable
internal fun MusicRecapScreen(
    state: MusicStatisticsUiState, requestedYear: Int, library: MusicLibraryUiState, playback: PlaybackState,
    basic: MusicActions, actions: MusicParityActions, onMessage: (String) -> Unit,
    openAlbum: (Long) -> Unit = {}, openArtist: (Long) -> Unit = {}, close: () -> Unit = {},
) {
    val summary = state.recap?.takeIf { state.recapYear == requestedYear }
    if (summary == null || summary.isEmpty) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), Alignment.Center) {
            if (summary == null) AppLoading(stringResource(R.string.ui_music_loading_listening))
            else AppStatus(StatusKind.Empty, stringResource(R.string.ui_parity_no_listening))
        }
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = resources.configuration.locales[0]
    val stories = remember(summary, requestedYear, library.tracks, locale) {
        recapStories(summary, requestedYear, library, resources, locale, DateFormat.is24HourFormat(context), LocalDate.now()) { actions.statsArtworkPath(it, true) }
    }
    val pager = rememberPagerState { stories.size }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptic by rememberUpdatedState(rememberUiHaptics())
    val spec by rememberUpdatedState(Modemade.tokens.motion.surfaceSpec)
    val advance: (Int) -> Boolean = remember(pager, scope) { { delta ->
        val target = (pager.targetPage + delta).coerceIn(0, pager.pageCount - 1)
        if (target != pager.targetPage) scope.launch {
            if ((coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) == 0f) pager.scrollToPage(target)
            else pager.animateScrollToPage(target, animationSpec = spec)
        }
        target != pager.currentPage
    } }
    val tap: (Int) -> Unit = remember(advance) { { by -> advance(by); Unit } }
    // However a page was turned, by a tap, a swipe or TalkBack, it's felt once.
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { haptic(UiHaptic.Select) } }

    val card = rememberGraphicsLayer()
    var sharing by remember { mutableStateOf(false) }
    val share = LabeledAction(stringResource(R.string.ui_parity_share_recap), {
        if (!sharing) {
            sharing = true
            scope.launch {
                if (!shareRecapImage(context, card, requestedYear)) onMessage(resources.getString(R.string.ui_parity_share_failed))
                sharing = false
            }
        }
    }, enabled = !sharing)
    val song = summary.topSongs.firstOrNull()?.let { top -> library.tracks.firstOrNull { it.id == top.songId } }
    val album = summary.topAlbums.firstOrNull()?.albumId?.takeIf { id -> library.albums.any { it.id == id } }
    val artist = summary.topArtists.firstOrNull()?.artistId?.takeIf { id -> library.artists.any { it.id == id } }
    val title = stringResource(R.string.ui_parity_recap_year, requestedYear)
    val place = stringResource(R.string.ui_parity_recap_page, pager.currentPage + 1, pager.pageCount)
    val turns = listOf(
        CustomAccessibilityAction(stringResource(R.string.ui_parity_next_card)) { advance(1) },
        CustomAccessibilityAction(stringResource(R.string.ui_parity_previous_card)) { advance(-1) },
    )

    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = title; stateDescription = place; customActions = turns }) {
        val density = LocalDensity.current
        // The whole page grows or shrinks together, so a wide screen gets a poster and not a column of small text.
        val fit = minOf(maxWidth / RECAP_WIDTH, maxHeight / RECAP_HEIGHT)
        CompositionLocalProvider(LocalDensity provides Density(density.density * fit, density.fontScale.coerceIn(0.85f, 1.3f))) {
            HorizontalPager(pager, Modifier.fillMaxSize().recapStoryTaps(rtl, tap)) { index ->
                val story = stories[index]
                val open = when (story) {
                    is RecapStory.Artist -> artist?.let { LabeledAction(stringResource(R.string.ui_parity_go_artist), { openArtist(it) }) }
                    is RecapStory.Album -> album?.let { LabeledAction(stringResource(R.string.ui_parity_go_album), { openAlbum(it) }) }
                    is RecapStory.Song -> song?.let { LabeledAction(stringResource(R.string.ui_parity_play_top_song), { basic.playTrack(it.id, it.albumId) }, playback.connected) }
                    is RecapStory.Share -> share
                    else -> null
                }
                val shown = remember { Animatable(0f) }
                val here = pager.settledPage == index
                // Each page draws itself once, when it's first looked at.
                LaunchedEffect(here) { if (here) shown.animateTo(1f, tween(RECAP_DRAW_MILLIS, easing = LinearEasing)) }
                PlatformRecapPage(story, index, stories.size, requestedYear, { shown.value }, open, close) { fitted ->
                    if (story is RecapStory.Share) RecapCard(story, card, fitted)
                }
            }
        }
    }
}

private const val RECAP_DRAW_MILLIS = 700
private val PICTURE = IntSize(1080, 1920)

/** The shared picture, small enough to fit the page. What's recorded is the picture alone, at its own size. */
@Composable
private fun RecapCard(story: RecapStory.Share, layer: GraphicsLayer, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val fit = maxWidth / RECAP_WIDTH
        CompositionLocalProvider(LocalDensity provides Density(density.density * fit, 1f)) {
            Box(Modifier.fillMaxSize().drawWithContent {
                // Recording changes what `size` says, so it's read first.
                val across = size.width / PICTURE.width
                val down = size.height / PICTURE.height
                layer.record(size = PICTURE) { scale(1 / across, 1 / down, Offset.Zero) { this@drawWithContent.drawContent() } }
                scale(across, down, Offset.Zero) { drawLayer(layer) }
            }) { PlatformRecapCard(story, Modifier.fillMaxSize()) }
        }
    }
}

/** The chooser sends the picture only after the user taps Share. */
private suspend fun shareRecapImage(context: Context, layer: GraphicsLayer, year: Int): Boolean = try {
    val bitmap = layer.toImageBitmap().asAndroidBitmap()
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "recap").apply { mkdirs() }
        val target = File.createTempFile("recap-$year-", ".png", dir)
        try {
            target.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) error("PNG encode") }
            val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
            dir.listFiles()?.filter { it != target && it.lastModified() < cutoff }?.forEach { it.delete() }
            target
        } catch (e: Exception) { target.delete(); throw e }
    }
    val title = context.getString(R.string.ui_parity_recap_year, year)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newUri(context.contentResolver, title, uri) }
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    true
} catch (e: CancellationException) { throw e } catch (_: Exception) { false }

/** Logical leading third moves back; remainder advances, mirroring the physical hit region in RTL. */
internal fun recapTapDelta(x:Float,width:Float,rtl:Boolean):Int {
    val logical = if(rtl) width-x else x
    return if(logical<width/3f)-1 else 1
}

/** Observe only unconsumed short single-finger taps after children and scrollable parents.
 * Do not consume pointer-down, drag, or child button events. TalkBack turns pages with the story's
 * own actions; horizontal swipes are unmodified.
 */
internal fun Modifier.recapStoryTaps(rtl:Boolean,onStoryTap:(Int)->Unit):Modifier =
    pointerInput(rtl,onStoryTap) {
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Final)
            if(down.isConsumed)return@awaitEachGesture
            var valid=true
            while(true) {
                val event=awaitPointerEvent(PointerEventPass.Final)
                val change=event.changes.firstOrNull { it.id==down.id } ?: break
                if(change.isConsumed || event.changes.any { it.id!=down.id && it.pressed } ||
                    (change.position-down.position).getDistance()>viewConfiguration.touchSlop ||
                    change.uptimeMillis-down.uptimeMillis>viewConfiguration.longPressTimeoutMillis) valid=false
                if(!change.pressed) {
                    if(valid && size.width>0 && change.position.x in 0f..size.width.toFloat() &&
                        change.position.y in 0f..size.height.toFloat()) {
                        onStoryTap(recapTapDelta(change.position.x,size.width.toFloat(),rtl))
                    }
                    break
                }
            }
        }
    }
