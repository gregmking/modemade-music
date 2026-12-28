package com.gregmking.modemade.music

import org.junit.Assert.*
import org.junit.Test

class NotificationIntentTest {
    @Test fun onlyExactNavigationActionWithoutPayloadIsAccepted() {
        val action = "com.gregmking.modemade.music.OPEN_NOW_PLAYING"
        assertTrue(opensMusicPlayer(action, false, false))
        assertFalse(opensMusicPlayer(action, true, false))
        assertFalse(opensMusicPlayer(action, false, true))
        assertFalse(opensMusicPlayer("android.intent.action.VIEW", false, false))
        assertFalse(opensMusicPlayer(null, false, false))
    }
}
