package com.gregmking.modemade.music.playback

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlaybackParityStateTest {
    @Test fun sameSessionExtrasRetainSleepAudioAndPlaybackSettings() {
        val timer = SleepTimer(endsAt = 42_000)
        val extras = SessionExtras.bundle(timer, 9).apply {
            putString(PlaybackService.ERROR_EXTRA, "unavailable")
            putBoolean(PlaybackService.NORMALIZATION_EXTRA, true)
            putInt(PlaybackService.CROSSFADE_EXTRA, 6)
        }
        assertEquals(timer, SessionExtras.sleepTimer(extras))
        assertEquals(9, SessionExtras.audioSession(extras))
        assertEquals("unavailable", extras.getString(PlaybackService.ERROR_EXTRA))
        assertTrue(extras.getBoolean(PlaybackService.NORMALIZATION_EXTRA))
        assertEquals(6, extras.getInt(PlaybackService.CROSSFADE_EXTRA))
    }

    @Test fun deleteRemovesEveryOccurrenceFromHighestIndexFirst() {
        assertEquals(listOf(4, 2, 0), matchingQueueIndices(listOf("7", "8", "7", "9", "7"), 7L))
        assertTrue(matchingQueueIndices(listOf("7", "8"), 9L).isEmpty())
        assertTrue(Commands.REMOVE_SONG in Commands.all)
    }

    @Test fun upcomingIsDisplayOrderNotCanonicalIndex() {
        val shuffled = listOf(3, 1, 4, 0, 2)
        assertTrue(isUpcomingIndex(shuffled, 4, 0))
        assertFalse(isUpcomingIndex(shuffled, 4, 3))
        assertFalse(isUpcomingIndex(shuffled, 4, 4))
        assertFalse(isUpcomingIndex(shuffled, 4, 99))
        assertFalse(isUpcomingIndex(shuffled, 99, 0))
    }

    @Test fun sleepArgumentsRestrictUnexpectedOrExcessiveIntervals() {
        val allowed = listOf(0, -1, -5, -15, 1, 30, 1440)
        val refused = listOf(Int.MIN_VALUE, -16, -2, 1441, Int.MAX_VALUE)
        for (minutes in allowed) {
            assertTrue(SleepArgs.isValid(minutes))
            assertEquals(minutes, SleepArgs.minutes(SleepArgs.bundle(minutes)))
        }
        for (minutes in refused) assertFalse(SleepArgs.isValid(minutes))
        assertTrue(Commands.SET_SLEEP_TIMER in Commands.all)
    }
}
