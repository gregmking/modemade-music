package com.gregmking.modemade.music.playback.widget

import com.gregmking.modemade.music.R

/**
 * The widget's layouts, from the size (dp) each needs. Every skin lays out all of them its own way. Android takes the
 * closest that fits, so one can stand for two sizes. A cell is about 61 x 61 on Nothing's home screen, where each more
 * adds 77.5, and larger on a Pixel. [ringDp] and [progressDp] are how wide the song's progress is drawn: around the
 * cover, or on its own. In a [low] one the buttons are as tall as there's room for; in a [tight] one, two cells
 * high, everything is a little smaller.
 */
internal enum class WidgetTier(
    val layout: Int, val minWidthDp: Float, val minHeightDp: Float, val ringDp: Int = 0, val progressDp: Int = 0, val low: Boolean = false,
    val tight: Boolean = false,
) {
    /** Two cells wide: the cover and Play. */
    LowCompact(R.layout.music_widget_compact, 130f, 56f, ringDp = 80, low = true),
    Compact(R.layout.music_widget_compact, 130f, 72f, ringDp = 80),
    /** Three: the song between them. */
    LowRow(R.layout.music_widget_row, 205f, 56f, ringDp = 80, low = true),
    Row(R.layout.music_widget_row, 205f, 72f, ringDp = 80),
    /** Four, with Next and how far along it is. The size it starts at. */
    Strip(R.layout.music_widget_strip, 310f, 72f, ringDp = 80, progressDp = 132),
    /** The same, too low for the progress. */
    LowStrip(R.layout.music_widget_strip, 310f, 56f, ringDp = 80, low = true),
    /** Mostly the cover. */
    Square(R.layout.music_widget_square, 130f, 130f, ringDp = 104, tight = true),
    /** The same, with room for Previous in a skin that has it there. */
    RoomySquare(R.layout.music_widget_square, 156f, 130f, ringDp = 104, tight = true),
    /** The same, larger. Without it Android takes [Low] for three cells by three. */
    LargeSquare(R.layout.music_widget_square, 190f, 190f, ringDp = 104),
    /** A small cover above the controls. */
    Standard(R.layout.music_widget_standard, 230f, 166f, ringDp = 80, progressDp = 246),
    /** The same, smaller, and too low for the progress. */
    Low(R.layout.music_widget_standard, 205f, 132f, ringDp = 80, tight = true),
    /** Cover beside the controls. */
    Wide(R.layout.music_widget_wide, 330f, 150f, progressDp = 176),
    /** The same, a cell lower. */
    LowWide(R.layout.music_widget_wide, 330f, 132f, progressDp = 176, tight = true),
    /** A large cover above the controls. */
    Column(R.layout.music_widget_column, 200f, 260f, progressDp = 200),
    /** The same, with more of the player's buttons. */
    Tall(R.layout.music_widget_tall, 280f, 260f, progressDp = 328);

    /** What Android knows it by. Those whose parts are made smaller have a name of their own: see the resource. */
    val drawn: Int get() = if (!low && !tight) layout else when (layout) {
        R.layout.music_widget_compact -> R.layout.music_widget_compact_small
        R.layout.music_widget_row -> R.layout.music_widget_row_small
        R.layout.music_widget_strip -> R.layout.music_widget_strip_small
        R.layout.music_widget_square -> R.layout.music_widget_square_small
        R.layout.music_widget_standard -> R.layout.music_widget_standard_small
        R.layout.music_widget_wide -> R.layout.music_widget_wide_small
        else -> layout
    }
}
