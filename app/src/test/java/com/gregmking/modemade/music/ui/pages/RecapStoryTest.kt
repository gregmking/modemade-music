package com.gregmking.modemade.music.ui.pages

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.common.ListenPatterns
import com.gregmking.modemade.music.library.*
import com.gregmking.modemade.music.library.db.*
import com.gregmking.modemade.music.presentation.MusicLibraryUiState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RecapStoryTest {
    private val resources get() = ApplicationProvider.getApplicationContext<Application>().resources
    private val hour = 3_600_000L
    private val busiest = LocalDate.of(2026, 3, 14)

    private fun stories(artists: List<TopArtist> = emptyList(), days: Map<LocalDate, Long> = mapOf(busiest to 6 * hour, busiest.plusDays(1) to 3 * hour)) = recapStories(
        ListeningSummary(ListenTotals(20, 212 * hour, 5, 2, false), emptyList(), artists, emptyList(),
            ListenPatterns(List(24) { if (it == 8) 9 * hour else 0L }, List(7) { 0L }, List(12) { 0L }, 2, 2, busiest, 6 * hour, byDay = days), 0),
        2026, MusicLibraryUiState(), resources, Locale.US, false, LocalDate.of(2026, 3, 20)) { it }

    @Test fun daysStillToComeAreNotDaysWithoutMusic() {
        val time = stories().first() as RecapStory.Time
        assertEquals(365, time.days.size)
        assertEquals(1f, time.days[busiest.dayOfYear - 1])
        assertEquals(0.5f, time.days[busiest.dayOfYear])
        assertEquals(0f, time.days[0])
        assertNull(time.days[LocalDate.of(2026, 3, 21).dayOfYear - 1])
        assertEquals(busiest.dayOfYear - 1, time.busiest)
        assertEquals("212", time.total.value)
    }

    @Test fun pagesWithNothingToSayAreLeftOut() {
        assertEquals(listOf(RecapStory.Time::class, RecapStory.Hour::class, RecapStory.Share::class), stories().map { it::class })
    }

    @Test fun onlyAClearFavoriteIsCalledOne() {
        fun line(second: Long) = (stories(listOf(artist("Northline", 40 * hour), artist("Vale", second)))[1] as RecapStory.Artist).line
        assertNotEquals(line(10 * hour), line(39 * hour))
        assertTrue(line(39 * hour).contains("Vale"))
        assertFalse(line(10 * hour).contains("Vale"))
    }

    private fun artist(name: String, ms: Long) = TopArtist(name, 1, ms, null, null)
}
