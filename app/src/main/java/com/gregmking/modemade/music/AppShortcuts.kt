// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: app/src/main/java/com/gregmking/refrain/AppShortcuts.kt
package com.gregmking.modemade.music

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.gregmking.modemade.design.api.shortcutIcon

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
            shortcut(context, ID_SHUFFLE_ALL, R.string.shuffle_all, R.drawable.music_widget_ic_shuffle, ACTION_SHUFFLE_ALL),
            shortcut(context, ID_LIKED_SONGS, R.string.liked_songs, R.drawable.music_widget_ic_favorite_filled, ACTION_OPEN_LIKED),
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
        .setIcon(SelectedSkin.shortcutIcon(context, iconRes))
        .setIntent(intent(context, action))
        .build()

    /** Reuses the app if it's open (MainActivity.onNewIntent) rather than closing it and starting over. */
    internal fun intent(context: Context, action: String): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}
