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
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.gregmking.modemade.music.MainActivity
import com.gregmking.modemade.music.R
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
import kotlinx.coroutines.CancellationException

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
)

/**
 * Responsive home-screen media widget with 5 size tiers (2×2 square, 4×1 strip,
 * 4×2 standard card, 5×2 wide card, and 3×3/4×3/4×4 showcase). Adopts per-skin album-art or monochrome
 * palette and ambient blurred backdrop when artwork is available, falling back to Material You
 * wallpaper colors when idle or without art.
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
            val look = state.artPath?.let { WidgetLooks.load(it, isNightMode(context)) }
            // The picker shows the widget at its default size (4×2): the standard layout.
            val views = bindLayout(context, WidgetTier.Standard, state.copy(playing = false), look)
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
            )
        }

        private fun isNightMode(context: Context): Boolean =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        private fun buildViews(context: Context, state: WidgetState): RemoteViews {
            val dark = isNightMode(context)
            val look = state.artPath?.let { WidgetLooks.load(it, dark) }
            return RemoteViews(
                mapOf(
                    SizeF(WidgetTier.Compact.minWidthDp, WidgetTier.Compact.minHeightDp) to bindLayout(context, WidgetTier.Compact, state, look),
                    SizeF(WidgetTier.Square.minWidthDp, WidgetTier.Square.minHeightDp) to bindLayout(context, WidgetTier.Square, state, look),
                    SizeF(WidgetTier.Standard.minWidthDp, WidgetTier.Standard.minHeightDp) to bindLayout(context, WidgetTier.Standard, state, look),
                    SizeF(WidgetTier.Wide.minWidthDp, WidgetTier.Wide.minHeightDp) to bindLayout(context, WidgetTier.Wide, state, look),
                    SizeF(WidgetTier.Tall.minWidthDp, WidgetTier.Tall.minHeightDp) to bindLayout(context, WidgetTier.Tall, state, look),
                ),
            )
        }

        private fun bindLayout(
            context: Context,
            tier: WidgetTier,
            state: WidgetState,
            look: WidgetLook?,
        ): RemoteViews {
            val layoutId = when (tier) {
                WidgetTier.Compact -> R.layout.music_widget_compact
                WidgetTier.Square -> R.layout.music_widget_square
                WidgetTier.Standard -> R.layout.music_widget_standard
                WidgetTier.Wide -> R.layout.music_widget_wide
                WidgetTier.Tall -> R.layout.music_widget_tall
            }
            return RemoteViews(context.packageName, layoutId).apply {
                val hasSong = !state.title.isNullOrBlank()
                val title = state.title?.takeIf { it.isNotBlank() } ?: context.getString(R.string.music_widget_empty_title)
                val subtitle = if (hasSong) state.artist?.takeIf { it.isNotBlank() } else context.getString(R.string.music_widget_empty_subtitle)
                setTextViewText(R.id.music_widget_title, title)
                if (subtitle != null) {
                    setTextViewText(R.id.music_widget_subtitle, subtitle)
                    setViewVisibility(R.id.music_widget_subtitle, View.VISIBLE)
                } else {
                    setViewVisibility(R.id.music_widget_subtitle, View.GONE)
                }

                val palette = look?.palette
                val isSquare = tier == WidgetTier.Square

                if (look != null) {
                    val art = when (tier) {
                        WidgetTier.Compact -> look.compactArt
                        WidgetTier.Standard, WidgetTier.Wide -> look.mediumArt
                        WidgetTier.Square, WidgetTier.Tall -> look.largeArt
                    }
                    setImageViewBitmap(R.id.music_widget_art, art)
                    setViewVisibility(R.id.music_widget_art, View.VISIBLE)
                    setViewVisibility(R.id.music_widget_art_placeholder, View.GONE)
                    if (isSquare) {
                        setViewVisibility(R.id.music_widget_scrim, View.VISIBLE)
                    } else {
                        setImageViewBitmap(R.id.music_widget_backdrop, look.backdrop)
                        setViewVisibility(R.id.music_widget_backdrop, View.VISIBLE)
                        setViewVisibility(R.id.music_widget_art_border, View.VISIBLE)
                    }
                } else {
                    setViewVisibility(R.id.music_widget_art, View.GONE)
                    setViewVisibility(R.id.music_widget_art_placeholder, View.VISIBLE)
                    if (isSquare) {
                        setViewVisibility(R.id.music_widget_scrim, View.GONE)
                    } else {
                        setViewVisibility(R.id.music_widget_backdrop, View.GONE)
                        setViewVisibility(R.id.music_widget_art_border, View.GONE)
                    }
                }

                // Play/Pause morphs from pill (paused) to rounded square (playing), matching Now Playing.
                setInt(
                    R.id.music_widget_play_pause,
                    "setBackgroundResource",
                    if (state.playing) R.drawable.music_widget_play_playing_bg else R.drawable.music_widget_play_bg,
                )
                setImageViewResource(
                    R.id.music_widget_play_pause,
                    if (state.playing) R.drawable.music_widget_ic_pause_fill else R.drawable.music_widget_ic_play_arrow_fill,
                )
                setContentDescription(
                    R.id.music_widget_play_pause,
                    context.getString(if (state.playing) R.string.music_widget_pause else R.string.music_widget_play),
                )

                // Dynamic album-art tints, or explicit Material You fallback reset (so RemoteViews.reapply
                // never leaves the previous album's colors on an artless track).
                if (palette != null) {
                    if (isSquare) {
                        setTextColor(R.id.music_widget_title, palette.squareTitle)
                        setTextColor(R.id.music_widget_subtitle, palette.squareArtist)
                        setColorStateList(R.id.music_widget_play_pause, "setBackgroundTintList", ColorStateList.valueOf(palette.squarePlayBg))
                        setColorStateList(R.id.music_widget_play_pause, "setImageTintList", ColorStateList.valueOf(palette.squarePlayFg))
                    } else {
                        setTextColor(R.id.music_widget_title, palette.title)
                        setTextColor(R.id.music_widget_subtitle, palette.artist)
                        setColorStateList(R.id.music_widget_play_pause, "setBackgroundTintList", ColorStateList.valueOf(palette.playBg))
                        setColorStateList(R.id.music_widget_play_pause, "setImageTintList", ColorStateList.valueOf(palette.playFg))
                        setColorStateList(R.id.music_widget_next, "setBackgroundTintList", ColorStateList.valueOf(palette.skipBg))
                        setColorStateList(R.id.music_widget_next, "setImageTintList", ColorStateList.valueOf(palette.skipFg))
                    }
                } else {
                    setTextColor(R.id.music_widget_title, context.getColor(R.color.music_widget_title))
                    setTextColor(R.id.music_widget_subtitle, context.getColor(R.color.music_widget_subtitle))
                    setColorStateList(R.id.music_widget_play_pause, "setBackgroundTintList", R.color.music_widget_play_bg)
                    setColorStateList(R.id.music_widget_play_pause, "setImageTintList", R.color.music_widget_play_fg)
                    if (!isSquare) {
                        setColorStateList(R.id.music_widget_next, "setBackgroundTintList", R.color.music_widget_skip_bg)
                        setColorStateList(R.id.music_widget_next, "setImageTintList", R.color.music_widget_icon)
                    }
                }

                // Tapping any non-button area opens Now Playing (when a song is loaded) or the library.
                val openIntent = openAppIntent(context, openNowPlaying = state.title != null)
                setOnClickPendingIntent(android.R.id.background, openIntent)
                setOnClickPendingIntent(R.id.music_widget_play_pause, if (hasSong) broadcastIntent(context, ACTION_PLAY_PAUSE, 1) else openIntent)
                if (!isSquare) {
                    setBoolean(R.id.music_widget_next, "setEnabled", state.canNext)
                    setOnClickPendingIntent(R.id.music_widget_next, broadcastIntent(context, ACTION_NEXT, 2))
                }

                // Previous button on Standard, Wide, Tall.
                if (tier == WidgetTier.Standard || tier == WidgetTier.Wide || tier == WidgetTier.Tall) {
                    setBoolean(R.id.music_widget_previous, "setEnabled", state.canPrevious)
                    setOnClickPendingIntent(R.id.music_widget_previous, broadcastIntent(context, ACTION_PREVIOUS, 3))
                    if (palette != null) {
                        setColorStateList(R.id.music_widget_previous, "setBackgroundTintList", ColorStateList.valueOf(palette.skipBg))
                        setColorStateList(R.id.music_widget_previous, "setImageTintList", ColorStateList.valueOf(palette.skipFg))
                    } else {
                        setColorStateList(R.id.music_widget_previous, "setBackgroundTintList", R.color.music_widget_skip_bg)
                        setColorStateList(R.id.music_widget_previous, "setImageTintList", R.color.music_widget_icon)
                    }
                }

                // Like button on Square, Standard, Wide, Tall.
                if (tier != WidgetTier.Compact) {
                    if (state.canLike) {
                        setViewVisibility(R.id.music_widget_like, View.VISIBLE)
                        setImageViewResource(
                            R.id.music_widget_like,
                            if (state.liked) R.drawable.music_widget_ic_favorite_filled else R.drawable.music_widget_ic_favorite,
                        )
                        if (palette != null) {
                            if (isSquare) {
                                setColorStateList(R.id.music_widget_like, "setBackgroundTintList", ColorStateList.valueOf(palette.squareLikeBg))
                                setColorStateList(
                                    R.id.music_widget_like,
                                    "setImageTintList",
                                    ColorStateList.valueOf(if (state.liked) palette.squareLikedFg else palette.squareUnlikedFg),
                                )
                            } else {
                                setColorStateList(
                                    R.id.music_widget_like,
                                    "setImageTintList",
                                    ColorStateList.valueOf(if (state.liked) palette.likedFg else palette.unlikedFg),
                                )
                            }
                        } else {
                            if (isSquare) {
                                setColorStateList(R.id.music_widget_like, "setBackgroundTintList", R.color.music_widget_skip_bg)
                            }
                            setColorStateList(
                                R.id.music_widget_like,
                                "setImageTintList",
                                if (state.liked) R.color.music_widget_liked else R.color.music_widget_icon,
                            )
                        }
                        setContentDescription(
                            R.id.music_widget_like,
                            context.getString(if (state.liked) R.string.music_widget_unlike else R.string.music_widget_like),
                        )
                        setOnClickPendingIntent(R.id.music_widget_like, broadcastIntent(context, ACTION_TOGGLE_LIKE, 4))
                    } else {
                        setViewVisibility(R.id.music_widget_like, View.GONE)
                    }
                }

                // Album context + Shuffle + Repeat on Wide and Tall.
                if (tier == WidgetTier.Wide || tier == WidgetTier.Tall) {
                    val album = state.album?.takeIf { it.isNotBlank() && it != state.title }
                    if (album != null) {
                        setTextViewText(R.id.music_widget_album, album)
                        setViewVisibility(R.id.music_widget_album, View.VISIBLE)
                        setTextColor(R.id.music_widget_album, palette?.secondary ?: context.getColor(R.color.music_widget_secondary_text))
                    } else {
                        setViewVisibility(R.id.music_widget_album, View.GONE)
                    }

                    setBoolean(R.id.music_widget_shuffle, "setEnabled", hasSong)
                    setBoolean(R.id.music_widget_repeat, "setEnabled", hasSong)
                    bindModeButton(
                        viewId = R.id.music_widget_shuffle,
                        iconRes = R.drawable.music_widget_ic_shuffle,
                        active = state.shuffle,
                        description = context.getString(if (state.shuffle) R.string.music_widget_shuffle_on else R.string.music_widget_shuffle_off),
                        palette = palette,
                        intent = broadcastIntent(context, ACTION_TOGGLE_SHUFFLE, 5),
                    )
                    val repeatOn = state.repeatMode != Player.REPEAT_MODE_OFF
                    bindModeButton(
                        viewId = R.id.music_widget_repeat,
                        iconRes = if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.music_widget_ic_repeat_one else R.drawable.music_widget_ic_repeat,
                        active = repeatOn,
                        description = context.getString(
                            when (state.repeatMode) {
                                Player.REPEAT_MODE_ALL -> R.string.music_widget_repeat_all
                                Player.REPEAT_MODE_ONE -> R.string.music_widget_repeat_one
                                else -> R.string.music_widget_repeat_off
                            },
                        ),
                        palette = palette,
                        intent = broadcastIntent(context, ACTION_CYCLE_REPEAT, 6),
                    )
                }
            }
        }

        private fun RemoteViews.bindModeButton(
            viewId: Int,
            iconRes: Int,
            active: Boolean,
            description: String,
            palette: WidgetPalette?,
            intent: PendingIntent,
        ) {
            setInt(viewId, "setBackgroundResource", if (active) R.drawable.music_widget_mode_on_bg else R.drawable.music_widget_mode_off_bg)
            setImageViewResource(viewId, iconRes)
            setContentDescription(viewId, description)
            setOnClickPendingIntent(viewId, intent)
            if (palette != null) {
                setColorStateList(
                    viewId,
                    "setBackgroundTintList",
                    // music_widget_mode_off_bg uses an @android:id/mask-only ripple: keep mask opaque so tap ripples show.
                    ColorStateList.valueOf(if (active) palette.modeOnBg else Color.WHITE),
                )
                setColorStateList(
                    viewId,
                    "setImageTintList",
                    ColorStateList.valueOf(if (active) palette.modeOnFg else palette.modeOffFg),
                )
            } else {
                if (active) {
                    setColorStateList(viewId, "setBackgroundTintList", R.color.music_widget_mode_on_bg)
                    setColorStateList(viewId, "setImageTintList", R.color.music_widget_liked)
                } else {
                    setColorStateList(viewId, "setBackgroundTintList", ColorStateList.valueOf(Color.WHITE))
                    setColorStateList(viewId, "setImageTintList", R.color.music_widget_secondary_text)
                }
            }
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
