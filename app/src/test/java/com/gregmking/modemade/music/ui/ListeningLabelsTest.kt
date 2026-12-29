package com.gregmking.modemade.music.ui

import android.app.Application
import com.gregmking.modemade.music.ui.parity.hourFormat
import com.gregmking.modemade.music.ui.parity.weekFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ListeningLabelsTest {
    @Test fun hoursFollowTheDeviceClock() {
        val evening = LocalTime.of(20, 0)
        assertEquals("20", hourFormat(Locale.US, is24Hour = true).format(evening))
        val twelve = hourFormat(Locale.US, is24Hour = false).format(evening)
        assertTrue(twelve, twelve.startsWith("8") && twelve.uppercase().contains("PM"))
    }

    @Test fun theWeekStartsWhereTheLocaleSays() {
        assertEquals(DayOfWeek.SUNDAY, weekFrom(DayOfWeek.SUNDAY).first())
        assertEquals(DayOfWeek.SATURDAY, weekFrom(DayOfWeek.SUNDAY).last())
        assertEquals(DayOfWeek.entries, weekFrom(DayOfWeek.MONDAY))
    }
}
