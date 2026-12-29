// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: app/src/main/java/com/gregmking/refrain/AppShortcuts.kt
package com.gregmking.modemade.music

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Canvas
import android.graphics.drawable.Icon
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap

/**
 * Long-press shortcuts on the launcher icon: Shuffle all, Liked songs, and Search.
 * Registered dynamically so debug and release builds always target their own package name and
 * pick up per-app language changes automatically.
 */
object AppShortcuts {
    const val ACTION_SHUFFLE_ALL = "com.gregmking.modemade.music.SHUFFLE_ALL"
    const val ACTION_OPEN_LIKED = "com.gregmking.modemade.music.OPEN_LIKED"
    const val ACTION_OPEN_SEARCH = "com.gregmking.modemade.music.OPEN_SEARCH"

    const val ID_SHUFFLE_ALL = "shuffle_all"
    const val ID_LIKED_SONGS = "liked_songs"
    const val ID_SEARCH = "search"

    fun publish(context: Context) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        val shortcuts = listOf(
            shortcut(context, ID_SHUFFLE_ALL, R.string.music_widget_shortcut_shuffle, R.drawable.music_widget_ic_shuffle, ACTION_SHUFFLE_ALL),
            shortcut(context, ID_LIKED_SONGS, R.string.music_widget_shortcut_liked, R.drawable.music_widget_ic_favorite_filled, ACTION_OPEN_LIKED),
            shortcut(context, ID_SEARCH, R.string.music_widget_shortcut_search, R.drawable.music_widget_ic_search, ACTION_OPEN_SEARCH),
        )
        // Refused while the phone is locked, rate-limited or past the launcher's limit: the shortcuts stay as they were.
        try { manager.dynamicShortcuts = shortcuts } catch (_: RuntimeException) {}
    }

    fun reportUsed(context: Context, id: String) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        try { manager.reportShortcutUsed(id) } catch (_: RuntimeException) {}
    }

    private fun shortcut(
        context: Context,
        id: String,
        @StringRes label: Int,
        @DrawableRes iconRes: Int,
        action: String,
    ): ShortcutInfo = ShortcutInfo.Builder(context, id)
        .setShortLabel(context.getString(label))
        .setIcon(adaptiveShortcutIcon(context, iconRes))
        .setIntent(intent(context, action))
        .build()

    /** Reuses the app if it's open (MainActivity.onNewIntent) rather than closing it and starting over. */
    internal fun intent(context: Context, action: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Renders a Material You tinted adaptive shortcut icon matching Pixel's first-party apps. */
    private fun adaptiveShortcutIcon(context: Context, @DrawableRes iconRes: Int): Icon {
        val size = 108
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val bg = ContextCompat.getColor(context, R.color.music_widget_play_bg)
        val fg = ContextCompat.getColor(context, R.color.music_widget_play_fg)
        canvas.drawColor(bg)
        ContextCompat.getDrawable(context, iconRes)?.mutate()?.let { drawable ->
            drawable.setTint(fg)
            val pad = (size * 0.30f).toInt()
            drawable.setBounds(pad, pad, size - pad, size - pad)
            drawable.draw(canvas)
        }
        return Icon.createWithAdaptiveBitmap(bitmap)
    }
}
