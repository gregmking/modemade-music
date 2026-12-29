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
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.gregmking.modemade.design.api.RecordedLevels
import com.gregmking.modemade.design.api.WidgetInk
import com.gregmking.modemade.design.api.WidgetPalette
import com.gregmking.modemade.music.MainActivity
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.playback.Commands
import com.gregmking.modemade.music.playback.ExternalAudioAccess
import com.gregmking.modemade.music.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay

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
) {
    /** Everything but the time, which moves on by itself. */
    fun still() = copy(positionMs = 0L, at = 0L)
}

/**
 * The home screen widget. Its layouts, cover shapes and progress belong to the skin; what they show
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
                val state = checkedState(appContext, lastState ?: readState(appContext))
                if (!ExternalAudioAccess.hasLibraryPermission(appContext)) saveState(appContext, state)
                val views = buildViews(appContext, state)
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

        internal fun commandForAction(action: String): String? = when (action) {
            ACTION_PLAY_PAUSE -> Commands.TOGGLE_PLAY_PAUSE
            ACTION_NEXT -> Commands.SKIP_NEXT
            ACTION_PREVIOUS -> Commands.SKIP_PREVIOUS
            ACTION_TOGGLE_LIKE -> Commands.TOGGLE_LIKE
            ACTION_TOGGLE_SHUFFLE -> Commands.TOGGLE_SHUFFLE
            ACTION_CYCLE_REPEAT -> Commands.CYCLE_REPEAT
            else -> null
        }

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
            widgetScope.launch { renderAll(app, safe) }
        }

        private fun renderAll(context: Context, state: WidgetState) {
            val safe = checkedState(context, lastState ?: state)
            try {
                saveState(context, safe)
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, MusicWidget::class.java))
                if (ids.isNotEmpty()) {
                    val views = buildViews(context, safe)
                    for (id in ids) manager.updateAppWidget(id, views)
                }
                updatePreview(context, emptyState())
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            }
        }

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

        fun clear(context: Context) = updateAll(context, emptyState())
        private fun emptyState() = WidgetState(null, null, artPath = null, playing = false, liked = false, canLike = false)
        private fun checkedState(context: Context, state: WidgetState): WidgetState {
            if (!ExternalAudioAccess.hasLibraryPermission(context)) return emptyState()
            // Only private cached album artwork can enter a widget bitmap; no raw or external paths.
            val validPath = state.artPath?.let { path -> runCatching {
                val file = java.io.File(path).canonicalFile
                file.takeIf { it.parentFile == java.io.File(context.filesDir, "art").canonicalFile && it.isFile }?.path
            }.getOrNull() }
            return state.copy(artPath = validPath)
        }

        /** Sets the widget picker's preview, off the main thread (at app start). */
        fun refreshPreview(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                try {
                    updatePreview(appContext, emptyState())
                } catch (e: Exception) {
                    Log.w(TAG, "Widget preview failed", e)
                }
            }
        }

        /**
         * Android 15+ shows a generated preview in the widget picker: the real widget, here with the
         * song last played (or its "nothing playing" look), instead of a static layout. At most every
         * [PREVIEW_EVERY_MS], since Android limits how often it may be set.
         */
        private fun updatePreview(context: Context, state: WidgetState) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            if (now - prefs.getLong(KEY_PREVIEW_AT, 0L) in 0 until PREVIEW_EVERY_MS) return
            val look = state.artPath?.let { WidgetLooks.load(context, it) }
            // The picker shows the widget at the size it starts at.
            val views = bindLayout(context, WidgetTier.Strip, state.copy(playing = false), look)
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

        private fun buildViews(context: Context, state: WidgetState): RemoteViews {
            val look = state.artPath?.let { WidgetLooks.load(context, it) }
            return RemoteViews(WidgetTier.entries.associate { SizeF(it.minWidthDp, it.minHeightDp) to bindLayout(context, it, state, look) })
        }

        /**
         * Fills in whichever layout the skin has for [tier]. Android skips what a layout doesn't have, so
         * one that leaves something out needs nothing said here.
         */
        internal fun bindLayout(context: Context, tier: WidgetTier, state: WidgetState, look: WidgetLook?): RemoteViews {
            val layout = when (tier) {
                WidgetTier.Compact -> R.layout.music_widget_compact
                WidgetTier.Square -> R.layout.music_widget_square
                WidgetTier.Strip -> R.layout.music_widget_strip
                WidgetTier.Standard -> R.layout.music_widget_standard
                WidgetTier.Wide -> R.layout.music_widget_wide
                WidgetTier.Tall -> R.layout.music_widget_tall
            }
            return RemoteViews(context.packageName, layout).apply {
                val hasSong = !state.title.isNullOrBlank()
                val title = if (hasSong) state.title else context.getString(R.string.music_widget_empty_title)
                val artist = if (hasSong) state.artist?.takeIf { it.isNotBlank() } else context.getString(R.string.music_widget_empty_subtitle)
                val timed = hasSong && state.durationMs > 0L
                setTextViewText(R.id.music_widget_title, title)
                text(R.id.music_widget_subtitle, artist)
                // Beside a title that has no room for the artist, or where the progress would be without a song.
                text(R.id.music_widget_hint, artist.takeUnless { timed })
                text(R.id.music_widget_album, state.album?.takeIf { hasSong && it.isNotBlank() && it != state.title })

                bindCover(context, tier, look, listOfNotNull(title, artist).joinToString())
                bindTime(context, tier, state, look, timed)
                bindColors(look)
                bindButtons(context, state, hasSong, look)
            }
        }

        private fun RemoteViews.text(id: Int, text: String?) {
            setTextViewText(id, text.orEmpty())
            setViewVisibility(id, if (text == null) View.GONE else View.VISIBLE)
        }

        private fun RemoteViews.bindCover(context: Context, tier: WidgetTier, look: WidgetLook?, label: String) {
            setViewVisibility(R.id.music_widget_art, if (look != null) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.music_widget_art_placeholder, if (look != null) View.GONE else View.VISIBLE)
            if (look != null) setImageViewBitmap(R.id.music_widget_art, when (tier) {
                WidgetTier.Square -> look.whole
                WidgetTier.Tall -> look.large
                else -> look.row
            })
            // Only the square one may have no title of its own to read out.
            if (tier == WidgetTier.Square) setContentDescription(android.R.id.background, label)
        }

        private fun RemoteViews.bindTime(context: Context, tier: WidgetTier, state: WidgetState, look: WidgetLook?, timed: Boolean) {
            val shown = if (timed) View.VISIBLE else View.GONE
            setViewVisibility(R.id.music_widget_time, shown)
            setViewVisibility(R.id.music_widget_progress, shown)
            if (!timed || tier != WidgetTier.Square && tier != WidgetTier.Strip) return
            val now = SystemClock.elapsedRealtime()
            val position = (state.positionMs + if (state.playing) now - state.at else 0L).coerceIn(0L, state.durationMs)
            setChronometer(R.id.music_widget_time, now - position, null, state.playing)
            val density = context.resources.displayMetrics.density
            val width = context.resources.getDimensionPixelSize(if (tier == WidgetTier.Square) R.dimen.music_widget_square_progress else R.dimen.music_widget_strip_progress)
            val height = context.resources.getDimensionPixelSize(R.dimen.music_widget_progress_height)
            val heard = state.mediaId?.let { levels?.invoke(it) }
            fun picture(palette: WidgetPalette?) = Icon.createWithBitmap(SelectedSkin.widgetProgress(width, height, density,
                position.toFloat() / state.durationMs, palette?.ink ?: ownInk(context)) { heard?.at(it, state.durationMs) ?: UNHEARD })
            setIcon(R.id.music_widget_progress, "setImageIcon", picture(look?.light), picture(look?.dark))
        }

        private fun ownInk(context: Context) = WidgetInk(
            played = ComposeColor(context.getColor(R.color.music_widget_play_bg)),
            rest = ComposeColor(context.getColor(R.color.music_widget_rest)),
            now = ComposeColor(context.getColor(R.color.music_widget_now)),
        )

        private fun RemoteViews.bindColors(look: WidgetLook?) {
            val light = look?.light
            val dark = look?.dark
            // Without colors from a cover, back to the skin's own: a launcher may reuse the views it drew last.
            fun tint(id: Int, method: String, own: Int, role: WidgetPalette.() -> ComposeColor) {
                if (light != null && dark != null) setColorStateList(id, method, light.role().list(), dark.role().list())
                else setColorStateList(id, method, own)
            }
            fun text(id: Int, own: Int, role: WidgetPalette.() -> ComposeColor) {
                if (light != null && dark != null) setColorInt(id, "setTextColor", light.role().toArgb(), dark.role().toArgb())
                else setColor(id, "setTextColor", own)
            }
            if (light != null && dark != null) setColorStateList(android.R.id.background, "setBackgroundTintList", light.container.list(), dark.container.list())
            else setColorStateList(android.R.id.background, "setBackgroundTintList", null)
            text(R.id.music_widget_title, R.color.music_widget_title) { title }
            text(R.id.music_widget_time, R.color.music_widget_title) { title }
            text(R.id.music_widget_subtitle, R.color.music_widget_subtitle) { this.text }
            text(R.id.music_widget_hint, R.color.music_widget_subtitle) { this.text }
            text(R.id.music_widget_album, R.color.music_widget_secondary_text) { this.text }
            tint(R.id.music_widget_play_pause, "setBackgroundTintList", R.color.music_widget_play_bg) { accent }
            tint(R.id.music_widget_play_pause, "setImageTintList", R.color.music_widget_play_fg) { onAccent }
            for (id in intArrayOf(R.id.music_widget_previous, R.id.music_widget_next)) {
                tint(id, "setBackgroundTintList", R.color.music_widget_skip_bg) { quiet }
                tint(id, "setImageTintList", R.color.music_widget_icon) { onQuiet }
            }
        }

        private fun ComposeColor.list() = ColorStateList.valueOf(toArgb())

        private fun RemoteViews.bindButtons(context: Context, state: WidgetState, hasSong: Boolean, look: WidgetLook?) {
            val open = openAppIntent(context, openNowPlaying = state.title != null)
            // Anywhere but the buttons opens the song that's playing, or the library.
            setOnClickPendingIntent(android.R.id.background, open)
            setInt(R.id.music_widget_play_pause, "setBackgroundResource",
                if (state.playing) R.drawable.music_widget_play_playing_bg else R.drawable.music_widget_play_bg)
            setImageViewResource(R.id.music_widget_play_pause,
                if (state.playing) R.drawable.music_widget_ic_pause_fill else R.drawable.music_widget_ic_play_arrow_fill)
            setContentDescription(R.id.music_widget_play_pause,
                context.getString(if (state.playing) R.string.music_widget_pause else R.string.music_widget_play))
            setOnClickPendingIntent(R.id.music_widget_play_pause, if (hasSong) broadcastIntent(context, ACTION_PLAY_PAUSE, 1) else open)
            setBoolean(R.id.music_widget_next, "setEnabled", state.canNext)
            setOnClickPendingIntent(R.id.music_widget_next, broadcastIntent(context, ACTION_NEXT, 2))
            setBoolean(R.id.music_widget_previous, "setEnabled", state.canPrevious)
            setOnClickPendingIntent(R.id.music_widget_previous, broadcastIntent(context, ACTION_PREVIOUS, 3))

            setViewVisibility(R.id.music_widget_like, if (state.canLike) View.VISIBLE else View.GONE)
            toggle(R.id.music_widget_like, if (state.liked) R.drawable.music_widget_ic_favorite_filled else R.drawable.music_widget_ic_favorite,
                context.getString(if (state.liked) R.string.music_widget_unlike else R.string.music_widget_like),
                state.liked, look, broadcastIntent(context, ACTION_TOGGLE_LIKE, 4), R.color.music_widget_liked)

            setBoolean(R.id.music_widget_shuffle, "setEnabled", hasSong)
            mode(R.id.music_widget_shuffle, R.drawable.music_widget_ic_shuffle,
                context.getString(if (state.shuffle) R.string.music_widget_shuffle_on else R.string.music_widget_shuffle_off),
                state.shuffle, look, broadcastIntent(context, ACTION_TOGGLE_SHUFFLE, 5))
            setBoolean(R.id.music_widget_repeat, "setEnabled", hasSong)
            mode(R.id.music_widget_repeat,
                if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.music_widget_ic_repeat_one else R.drawable.music_widget_ic_repeat,
                context.getString(when (state.repeatMode) {
                    Player.REPEAT_MODE_ALL -> R.string.music_widget_repeat_all
                    Player.REPEAT_MODE_ONE -> R.string.music_widget_repeat_one
                    else -> R.string.music_widget_repeat_off
                }), state.repeatMode != Player.REPEAT_MODE_OFF, look, broadcastIntent(context, ACTION_CYCLE_REPEAT, 6))
        }

        private fun RemoteViews.mode(id: Int, icon: Int, label: String, on: Boolean, look: WidgetLook?, action: PendingIntent) {
            setInt(id, "setBackgroundResource", if (on) R.drawable.music_widget_mode_on_bg else R.drawable.music_widget_mode_off_bg)
            val (light, dark) = look?.light to look?.dark
            when {
                // While off there's only a touch ripple, whose shape has to stay solid to show.
                !on -> setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(Color.WHITE))
                light != null && dark != null -> setColorStateList(id, "setBackgroundTintList", light.quiet.list(), dark.quiet.list())
                else -> setColorStateList(id, "setBackgroundTintList", R.color.music_widget_mode_on_bg)
            }
            toggle(id, icon, label, on, look, action, R.color.music_widget_icon)
        }

        private fun RemoteViews.toggle(id: Int, icon: Int, label: String, on: Boolean, look: WidgetLook?, action: PendingIntent, ownOn: Int) {
            setImageViewResource(id, icon)
            setContentDescription(id, label)
            setOnClickPendingIntent(id, action)
            val (light, dark) = look?.light to look?.dark
            if (light != null && dark != null) setColorStateList(id, "setImageTintList", (if (on) light.accent else light.text).list(), (if (on) dark.accent else dark.text).list())
            else setColorStateList(id, "setImageTintList", if (on) ownOn else R.color.music_widget_secondary_text)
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

        private fun broadcastIntent(context: Context, action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MusicWidgetActionReceiver::class.java).setAction(action)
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
 * Private receiver for [MusicWidget] button PendingIntents. Non-exported in AndroidManifest.xml
 * so external apps cannot broadcast privileged playback or like actions.
 */
class MusicWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val command = MusicWidget.commandForAction(action) ?: return
        val pending = goAsync()
        val appContext = context.applicationContext
        MusicWidget.widgetScope.launch {
            try {
                dispatchToSession(appContext, command)
            } catch (e: Exception) {
                Log.w("MusicWidget", "Widget action $action failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun dispatchToSession(context: Context, command: String) = withContext(Dispatchers.Main) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        if (!ExternalAudioAccess.hasLibraryPermission(context)) {
            MusicWidget.clear(context)
            return@withContext
        }
        val future = MediaController.Builder(context, token).buildAsync()
        try {
            withTimeout(8_000L) {
                val controller = future.await()
                if (controller.mediaItemCount == 0) {
                    controller.sendCustomCommand(SessionCommand(Commands.RESTORE, Bundle.EMPTY), Bundle.EMPTY).await()
                }
                controller.sendCustomCommand(SessionCommand(command, Bundle.EMPTY), Bundle.EMPTY).await()
                // Keep the binding briefly while Media3 posts/promotes the media notification.
                if (command == Commands.TOGGLE_PLAY_PAUSE) delay(400)
                if (controller.mediaItemCount == 0) MusicWidget.clear(context)
            }
        } finally {
            MediaController.releaseFuture(future)
        }
    }
}
