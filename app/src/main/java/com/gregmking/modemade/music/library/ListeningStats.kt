package com.gregmking.modemade.music.library

import com.gregmking.modemade.common.ListenPatterns
import com.gregmking.modemade.common.StatsRange
import com.gregmking.modemade.common.playedMinutes
import com.gregmking.modemade.music.library.db.ListenTotals
import com.gregmking.modemade.music.library.db.PlayStamp
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.TopAlbum
import com.gregmking.modemade.music.library.db.TopArtist
import com.gregmking.modemade.music.library.db.TopSong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the stats page and the recap show for a range. */
data class ListeningSummary(
    val totals: ListenTotals,
    val topSongs: List<TopSong>,
    val topArtists: List<TopArtist>,
    val topAlbums: List<TopAlbum>,
    val patterns: ListenPatterns,
    /** Artists heard for the first time in the range. */
    val newArtists: Int,
) {
    val isEmpty: Boolean get() = totals.plays == 0
}

/** Reads listening stats from the play history; see StatsDao. */
@Singleton
class ListeningStats @Inject constructor(db: MusicDatabase) {
    private val dao = db.stats()

    /** Emits again whenever a listen is added or an in-progress listen's played time grows. */
    val changes: Flow<PlayStamp> = dao.observeStamp().distinctUntilChanged()

    /** Distinct calendar years in [zone] that contain at least one listen, newest first. */
    suspend fun playYears(zone: ZoneId): List<Int> {
        val candidates = dao.utcPlayYears()
            .flatMap { listOf(it - 1, it, it + 1) }
            .distinct()
            .sortedDescending()
        return candidates.filter { year ->
            val range = StatsRange.year(year, zone)
            dao.hasPlay(range.from, range.to)
        }
    }

    suspend fun hasRecap(year: Int, zone: ZoneId): Boolean {
        val range = StatsRange.year(year, zone)
        return dao.hasPlay(range.from, range.to)
    }

    suspend fun summary(range: StatsRange, zone: ZoneId, top: Int = TOP): ListeningSummary = ListeningSummary(
        totals = dao.totals(range.from, range.to),
        topSongs = dao.topSongs(range.from, range.to, top),
        topArtists = dao.topArtists(range.from, range.to, top),
        topAlbums = dao.topAlbums(range.from, range.to, top),
        patterns = ListenPatterns.of(dao.times(range.from, range.to), zone),
        newArtists = dao.newArtists(range.from, range.to),
    )

    /** Whole minutes played in [range], never 0 once any listening time has been recorded. */
    suspend fun minutes(range: StatsRange): Long = playedMinutes(dao.totals(range.from, range.to).ms)

    private companion object {
        const val TOP = 5
    }
}
