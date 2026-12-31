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

    @Test fun aSongsRowCountsTheAlbumsHeadAndItsDiscHeadings() {
        val one = listOf(track(1, "A"), track(2, "B"))
        val two = listOf(track(3, "C"))
        assertEquals(2, albumRowIndex(listOf(one), 2))
        assertEquals(3, albumRowIndex(listOf(one, two), 2))
        assertEquals(5, albumRowIndex(listOf(one, two), 3))
        assertEquals(null, albumRowIndex(listOf(one, two), 9))
    }

    private fun track(id: Long, title: String, album: Long = 10L, disc: Int? = null, no: Int? = null) =
        MusicTrackUi(id,title,"Artist","Album",album,1L,1000L,"content://test/$id",null,null,no,disc)
}
