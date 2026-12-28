package com.gregmking.modemade.music

import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.playback.PlaybackTrack
import com.gregmking.modemade.music.presentation.MusicExternalOpenResult
import org.junit.Assert.*
import org.junit.Test

class ExternalNavigationStateTest {
    @Test fun newerDispatchRetiresOlderAndConsumeIsOneShot() {
        val nav = ExternalNavigationState()
        val one = nav.begin()
        val two = nav.begin()
        val first = MusicExternalOpenResult(null,"content://files/1",2L)
        val second = MusicExternalOpenResult(null,"content://files/2",2L)
        nav.complete(one,first)
        assertNull(nav.pending)
        nav.complete(two,second)
        assertEquals(ExternalNavigationRequest(two,second),nav.pending)
        nav.consume(one)
        assertNotNull(nav.pending)
        nav.consume(two)
        assertNull(nav.pending)
    }

    @Test fun indexedOpenMatchesExistingTrackButExternalRequiresRealMatchingCurrent() {
        val indexed = ExternalNavigationRequest(1,MusicExternalOpenResult(9L,null,3L))
        val local = PlaybackTrack(9L,"content://media/external_primary/audio/media/9","Local","Artist","Album",1000L)
        assertTrue(externalPlayerReady(indexed,PlaybackState(connected=true,queue=listOf(local),currentIndex=0,interactionRevision=3L)))
        val external = ExternalNavigationRequest(2,MusicExternalOpenResult(null,"content://files/new",3L))
        val old = PlaybackTrack(-1L,"content://files/old","Old","",null,1000L,isExternal=true)
        val base = PlaybackState(connected=true,queue=listOf(old),currentIndex=0,interactionRevision=3L)
        assertFalse(externalPlayerReady(external,base))
        assertFalse(externalPlayerReady(external,base.copy(queue=listOf(old.copy(uri=null)))))
        assertTrue(externalPlayerReady(external,base.copy(queue=listOf(old.copy(uri=null)),interactionRevision=4L)))
        assertTrue(externalPlayerReady(external,base.copy(queue=listOf(old.copy(uri="content://files/new")))))
        assertFalse(externalPlayerReady(external,base.copy(connected=false)))
    }
}
