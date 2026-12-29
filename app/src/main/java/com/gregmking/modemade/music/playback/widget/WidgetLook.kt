package com.gregmking.modemade.music.playback.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.View
import com.gregmking.modemade.design.api.WidgetCover
import com.gregmking.modemade.design.api.WidgetPalette
import com.gregmking.modemade.music.SelectedSkin
import java.io.File
import kotlin.math.roundToInt

/** A cover as the widgets show it, with the colors the skin takes from it, if it takes any. */
internal class WidgetLook(val whole: Bitmap, val row: Bitmap, val large: Bitmap, val light: WidgetPalette?, val dark: WidgetPalette?)

internal object WidgetLooks {
    private const val WHOLE_DP = 200
    private const val ROW_DP = 88
    private const val LARGE_PX = 480

    private val cache = LruCache<String, WidgetLook>(2)

    fun load(context: Context, path: String): WidgetLook? {
        val file = File(path)
        if (!file.isFile) return null
        val density = context.resources.displayMetrics.density
        val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val key = "$path|${file.lastModified()}|$density|$rtl"
        cache.get(key)?.let { return it }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val shortest = minOf(bounds.outWidth, bounds.outHeight)
        if (shortest <= 0) return null
        var sample = 1
        while (shortest / (sample * 2) >= LARGE_PX) sample *= 2
        val cover = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        return WidgetLook(
            whole = SelectedSkin.widgetCover(cover, (WHOLE_DP * density).roundToInt(), WidgetCover.Song, density, rtl),
            row = SelectedSkin.widgetCover(cover, (ROW_DP * density).roundToInt(), WidgetCover.Row, density, rtl),
            large = cover,
            light = SelectedSkin.widgetPalette(cover, dark = false),
            dark = SelectedSkin.widgetPalette(cover, dark = true),
        ).also { cache.put(key, it) }
    }
}

/** The widget's layouts, from the size (dp) each needs. A skin may lay out any of them its own way. */
internal enum class WidgetTier(val minWidthDp: Float, val minHeightDp: Float) {
    /** One low row. */
    Compact(170f, 56f),
    /** The cover, or the time, on its own. */
    Square(110f, 110f),
    /** One row with the progress in it. The size it starts at. */
    Strip(290f, 84f),
    /** Cover beside the controls. */
    Standard(240f, 118f),
    /** The same with shuffle and repeat. */
    Wide(330f, 118f),
    /** Cover above the controls. */
    Tall(210f, 210f),
}
