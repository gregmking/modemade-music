package com.gregmking.modemade.music.ui
import com.gregmking.modemade.music.ui.parity.*
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.*
import org.junit.Assert.*
import org.junit.Test

class MusicIntegratedAuditTest {
    @Test fun collectionQueueAvailableForFreshAndNormalButNotTransientExternal() {
        val external=PlaybackTrack(-1L,"content://test/file","Audio","",null,10000L,isExternal=true)
        val normal=PlaybackTrack(2L,"content://media/external/audio/media/2","Song","Artist",null,10000L)
        assertTrue(canEnqueueCollection(PlaybackState(connected=true)))
        assertTrue(canEnqueueCollection(PlaybackState(connected=true,queue=listOf(normal),currentIndex=0)))
        assertFalse(canEnqueueCollection(PlaybackState()))
        assertFalse(canEnqueueCollection(PlaybackState(connected=true,queue=listOf(external),currentIndex=0)))
    }

    @Test fun staleStoredDuplicateNeverFallsBackToSongId() {
        val track=MusicTrackUi(3L,"Song","Artist","Album",1L,2L,1000L,"content://test/song",null,null,null,null)
        val slot=MusicPlaylistEntryUi(2,track)
        val detail=MusicPlaylistDetailUiState(1L,"Playlist",loading=false,entries=listOf(slot),editable=true,slotIds=listOf(3L,9L,3L))
        assertTrue(canPlayStoredPlaylistSlot(detail,slot))
        assertFalse(canPlayStoredPlaylistSlot(detail.copy(editable=false),slot))
        assertFalse(canPlayStoredPlaylistSlot(detail.copy(slotIds=listOf(3L,9L,8L)),slot))
    }

    @Test fun temporalAxisMirrorsMondayWithItsLabel() {
        assertEquals(0,chartBucketIndex(0,7,false))
        assertEquals(6,chartBucketIndex(0,7,true))
        assertEquals(0,chartBucketIndex(6,7,true))
    }
}
