package com.gregmking.modemade.music.playback.widget
import com.gregmking.modemade.music.playback.Commands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class WidgetActionsTest {
    @Test
    fun widgetActions_mapToAwaitedSessionCommands() {
        assertEquals(Commands.TOGGLE_PLAY_PAUSE, MusicWidget.commandForAction(MusicWidget.ACTION_PLAY_PAUSE))
        assertEquals(Commands.SKIP_NEXT, MusicWidget.commandForAction(MusicWidget.ACTION_NEXT))
        assertEquals(Commands.SKIP_PREVIOUS, MusicWidget.commandForAction(MusicWidget.ACTION_PREVIOUS))
        assertEquals(Commands.TOGGLE_LIKE, MusicWidget.commandForAction(MusicWidget.ACTION_TOGGLE_LIKE))
        assertEquals(Commands.TOGGLE_SHUFFLE, MusicWidget.commandForAction(MusicWidget.ACTION_TOGGLE_SHUFFLE))
        assertEquals(Commands.CYCLE_REPEAT, MusicWidget.commandForAction(MusicWidget.ACTION_CYCLE_REPEAT))
        assertEquals(Commands.PLAY_CONTEXT, MusicWidget.commandForAction(MusicWidget.ACTION_SHUFFLE_ALL))
        assertEquals(Commands.PLAY_CONTEXT, MusicWidget.commandForAction(MusicWidget.ACTION_PLAY_ALBUM))
        assertNull(MusicWidget.commandForAction("com.example.UNKNOWN"))
    }
}