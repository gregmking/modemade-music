package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.presentation.MusicTrackUi
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import org.junit.Assert.*
import org.junit.Test

class MusicPresentationTest {
    @Test fun queueCommandsUseCanonicalIndexAndCompleteDisplayOrder() {
        assertEquals(listOf(QueuePosition(2, 3), QueuePosition(3, 1)),
            upcomingQueuePositions(listOf(2, 0, 3, 1), 0, 4))
        assertTrue(upcomingQueuePositions(listOf(0, 1), -1, 2).isEmpty())
    }

    @Test fun duplicateSongQueueOccurrencesHaveDistinctGestureKeys() {
        val song = PlaybackTrack(1L,"content://test/1","A","Artist","Album",1000L)
        val before = PlaybackState(queue = listOf(song,song), currentIndex = 0)
        val next = before.copy(currentIndex = 1)
        assertNotEquals(before.interactionKey(), next.interactionKey())
        assertNotEquals(before.interactionKey(), before.copy(interactionRevision = 1L).interactionKey())
        assertEquals(before.interactionKey(), before.copy(positionMs = 900L).interactionKey())
    }

    @Test fun zeroOrUnknownDurationDoesNotExposeASeekFraction() {
        assertNull(mediaFraction(100L, 0L))
        assertEquals(0f, mediaFraction(-1L, 100L) ?: -1f, 0f)
        assertEquals(1f, mediaFraction(150L, 100L) ?: -1f, 0f)
    }

    @Test fun groupingNeverReordersBackendQueueOrder() {
        val tracks = listOf(track(1,"A"), track(2,"The B"), track(3,"A variant"))
        val sections = songSections(tracks) { it.title.take(1) }
        assertEquals(listOf("A","T","A"), sections.map { it.first })
        assertEquals(tracks, sections.flatMap { it.second })
    }

    @Test fun albumTracksKeepDiscAndTrackOrderAndExcludeOtherAlbums() {
        val tracks = listOf(track(3,"Third",disc=2,no=1), track(1,"First",disc=1,no=1),
            track(2,"Second",disc=1,no=2), track(4,"Other",album=99L))
        assertEquals(listOf(1L,2L,3L), albumTracks(tracks,10L).map { it.id })
    }

    private fun track(id: Long, title: String, album: Long = 10L, disc: Int? = null, no: Int? = null) =
        MusicTrackUi(id,title,"Artist","Album",album,1L,1000L,"content://test/$id",null,null,no,disc)
}
