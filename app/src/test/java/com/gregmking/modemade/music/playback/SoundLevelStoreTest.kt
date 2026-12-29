package com.gregmking.modemade.music.playback

import com.gregmking.modemade.design.api.LevelTap
import com.gregmking.modemade.music.ui.audioFormatName
import com.gregmking.modemade.music.ui.audioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SoundLevelStoreTest {
    @Test fun aSongsLevelsAreKeptUntilOthersPushThemOut() {
        val store = SoundLevelStore()
        val first = store.of("1")
        repeat(5) { store.of("other $it") }
        assertSame(first, store.of("1"))
        repeat(6) { store.of("later $it") }
        assertNotSame(first, store.of("1"))
    }

    @Test fun samplesLandWhereTheyArePlayed() {
        val levels = SoundLevelStore().of("1")
        val tap = LevelTap()
        // A second of loud sound, a minute in.
        tap.start(levels, 60_000_000L, 1000)
        repeat(1000) { tap.frame(0.25f) }
        assertNotNull(levels.at(60_500f / 120_000f, 120_000L))
        assertNull(levels.at(10_000f / 120_000f, 120_000L))
    }

    @Test fun formatsHaveTheNamesPeopleUse() {
        assertEquals("FLAC", audioFormatName("audio/flac", "a.flac"))
        assertEquals("MP3", audioFormatName("audio/mpeg", "a.mp3"))
        assertEquals("AAC", audioFormatName("audio/mp4", "a.m4a"))
        assertEquals("AIFF", audioFormatName("application/octet-stream", "a.aiff"))
        assertNull(audioFormatName(null, "song"))
    }

    @Test fun qualityIsDepthAndRateOrElseBitrate() {
        assertEquals("24/96", audioQuality(24, 96_000, 3_000_000))
        assertEquals("16/44.1", audioQuality(16, 44_100, null))
        assertEquals("320 kbps", audioQuality(null, 44_100, 320_000))
        assertNull(audioQuality(null, null, null))
    }
}
