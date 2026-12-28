@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.test.core.app.ApplicationProvider
import android.content.Context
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

    @Test fun voiceRequestsAreAdvertisedWithoutLettingOthersEditTheQueue() {
        val notification = playerCommands(car = false, notificationHost = true)
        assertTrue(notification.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertFalse(notification.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        val car = playerCommands(car = true, notificationHost = false)
        assertTrue(car.contains(Player.COMMAND_SET_MEDIA_ITEM))
        assertTrue(car.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS))
        assertEquals(transportCommands(), playerCommands(car = false, notificationHost = false))
    }

    @Test fun onlyOwnVerifiedCarOrActualTrustedNotificationHostGetsPresentationCommands() {
        assertTrue(mayUsePresentation(true, false, false, false))
        assertTrue(mayUsePresentation(false, true, false, false))
        assertTrue(mayUsePresentation(false, false, true, true))
        assertFalse(mayUsePresentation(false, false, true, false))
        assertFalse(mayUsePresentation(false, false, false, true))
        assertEquals(setOf(Commands.TOGGLE_LIKE, Commands.TOGGLE_SHUFFLE, Commands.CYCLE_REPEAT), presentationCommands)
        assertFalse(Commands.PLAY_CONTEXT in presentationCommands)
    }

    @Test fun mediaButtonContractChangesWithStateAndHidesTransientHeart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val buttons = mediaButtons(context, 9, true, Player.REPEAT_MODE_ALL, setOf(9L), true, true)
        assertEquals(listOf(Commands.TOGGLE_LIKE, Commands.TOGGLE_SHUFFLE, Commands.CYCLE_REPEAT),
            buttons.map { it.sessionCommand!!.customAction })
        assertEquals(listOf(CommandButton.ICON_HEART_FILLED, CommandButton.ICON_SHUFFLE_ON, CommandButton.ICON_REPEAT_ALL), buttons.map { it.icon })
        val other = mediaButtons(context, 9, false, Player.REPEAT_MODE_ONE, emptySet(), true, true)
        assertEquals(listOf(CommandButton.ICON_HEART_UNFILLED, CommandButton.ICON_SHUFFLE_OFF, CommandButton.ICON_REPEAT_ONE), other.map { it.icon })
        assertEquals(listOf(Commands.CYCLE_REPEAT), mediaButtons(context, null, false, Player.REPEAT_MODE_OFF, emptySet(), false, true).map { it.sessionCommand!!.customAction })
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
