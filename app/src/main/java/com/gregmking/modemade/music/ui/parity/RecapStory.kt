package com.gregmking.modemade.music.ui.parity

import android.content.res.Resources
import android.text.format.DateFormat
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.ListeningSummary
import com.gregmking.modemade.music.library.playedMinutes
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.Year
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A number large enough to be the page, and what it counts. */
internal class RecapFigure(val value: String, val unit: String)

/** One page of a year's recap: the words, already written, and what a picture needs. The skin lays it out. */
internal sealed interface RecapStory {
    /** [days] holds each day of the year from 0 to 1, or null for one still to come. */
    class Time(val total: RecapFigure, val line: String, val days: List<Float?>, val busiest: Int?, val busiestDay: String?,
        val busiestTime: String?, val busiestLine: String?, val picture: String) : RecapStory
    class Artist(val name: String, val artwork: String?, val total: RecapFigure, val time: String, val line: String, val ranked: List<Pair<String, String>>) : RecapStory
    class Album(val title: String, val artist: String?, val artwork: String?, val plays: RecapFigure, val time: String, val line: String) : RecapStory
    class Song(val title: String, val artist: String?, val artwork: String?, val plays: RecapFigure, val time: String, val line: String) : RecapStory
    /** [hours] holds each hour of a day from 0 to 1. */
    class Hour(val name: String, val line: String, val label: String, val hours: List<Float>, val peak: Int, val time: String, val days: String, val picture: String) : RecapStory
    /** The picture people share, made of the pages before it. */
    class Share(val year: Int, val title: String, val time: Time, val artist: Artist?, val album: Album?) : RecapStory
}

/** Hours once there are enough of them, else minutes. */
internal fun recapFigure(resources: Resources, ms: Long, format: NumberFormat): RecapFigure {
    val minutes = playedMinutes(ms)
    if (minutes < 120) return RecapFigure(format.format(minutes), resources.getQuantityString(R.plurals.ui_recap_unit_minutes, minutes.toInt()))
    val hours = minutes / 60
    return RecapFigure(format.format(hours), resources.getQuantityString(R.plurals.ui_recap_unit_hours, hours.toInt()))
}

/** "6 h 12 min", "38 h" or "45 min". */
internal fun recapTime(resources: Resources, ms: Long, whole: Boolean = false): String {
    val minutes = playedMinutes(ms)
    val hours = minutes / 60
    return when {
        hours == 0L -> resources.getString(R.string.ui_parity_minutes_short, minutes)
        whole || minutes % 60 == 0L -> resources.getString(R.string.ui_recap_hours_short, hours)
        else -> resources.getString(R.string.ui_recap_hours_minutes_short, hours, minutes % 60)
    }
}

internal fun recapStories(summary: ListeningSummary, year: Int, library: MusicLibraryUiState, resources: Resources, locale: Locale,
    is24Hour: Boolean, today: LocalDate, artwork: (String?) -> String?): List<RecapStory> {
    val format = NumberFormat.getIntegerInstance(locale)
    val patterns = summary.patterns
    fun plays(count: Int) = RecapFigure(format.format(count), resources.getQuantityString(R.plurals.ui_recap_unit_plays, count))

    val total = recapFigure(resources, summary.totals.ms, format)
    val most = patterns.busiestDayMs.coerceAtLeast(1L).toFloat()
    val day = patterns.busiestDay?.let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale).format(it) }
    val dayHours = (playedMinutes(patterns.busiestDayMs) / 60).toInt()
    val time = RecapStory.Time(
        total = total,
        line = resources.getString(if (year == today.year) R.string.ui_recap_time_this_year else R.string.ui_recap_time_that_year, total.unit, year),
        days = (1..Year.of(year).length()).map { number ->
            val date = LocalDate.ofYearDay(year, number)
            if (date > today) null else ((patterns.byDay[date] ?: 0L) / most).coerceIn(0f, 1f)
        },
        busiest = patterns.busiestDay?.takeIf { it.year == year }?.let { it.dayOfYear - 1 },
        busiestDay = day,
        busiestTime = day?.let { recapTime(resources, patterns.busiestDayMs) },
        busiestLine = day?.let {
            if (dayHours >= 2) resources.getString(R.string.ui_recap_busiest_hours, it, format.format(dayHours))
            else resources.getString(R.string.ui_recap_busiest, it)
        },
        picture = day?.let { resources.getString(R.string.ui_recap_days_picture_busiest, it) } ?: resources.getString(R.string.ui_recap_days_picture),
    )
    val artist = summary.topArtists.firstOrNull()?.let { top ->
        val second = summary.topArtists.getOrNull(1)
        val figure = recapFigure(resources, top.ms, format)
        val together = resources.getString(R.string.ui_recap_together, figure.value, figure.unit)
        RecapStory.Artist(top.name, artwork(top.artKey), figure, resources.getString(R.string.ui_recap_figure, figure.value, figure.unit),
            line = when {
                second == null -> together
                // Only said when it's true.
                second.ms <= top.ms * 0.65 -> resources.getString(R.string.ui_recap_together_alone, together)
                else -> resources.getString(R.string.ui_recap_together_second, together, second.name)
            },
            ranked = summary.topArtists.take(5).map { it.name to recapTime(resources, it.ms, whole = true) })
    }
    val album = summary.topAlbums.firstOrNull()?.let { top ->
        RecapStory.Album(top.title, top.artist, artwork(top.artKey), plays(top.plays), recapTime(resources, top.ms), resources.getString(R.string.ui_recap_album, top.title))
    }
    val song = summary.topSongs.firstOrNull()?.let { top ->
        val track = library.tracks.firstOrNull { it.id == top.songId }
        RecapStory.Song(top.title, top.artist, track?.largeArtworkPath ?: track?.artworkPath, plays(top.plays), recapTime(resources, top.ms), resources.getString(R.string.ui_recap_song))
    }
    val hour = patterns.peakHour?.let { peak ->
        val name = hourFormat(locale, is24Hour).format(LocalTime.of(peak, 0))
        val top = patterns.byHour[peak].coerceAtLeast(1L).toFloat()
        RecapStory.Hour(name, resources.getString(R.string.ui_recap_hour), resources.getString(R.string.ui_recap_busiest_hour),
            patterns.byHour.map { it / top }, peak, recapTime(resources, patterns.byHour[peak]),
            resources.getQuantityString(R.plurals.ui_recap_days, patterns.activeDays, patterns.activeDays).let {
                if (patterns.longestStreak < 3) it else resources.getString(R.string.ui_recap_days_in_a_row, it, patterns.longestStreak)
            }, resources.getString(R.string.ui_recap_hours_picture, name))
    }
    return listOfNotNull(time, artist, album, song, hour, RecapStory.Share(year, resources.getString(R.string.ui_recap_share_title, year), time, artist, album))
}
