package com.gregmking.modemade.music.playback.widget

import com.gregmking.modemade.music.R

/**
 * The widget's layouts, from the size (dp) each needs. Every skin lays out all of them its own way. [ringDp] and
 * [progressDp] are how wide the song's progress is drawn: around the cover, or on its own.
 */
internal enum class WidgetTier(val layout: Int, val minWidthDp: Float, val minHeightDp: Float, val ringDp: Int = 0, val progressDp: Int = 0) {
    /** Two cells wide: the cover and Play. */
    Compact(R.layout.music_widget_compact, 130f, 56f, ringDp = 80),
    /** Three: the song between them. */
    Row(R.layout.music_widget_row, 230f, 56f, ringDp = 80),
    /** Four, with Next and how far along it is. The size it starts at. */
    Strip(R.layout.music_widget_strip, 310f, 72f, ringDp = 80, progressDp = 132),
    /** The same, too low for the progress. */
    Slim(R.layout.music_widget_strip, 310f, 56f, ringDp = 80),
    /** Mostly the cover. */
    Square(R.layout.music_widget_square, 140f, 140f, ringDp = 104),
    /** A small cover above the controls. */
    Standard(R.layout.music_widget_standard, 230f, 166f, ringDp = 80, progressDp = 246),
    /** The same, too low for the progress. */
    Low(R.layout.music_widget_standard, 230f, 146f, ringDp = 80),
    /** Cover beside the controls. */
    Wide(R.layout.music_widget_wide, 330f, 142f, progressDp = 176),
    /** A large cover above the controls. */
    Column(R.layout.music_widget_column, 200f, 260f, progressDp = 200),
    /** The same, with more of the player's buttons. */
    Tall(R.layout.music_widget_tall, 290f, 260f, progressDp = 328),
}
