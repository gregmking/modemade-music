package com.gregmking.modemade.music.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaInteractionRevisionTest {
    @Test fun sourceMetadataUpdatesDoNotInvalidateButRealTransitionsAndReplacementDo() {
        val revision = MediaInteractionRevision()
        assertEquals(0L, revision.value)
        revision.attachmentChanged()
        assertEquals(1L, revision.value)
        revision.timelineChanged(Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        assertEquals(1L, revision.value)
        revision.mediaTransition() // even the same media ID: repeat or duplicate queue occurrence
        assertEquals(2L, revision.value)
        revision.timelineChanged(Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
        assertEquals(2L, revision.value)
        revision.timelineChanged(Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        assertEquals(3L, revision.value)
        revision.attachmentChanged()
        assertEquals(4L, revision.value)
    }
}
