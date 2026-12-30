package com.gregmking.modemade.music.playback.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.gregmking.modemade.design.api.WidgetCover
import com.gregmking.modemade.design.api.widgetCoverFile
import com.gregmking.modemade.music.MainActivity
import com.gregmking.modemade.music.MusicApplication
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.library.LibraryRepository
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.playback.ExternalAudioAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

/** The last three albums listened to, each a tap from playing again. Its layout and the covers' shapes belong to the skin. */
class JumpBackWidget : AppWidgetProvider() {

    /** An album as the widget shows it. */
    internal data class Album(val id: Long, val title: String, val artPath: String?)

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as? MusicApplication ?: return
        val pending = goAsync()
        MusicWidget.widgetScope.launch {
            try {
                updateAll(app, albums(app.library, app.userData).first())
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "JumpBackWidget"
        internal const val ALBUMS = 3
        private const val COVER_DP = 116
        private const val MIN_WIDTH_DP = 200f

        /** Larger text than this leaves two cells no room for covers under the heading. */
        private const val HEADING_UP_TO = 1.3f

        internal fun albums(library: LibraryRepository, userData: UserDataRepository): Flow<List<Album>> =
            combine(userData.recentAlbums(ALBUMS), library.albums) { recent, all ->
                val byId = all.associateBy { it.id }
                recent.mapNotNull { byId[it.albumId] }.map { Album(it.id, it.title, library.smallArt(it.artKey)?.path) }
            }

        /** Shows [albums] on every one of these widgets. Not for the main thread. */
        internal fun updateAll(context: Context, albums: List<Album>) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, JumpBackWidget::class.java))
            try {
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, albums))
            } catch (e: Exception) {
                Log.w(TAG, "Widget update failed", e)
            }
        }

        private fun views(context: Context, albums: List<Album>): RemoteViews {
            val shown = if (ExternalAudioAccess.hasLibraryPermission(context)) albums else emptyList()
            val cover = { path: String? -> path?.let { widgetCoverFile(File(it), least = (COVER_DP * context.resources.displayMetrics.density).roundToInt()) } }
            if (context.resources.configuration.fontScale <= HEADING_UP_TO) return layout(context, shown, cover = cover)
            return RemoteViews(mapOf(SizeF(MIN_WIDTH_DP, 110f) to layout(context, shown, heading = false, cover), SizeF(MIN_WIDTH_DP, 180f) to layout(context, shown, cover = cover)))
        }

        /** Without its [heading] there's more room for the covers. The albums say well enough what it is. */
        internal fun layout(context: Context, albums: List<Album>, heading: Boolean = true, cover: (String?) -> Bitmap?) = RemoteViews(context.packageName, R.layout.jump_back_widget).apply {
            setViewVisibility(R.id.jump_back_title, if (heading || albums.isEmpty()) View.VISIBLE else View.GONE)
            val density = context.resources.displayMetrics.density
            setViewVisibility(R.id.jump_back_empty, if (albums.isEmpty()) View.VISIBLE else View.GONE)
            setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 12,
                Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            for ((index, place) in Place.entries.withIndex()) {
                val album = albums.getOrNull(index)
                setViewVisibility(place.album, if (album == null) View.INVISIBLE else View.VISIBLE)
                if (album == null) continue
                val picture = cover(album.artPath)?.let { SelectedSkin.widgetCover(it, (COVER_DP * density).roundToInt(), place.shape, density) }
                setViewVisibility(place.cover, if (picture == null) View.GONE else View.VISIBLE)
                setViewVisibility(place.placeholder, if (picture == null) View.VISIBLE else View.GONE)
                if (picture != null) setImageViewBitmap(place.cover, picture)
                setTextViewText(place.label, album.title)
                setContentDescription(place.album, context.getString(R.string.jump_back_play, album.title))
                setOnClickPendingIntent(place.album, MusicWidget.broadcastIntent(context, MusicWidget.ACTION_PLAY_ALBUM, 20 + index, album.id))
            }
        }

        private enum class Place(val shape: WidgetCover, val album: Int, val placeholder: Int, val cover: Int, val label: Int) {
            First(WidgetCover.First, R.id.jump_back_album_1, R.id.jump_back_placeholder_1, R.id.jump_back_cover_1, R.id.jump_back_name_1),
            Second(WidgetCover.Second, R.id.jump_back_album_2, R.id.jump_back_placeholder_2, R.id.jump_back_cover_2, R.id.jump_back_name_2),
            Third(WidgetCover.Third, R.id.jump_back_album_3, R.id.jump_back_placeholder_3, R.id.jump_back_cover_3, R.id.jump_back_name_3),
        }
    }
}
