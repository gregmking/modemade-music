package com.gregmking.modemade.music.ui

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class ListenedWhenTest {
    private fun at(text: String) = LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun saidAt(now: String, played: String) = listenedWhen(at(played), at(now), ZoneOffset.UTC)

    @Test fun anEveningLastsUntilFour() {
        assertEquals(ListenedWhen.LastNight, saidAt("2026-06-10T09:00", "2026-06-09T22:30"))
        assertEquals(ListenedWhen.LastNight, saidAt("2026-06-10T09:00", "2026-06-10T01:15"))
        assertEquals(ListenedWhen.Today, saidAt("2026-06-10T02:00", "2026-06-10T01:15"))
    }

    @Test fun olderListensGetVaguer() {
        assertEquals(ListenedWhen.Today, saidAt("2026-06-10T09:00", "2026-06-10T08:00"))
        assertEquals(ListenedWhen.Yesterday, saidAt("2026-06-10T09:00", "2026-06-09T12:00"))
        assertEquals(ListenedWhen.Weekday(DayOfWeek.SATURDAY), saidAt("2026-06-10T09:00", "2026-06-06T12:00"))
        assertEquals(ListenedWhen.Earlier, saidAt("2026-06-10T09:00", "2026-05-01T12:00"))
    }
}
