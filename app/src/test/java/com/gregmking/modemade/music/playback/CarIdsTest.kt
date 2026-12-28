// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: app/src/test/java/com/gregmking/refrain/playback/CarIdsTest.kt
package com.gregmking.modemade.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarIdsTest {
    @Test
    fun aSongRemembersWhatItIsPlayedFrom() {
        val id = CarIds.song(123, PlayContext.Album(45))
        assertEquals(123L to PlayContext.Album(45), CarIds.song(id))
        assertEquals(CarIds.Play(PlayContext.Album(45), 123, shuffle = false), CarIds.play(id))
    }

    @Test
    fun smartListsAndPlaylistsRoundTrip() {
        assertEquals(PlayContext.Playlist(-1), CarIds.node(CarIds.playlist(-1)))
        val id = CarIds.song(7, PlayContext.Playlist(-3))
        assertEquals(7L to PlayContext.Playlist(-3), CarIds.song(id))
    }

    @Test
    fun artistsBrowseAndAllSongsPlays() {
        assertEquals(PlayContext.Artist(9), CarIds.node(CarIds.artist(9)))
        assertEquals(CarIds.Play(PlayContext.AllSongs, null, shuffle = true), CarIds.play(CarIds.SHUFFLE_ALL))
        val id = CarIds.song(5, PlayContext.AllSongs)
        assertEquals(CarIds.Play(PlayContext.AllSongs, 5, shuffle = false), CarIds.play(id))
    }

    @Test
    fun verifiedCarRequiresExpectedPackageUidAndSystemInstall() {
        val gearhead = "com.google.android.projection.gearhead"
        val system = android.content.pm.ApplicationInfo.FLAG_SYSTEM
        org.junit.Assert.assertTrue(CarIds.trustedCarIdentity(gearhead, true, system))
        org.junit.Assert.assertFalse(CarIds.trustedCarIdentity(gearhead, false, system))
        org.junit.Assert.assertFalse(CarIds.trustedCarIdentity(gearhead, true, 0))
        org.junit.Assert.assertFalse(CarIds.trustedCarIdentity("unknown", true, system))
    }

    @Test
    fun slotIdsRoundTripAndRangesBoundEveryLevel() {
        val first = CarIds.slot(5, 0, 8)
        val second = CarIds.slot(5, 2, 8)
        org.junit.Assert.assertNotEquals(first, second)
        assertEquals(CarIds.Play(PlayContext.Playlist(5), 8, false, 2), CarIds.play(second))
        assertEquals(CarIds.Range(CarIds.TAB_SONGS,500,650), CarIds.range(CarIds.range(CarIds.TAB_SONGS,500,650)))
        val ranges = CarLibrary.browseRanges(0, 1_000_000)
        org.junit.Assert.assertTrue(ranges.size <= 500)
        assertEquals(1_000_000, ranges.sumOf { it.second - it.first })
    }

    @Test
    fun junkIsIgnored() {
        assertNull(CarIds.play("123"))
        assertNull(CarIds.play("song:abc|album:1"))
        assertNull(CarIds.play("song:1|nonsense:2"))
        assertNull(CarIds.node(CarIds.TAB_ALBUMS))
        assertNull(CarIds.play(""))
    }
}
