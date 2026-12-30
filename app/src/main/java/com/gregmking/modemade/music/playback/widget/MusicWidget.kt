// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: playback/widget/RefrainWidget.kt
package com.gregmking.modemade.music.playback.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateUtils
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.gregmking.modemade.design.api.RecordedLevels
import com.gregmking.modemade.design.api.WidgetCover
import com.gregmking.modemade.design.api.WidgetLook
import com.gregmking.modemade.design.api.WidgetLooks
import com.gregmking.modemade.design.api.WidgetPaint
import com.gregmking.modemade.design.api.WidgetRole
import com.gregmking.modemade.design.api.fitButton
import com.gregmking.modemade.design.api.setPictures
import com.gregmking.modemade.design.api.widgetInk
import com.gregmking.modemade.music.MainActivity
import com.gregmking.modemade.music.MusicApplication
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.Commands
import com.gregmking.modemade.music.playback.ExternalAudioAccess
import com.gregmking.modemade.music.playback.PlayArgs
import com.gregmking.modemade.music.playback.PlayContext
import com.gregmking.modemade.music.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

/** Snapshot rendered by [MusicWidget], kept in SharedPreferences so reboots still show the last song. */
data class WidgetState(
    val title: String?,
    val artist: String?,
    val album: String? = null,
    val artPath: String?,
    val playing: Boolean,
    val liked: Boolean,
    val canLike: Boolean,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    /** Where the song was at [at], on the clock that counts from when the phone started. */
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val at: Long = 0L,
    /** The song's place in the sound levels, for a skin that draws them. */
    val mediaId: String? = null,
    /** Audio from outside the library is in the player. It's never named here, and nothing is offered that would replace it. */
    val external: Boolean = false,
) {
    /** Everything but the time, which moves on by itself. */
    fun still() = copy(positionMs = 0L, at = 0L)
}

/**
 * The player as a home screen widget. Its layouts, cover shapes and progress belong to the skin; what they show
 * and what their buttons do is the same for all of them. Colors come from the cover where the skin
 * takes them from there, and otherwise from its own.
 *
 * Playback buttons bind briefly via Media3's [MediaController], so tapping Play after a reboot
 * resumes playback cleanly without background-service start restrictions.
 */
class MusicWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val pending = goAsync()
        val appContext = context.applicationContext
        val ids = appWidgetIds.copyOf()
        widgetScope.launch {
            try {
                val saved = readState(appContext)
                val shuffles = canShuffle(appContext, lastState ?: saved)
                val state = checkedState(appContext, lastState ?: saved)
                if (!ExternalAudioAccess.hasLibraryPermission(appContext)) saveState(appContext, state)
                val views = buildViews(appContext, state, shuffles)
                for (id in ids) manager.updateAppWidget(id, views)
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "MusicWidget"
        private const val PREFS = "modemade_music_widget"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ALBUM = "album"
        private const val KEY_ART_PATH = "art_path"
        private const val KEY_LIKED = "liked"
        private const val KEY_CAN_LIKE = "can_like"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_REPEAT = "repeat"
        private const val KEY_PREVIOUS = "can_previous"
        private const val KEY_NEXT = "can_next"
        private const val KEY_POSITION = "position"
        private const val KEY_DURATION = "duration"
        private const val KEY_PREVIEW_AT = "preview_at"

        /** Android allows a widget preview only a few times an hour; a recent song is enough. */
        private const val PREVIEW_EVERY_MS = 6 * 60 * 60 * 1000L

        internal const val ACTION_PLAY_PAUSE = "com.gregmking.modemade.music.widget.PLAY_PAUSE"
        internal const val ACTION_NEXT = "com.gregmking.modemade.music.widget.NEXT"
        internal const val ACTION_PREVIOUS = "com.gregmking.modemade.music.widget.PREVIOUS"
        internal const val ACTION_TOGGLE_LIKE = "com.gregmking.modemade.music.widget.TOGGLE_LIKE"
        internal const val ACTION_TOGGLE_SHUFFLE = "com.gregmking.modemade.music.widget.TOGGLE_SHUFFLE"
        internal const val ACTION_CYCLE_REPEAT = "com.gregmking.modemade.music.widget.CYCLE_REPEAT"

        internal const val ACTION_SHUFFLE_ALL = "com.gregmking.modemade.music.widget.SHUFFLE_ALL"
        internal const val ACTION_PLAY_ALBUM = "com.gregmking.modemade.music.widget.PLAY_ALBUM"
        internal const val EXTRA_ALBUM = "album"

        internal fun commandForAction(action: String): String? = when (action) {
            ACTION_PLAY_PAUSE -> Commands.TOGGLE_PLAY_PAUSE
            ACTION_NEXT -> Commands.SKIP_NEXT
            ACTION_PREVIOUS -> Commands.SKIP_PREVIOUS
            ACTION_TOGGLE_LIKE -> Commands.TOGGLE_LIKE
            ACTION_TOGGLE_SHUFFLE -> Commands.TOGGLE_SHUFFLE
            ACTION_CYCLE_REPEAT -> Commands.CYCLE_REPEAT
            ACTION_SHUFFLE_ALL, ACTION_PLAY_ALBUM -> Commands.PLAY_CONTEXT
            else -> null
        }

        /** What a command needs to know, from the button that sent it. Null when the button doesn't say. */
        internal fun argsFor(intent: Intent): Bundle? = when (intent.action) {
            ACTION_SHUFFLE_ALL -> PlayArgs.bundle(PlayContext.AllSongs, startSongId = null, shuffle = true)
            // Any number can be an album's.
            ACTION_PLAY_ALBUM -> if (!intent.hasExtra(EXTRA_ALBUM)) null else intent.getLongExtra(EXTRA_ALBUM, 0L)
                .let { PlayArgs.bundle(PlayContext.Album(it), startSongId = null, shuffle = false) }
            else -> Bundle.EMPTY
        }

        /** Larger text than this leaves no room for the progress in the strip. */
        private const val PROGRESS_UP_TO = 1.2f

        /** Larger text than this leaves the smallest sizes no room for the artist under the title. */
        private const val TWO_LINES_UP_TO = 1.3f
        private const val LOW_EDGE_DP = 4

        private val looks = WidgetLooks(SelectedSkin, WidgetCover.Song)

        internal val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

        /** The sound levels of a song by its media id, set by the player's service while it runs. */
        @Volatile
        internal var levels: ((String) -> RecordedLevels?)? = null

        /** How high a part draws that hasn't been heard. */
        private const val UNHEARD = 0.5f

        /** Live state in this process so onUpdate (theme change, new pin) keeps playing = true. */
        @Volatile
        private var lastState: WidgetState? = null

        /** Saves [state], refreshes any pinned widgets, and now and then the widget picker's preview. */
        fun updateAll(context: Context, state: WidgetState) {
            val app = context.applicationContext
            // Permission check is cheap, but resolving/decode of the private artwork path belongs on IO.
            val safe = if (ExternalAudioAccess.hasLibraryPermission(app)) state else emptyState()
            lastState = safe
            widgetScope.launch { renderAll(app) }
        }

        /** Draws what's playing now, or what was last shown. */
        private suspend fun renderAll(context: Context) {
            try {
                val saved = lastState ?: readState(context)
                // This can wait for the library, so what to draw is read after it.
                val shuffles = canShuffle(context, saved)
                val safe = checkedState(context, lastState ?: saved)
                saveState(context, safe)
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, MusicWidget::class.java))
                if (ids.isNotEmpty()) {
                    val views = buildViews(context, safe, shuffles)
                    for (id in ids) manager.updateAppWidget(id, views)
                }
                updatePreview(context)
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            }
        }

        /** Draws the widgets again when what they offer has changed, but nothing about the song. */
        internal fun refresh(context: Context) {
            val app = context.applicationContext
            widgetScope.launch { renderAll(app) }
        }

        /** Whether nothing is in the player and there are songs to shuffle. */
        private suspend fun canShuffle(context: Context, state: WidgetState): Boolean = state.title.isNullOrBlank() && !state.external &&
            ExternalAudioAccess.hasLibraryPermission(context) &&
            (context.applicationContext as? MusicApplication)?.library?.songs?.first()?.isNotEmpty() == true

        /** Flips the live widget state to paused without wiping persisted song metadata on idle shutdown. */
        fun markStopped(context: Context) {
            // Snapshot synchronously, before a replacement service can publish its own state.
            // Cold persisted state is already rendered paused, so there is no need to read disk.
            if (!ExternalAudioAccess.hasLibraryPermission(context)) { clear(context); return }
            val current = lastState ?: return
            if (current.playing) updateAll(context, current.copy(playing = false))
        }

        /** Whether there's a widget to keep the time on. */
        fun isPinned(context: Context): Boolean =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, MusicWidget::class.java)).isNotEmpty()

        /** Shows no song: there is none, or it's [external], from outside the library. */
        fun clear(context: Context, external: Boolean = false) = updateAll(context, emptyState().copy(external = external))
        private fun emptyState() = WidgetState(null, null, artPath = null, playing = false, liked = false, canLike = false)
        private fun checkedState(context: Context, state: WidgetState): WidgetState {
            if (!ExternalAudioAccess.hasLibraryPermission(context)) return emptyState()
            // Only private cached album artwork can enter a widget bitmap; no raw or external paths.
            val validPath = state.artPath?.let { path -> runCatching {
                val file = File(path).canonicalFile
                file.takeIf { it.parentFile == File(context.filesDir, "art").canonicalFile && it.isFile }?.path
            }.getOrNull() }
            return state.copy(artPath = validPath)
        }

        /** Sets the widget picker's preview, off the main thread (at app start). */
        fun refreshPreview(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                try {
                    updatePreview(appContext)
                } catch (e: Exception) {
                    Log.w(TAG, "Widget preview failed", e)
                }
            }
        }

        /**
         * Android 15+ shows a generated preview in the widget picker: the real widget with nothing
         * playing, instead of a static layout. At most every [PREVIEW_EVERY_MS], since Android limits
         * how often it may be set.
         */
        private fun updatePreview(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (now - prefs.getLong(KEY_PREVIEW_AT, 0L) in 0 until PREVIEW_EVERY_MS) return
            // The picker shows the widget at the size it starts at.
            val views = bindLayout(context, WidgetTier.Strip, emptyState(), look = null, canShuffle = true)
            val set = AppWidgetManager.getInstance(context).setWidgetPreview(
                ComponentName(context, MusicWidget::class.java),
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                views,
            )
            if (set) prefs.edit { putLong(KEY_PREVIEW_AT, now) }
        }

        private fun saveState(context: Context, state: WidgetState) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putString(KEY_TITLE, state.title)
                putString(KEY_ARTIST, state.artist)
                putString(KEY_ALBUM, state.album)
                putString(KEY_ART_PATH, state.artPath)
                putBoolean(KEY_LIKED, state.liked)
                putBoolean(KEY_CAN_LIKE, state.canLike)
                putBoolean(KEY_SHUFFLE, state.shuffle)
                putInt(KEY_REPEAT, state.repeatMode)
                putBoolean(KEY_PREVIOUS, state.canPrevious)
                putBoolean(KEY_NEXT, state.canNext)
                putLong(KEY_POSITION, state.positionMs)
                putLong(KEY_DURATION, state.durationMs)
            }
        }

        private fun readState(context: Context): WidgetState {
            if (!ExternalAudioAccess.hasLibraryPermission(context)) return emptyState()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return WidgetState(
                title = prefs.getString(KEY_TITLE, null),
                artist = prefs.getString(KEY_ARTIST, null),
                album = prefs.getString(KEY_ALBUM, null),
                artPath = prefs.getString(KEY_ART_PATH, null),
                playing = false,
                liked = prefs.getBoolean(KEY_LIKED, false),
                canLike = prefs.getBoolean(KEY_CAN_LIKE, false),
                shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
                repeatMode = prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF),
                canPrevious = prefs.getBoolean(KEY_PREVIOUS, false),
                canNext = prefs.getBoolean(KEY_NEXT, false),
                positionMs = prefs.getLong(KEY_POSITION, 0L),
                durationMs = prefs.getLong(KEY_DURATION, 0L),
            )
        }

        private fun buildViews(context: Context, state: WidgetState, canShuffle: Boolean): RemoteViews {
            val look = state.artPath?.let { looks.load(context, File(it)) }
            return RemoteViews(WidgetTier.entries.associate { SizeF(it.minWidthDp, it.minHeightDp) to bindLayout(context, it, state, look, canShuffle) })
        }

        /**
         * Fills in the skin's layout for [tier]. Android skips what a layout doesn't have, so one that leaves
         * something out needs nothing said here.
         */
        internal fun bindLayout(context: Context, tier: WidgetTier, state: WidgetState, look: WidgetLook?, canShuffle: Boolean): RemoteViews =
            RemoteViews(context.packageName, tier.layout).apply {
                val hasSong = !state.title.isNullOrBlank()
                val title = when {
                    hasSong -> state.title
                    canShuffle -> context.getString(R.string.music_widget_empty_title)
                    else -> context.getString(R.string.music_widget_empty_subtitle)
                }
                val artist = when {
                    hasSong -> state.artist?.takeIf { it.isNotBlank() }
                    canShuffle -> context.getString(R.string.music_widget_empty_subtitle)
                    else -> context.getString(R.string.music_widget_open)
                }
                setTextViewText(R.id.music_widget_title, title)
                setTextViewText(R.id.music_widget_subtitle, artist.orEmpty())
                // In larger text the smallest have room for a single line.
                val both = artist != null && !((tier.low || tier.tight || tier == WidgetTier.Square) && context.resources.configuration.fontScale > TWO_LINES_UP_TO)
                setViewVisibility(R.id.music_widget_subtitle, if (both) View.VISIBLE else View.GONE)
                setInt(R.id.music_widget_subtitle, "setMaxLines", if (hasSong) 1 else 2)
                // Not every size has room to write it.
                setContentDescription(android.R.id.background, listOfNotNull(title, artist).joinToString())

                bindCover(tier, state, look, shuffles = !hasSong && canShuffle)
                bindTime(context, tier, state, look, timed = hasSong && state.durationMs > 0L)
                bindColors(state, look)
                bindButtons(context, tier, state, hasSong, canShuffle)
                when {
                    tier.low -> fitLow(context.resources.displayMetrics.density)
                    tier.tight -> fitTwoCells(context.resources.displayMetrics.density)
                    // Beside Next it's wider than two cells on some phones.
                    tier == WidgetTier.Square && SelectedSkin.widgetPlayShape(false) != null ->
                        setViewLayoutWidth(R.id.music_widget_play_pause, 68f, TypedValue.COMPLEX_UNIT_DIP)
                }
            }

        private fun RemoteViews.bindCover(tier: WidgetTier, state: WidgetState, look: WidgetLook?, shuffles: Boolean) {
            setViewVisibility(R.id.music_widget_art, if (look != null) View.VISIBLE else View.GONE)
            for (id in intArrayOf(R.id.music_widget_art_placeholder, R.id.music_widget_art_shape)) setViewVisibility(id, if (look != null) View.GONE else View.VISIBLE)
            setImageViewResource(R.id.music_widget_art_placeholder, if (shuffles) R.drawable.music_widget_ic_shuffle else R.drawable.music_widget_ic_music_note)
            if (look != null) setImageViewBitmap(R.id.music_widget_art, when (tier.layout) {
                R.layout.music_widget_square -> look.whole
                R.layout.music_widget_wide, R.layout.music_widget_column, R.layout.music_widget_tall -> look.large
                else -> look.row
            })
        }

        private fun RemoteViews.bindTime(context: Context, tier: WidgetTier, state: WidgetState, look: WidgetLook?, timed: Boolean) {
            val now = SystemClock.elapsedRealtime()
            val position = (state.positionMs + if (state.playing) now - state.at else 0L).coerceIn(0L, state.durationMs.coerceAtLeast(0L))
            val fraction = if (timed) position.toFloat() / state.durationMs else -1f
            val density = context.resources.displayMetrics.density
            fun px(dp: Int) = (dp * density).roundToInt()
            fun ink(dark: Boolean) = SelectedSkin.widgetInk(context, look, dark)

            setViewVisibility(R.id.music_widget_time, if (timed) View.VISIBLE else View.GONE)
            if (timed) {
                // Android can draw a widget again long after this, and a stopped clock would show how long that was: its
                // own words stay. They go first, as the clock is written when it's set.
                val words = if (state.playing) null else DateUtils.formatElapsedTime(position / 1000)
                setString(R.id.music_widget_time, "setFormat", words)
                setChronometer(R.id.music_widget_time, now - position, words, state.playing)
            }

            fun ring(dark: Boolean) = if (tier.ringDp == 0) null else SelectedSkin.widgetRing(px(tier.ringDp), density, fraction, ink(dark))
            val (ringLight, ringDark) = ring(dark = false) to ring(dark = true)
            setViewVisibility(R.id.music_widget_ring, if (ringLight != null) View.VISIBLE else View.GONE)
            if (ringLight != null && ringDark != null) setPictures(R.id.music_widget_ring, ringLight, ringDark)

            // A ring already says it, and large text takes the room.
            val drawn = timed && tier.progressDp > 0 && !(tier == WidgetTier.Strip && (ringLight != null || context.resources.configuration.fontScale > PROGRESS_UP_TO))
            setViewVisibility(R.id.music_widget_progress, if (drawn) View.VISIBLE else View.GONE)
            if (!drawn) return
            val heard = state.mediaId?.let { levels?.invoke(it) }
            // Under two lines, two cells high, there's room for a line and not for a graph.
            val height = if (tier.tight) minOf(SelectedSkin.widgetProgressHeight, 16) else SelectedSkin.widgetProgressHeight
            fun picture(dark: Boolean) = SelectedSkin.widgetProgress(px(tier.progressDp), px(height), density, fraction, ink(dark),
                { heard?.at(it, state.durationMs) ?: UNHEARD })
            setPictures(R.id.music_widget_progress, picture(dark = false), picture(dark = true))
        }

        private fun RemoteViews.bindColors(state: WidgetState, look: WidgetLook?) = WidgetPaint(this, SelectedSkin, look).run {
            card(android.R.id.background)
            text(R.id.music_widget_title, WidgetRole.Title)
            text(R.id.music_widget_time, WidgetRole.Title)
            text(R.id.music_widget_subtitle, WidgetRole.Text)
            button(R.id.music_widget_play_pause, WidgetRole.Accent, WidgetRole.OnAccent)
            for (id in intArrayOf(R.id.music_widget_previous, R.id.music_widget_next, R.id.music_widget_like)) button(id, WidgetRole.Quiet, WidgetRole.OnQuiet)
            // The two colors change places while a mode is on.
            for ((id, on) in listOf(R.id.music_widget_shuffle to state.shuffle, R.id.music_widget_repeat to (state.repeatMode != Player.REPEAT_MODE_OFF)))
                button(id, if (on) WidgetRole.OnQuiet else WidgetRole.Quiet, if (on) WidgetRole.Quiet else WidgetRole.OnQuiet)
        }

        /** One cell high there's less room than the buttons would take, and what there is differs by phone. */
        private fun RemoteViews.fitLow(density: Float) {
            val edge = (LOW_EDGE_DP * density).roundToInt()
            setViewPadding(R.id.music_widget_line, edge, edge, edge, edge)
            fitButton(R.id.music_widget_play_pause, density)
            setViewLayoutHeight(R.id.music_widget_line_buttons, ViewGroup.LayoutParams.MATCH_PARENT.toFloat(), TypedValue.COMPLEX_UNIT_PX)
            fitButton(R.id.music_widget_next, density, narrow = true)
        }

        /** Two cells high there's room for the cover and the buttons, but only just. */
        private fun RemoteViews.fitTwoCells(density: Float) {
            for (set in listOf(::setViewLayoutWidth, ::setViewLayoutHeight)) set(R.id.music_widget_art_box, 52f, TypedValue.COMPLEX_UNIT_DIP)
            for (id in intArrayOf(R.id.music_widget_previous, R.id.music_widget_play_pause, R.id.music_widget_next)) {
                setViewLayoutHeight(id, 48f, TypedValue.COMPLEX_UNIT_DIP)
                val around = (13 * density).roundToInt()
                setViewPadding(id, 0, around, 0, around)
            }
        }

        private fun RemoteViews.bindButtons(context: Context, tier: WidgetTier, state: WidgetState, hasSong: Boolean, canShuffle: Boolean) {
            val open = openAppIntent(context, openNowPlaying = hasSong)
            // Anywhere but the buttons opens the song that's playing, or the library.
            setOnClickPendingIntent(android.R.id.background, open)
            SelectedSkin.widgetPlayShape(state.playing)?.let { shape ->
                setInt(R.id.music_widget_play_pause, "setBackgroundResource", shape)
                // It takes the room of Next while there's nothing to go on to.
                if (tier == WidgetTier.Strip) setViewLayoutWidth(R.id.music_widget_play_pause, if (hasSong) 64f else 72f, TypedValue.COMPLEX_UNIT_DIP)
            }
            setImageViewResource(R.id.music_widget_play_pause,
                if (state.playing) R.drawable.music_widget_ic_pause_fill else R.drawable.music_widget_ic_play_arrow_fill)
            setContentDescription(R.id.music_widget_play_pause, context.getString(when {
                state.playing -> R.string.ui_music_pause
                hasSong -> R.string.ui_music_play
                canShuffle -> R.string.shuffle_all
                else -> R.string.music_widget_open
            }))
            setOnClickPendingIntent(R.id.music_widget_play_pause, when {
                hasSong -> broadcastIntent(context, ACTION_PLAY_PAUSE, 1)
                canShuffle -> broadcastIntent(context, ACTION_SHUFFLE_ALL, 7)
                else -> open
            })
            button(R.id.music_widget_next, state.canNext, broadcastIntent(context, ACTION_NEXT, 2))
            if (tier.layout == R.layout.music_widget_strip || tier.layout == R.layout.music_widget_square) setViewVisibility(R.id.music_widget_next, if (hasSong) View.VISIBLE else View.GONE)
            button(R.id.music_widget_previous, state.canPrevious, broadcastIntent(context, ACTION_PREVIOUS, 3))

            // Only the largest has a row of buttons that would look broken without it.
            setViewVisibility(R.id.music_widget_like, if (state.canLike || tier == WidgetTier.Tall) View.VISIBLE else View.GONE)
            button(R.id.music_widget_like, state.canLike, broadcastIntent(context, ACTION_TOGGLE_LIKE, 4),
                if (state.liked) R.drawable.music_widget_ic_favorite_filled else R.drawable.music_widget_ic_favorite,
                context.getString(if (state.liked) R.string.ui_music_unlike else R.string.ui_music_like))
            button(R.id.music_widget_shuffle, hasSong, broadcastIntent(context, ACTION_TOGGLE_SHUFFLE, 5), R.drawable.music_widget_ic_shuffle,
                context.getString(if (state.shuffle) R.string.ui_music_shuffle_on else R.string.ui_music_shuffle_off))
            button(R.id.music_widget_repeat, hasSong, broadcastIntent(context, ACTION_CYCLE_REPEAT, 6),
                if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.music_widget_ic_repeat_one else R.drawable.music_widget_ic_repeat,
                context.getString(when (state.repeatMode) {
                    Player.REPEAT_MODE_ALL -> R.string.ui_music_repeat_all
                    Player.REPEAT_MODE_ONE -> R.string.ui_music_repeat_one
                    else -> R.string.ui_music_repeat_off
                }))
        }

        private fun RemoteViews.button(id: Int, enabled: Boolean, action: PendingIntent, icon: Int? = null, label: String? = null) {
            setBoolean(id, "setEnabled", enabled)
            setOnClickPendingIntent(id, action)
            if (icon != null) setImageViewResource(id, icon)
            if (label != null) setContentDescription(id, label)
        }

        private fun openAppIntent(context: Context, openNowPlaying: Boolean): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(if (openNowPlaying) "com.gregmking.modemade.music.OPEN_NOW_PLAYING" else Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(
                context,
                if (openNowPlaying) 10 else 11,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        internal fun broadcastIntent(context: Context, action: String, requestCode: Int, albumId: Long? = null): PendingIntent {
            val intent = Intent(context, MusicWidgetActionReceiver::class.java).setAction(action)
            if (albumId != null) intent.putExtra(EXTRA_ALBUM, albumId)
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}

/**
 * Private receiver for the buttons of [MusicWidget] and [JumpBackWidget]. Non-exported in AndroidManifest.xml
 * so external apps cannot broadcast privileged playback or like actions.
 */
class MusicWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val command = MusicWidget.commandForAction(action) ?: return
        val args = MusicWidget.argsFor(intent) ?: return
        val pending = goAsync()
        val appContext = context.applicationContext
        MusicWidget.widgetScope.launch {
            try {
                dispatchToSession(appContext, command, args)
            } catch (e: Exception) {
                Log.w("MusicWidget", "Widget action $action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dispatchToSession(context: Context, command: String, args: Bundle) = withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        if (!ExternalAudioAccess.hasLibraryPermission(context)) {
            MusicWidget.clear(context)
            return@withContext
        }
        val future = MediaController.Builder(context, token).buildAsync()
        try {
            withTimeout(8_000L) {
                val controller = future.await()
                if (controller.mediaItemCount == 0 && command != Commands.PLAY_CONTEXT) {
                    controller.sendCustomCommand(SessionCommand(Commands.RESTORE, Bundle.EMPTY), Bundle.EMPTY).await()
                }
                controller.sendCustomCommand(SessionCommand(command, Bundle.EMPTY), args).await()
                // Keep the binding briefly while Media3 posts/promotes the media notification.
                if (command == Commands.TOGGLE_PLAY_PAUSE || command == Commands.PLAY_CONTEXT) delay(400)
                if (controller.mediaItemCount == 0) MusicWidget.clear(context)
            }
        } finally {
            MediaController.releaseFuture(future)
        }
    }
}
