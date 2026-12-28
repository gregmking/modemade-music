@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import androidx.media3.common.Player
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SessionControlsTest {
    @Test fun queueMutationIsNeverDelegatedToController() {
        val commands = transportCommands()
        assertFalse(commands.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertFalse(commands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertFalse(commands.contains(Player.COMMAND_SET_PLAYLIST_METADATA))
        assertTrue(commands.contains(Player.COMMAND_PLAY_PAUSE))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(commands.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(commands.contains(Player.COMMAND_GET_CURRENT_MEDIA_ITEM))
        assertTrue(commands.contains(Player.COMMAND_GET_METADATA))
    }

    @Test fun identityMustMatchUidAndPackage() {
        assertTrue(ownsController("music", 123, "music", 123))
        assertFalse(ownsController("other", 123, "music", 123))
        assertFalse(ownsController("music", 456, "music", 123))
    }

    @Test fun onlyIndexedMediaStoreAudioUrisAreAccepted() {
        assertTrue(isLocalAudioUri("content://media/external_primary/audio/media/123"))
        assertTrue(isLocalAudioUri("content://media/1234-5678/audio/media/123"))
        for (invalid in listOf("file:///sdcard/song.mp3", "https://example.org/song.mp3",
                "content://other/audio/media/123", "content://media/external/video/media/123",
                "content://media/external/audio/media", "content://media/external/audio/media/123?foo=bar",
                "content://media/external/audio/media/notanid")) assertFalse(invalid, isLocalAudioUri(invalid))
    }

    @Test fun transportShowsPauseOnlyWhenToggleWouldPause() {
        assertFalse(shouldShowPause(true, Player.STATE_ENDED, true))
        assertTrue(shouldShowPause(true, Player.STATE_BUFFERING, true))
        assertTrue(shouldShowPause(true, Player.STATE_READY, true))
        assertTrue(shouldShowPause(true, Player.STATE_IDLE, true))
        assertFalse(shouldShowPause(false, Player.STATE_READY, true))
        assertFalse(shouldShowPause(true, Player.STATE_BUFFERING, false))
    }
}
