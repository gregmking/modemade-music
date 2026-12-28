package com.gregmking.modemade.music.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RouteStatsTest {
    @Test fun allTimeAndListenChangesDoNotLoadFullStatsUnlessRouteIsCollected() = runTest {
        val stamp = MutableStateFlow(0)
        val period = MutableStateFlow("week")
        var fullLoads = 0
        val state = combine(stamp, period) { _, p -> fullLoads++; p }.routeStatsState(backgroundScope, "")
        stamp.value = 1
        runCurrent()
        assertEquals(0, fullLoads)
        val route = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.collect() }
        runCurrent()
        period.value = "all"
        runCurrent()
        val before = fullLoads
        org.junit.Assert.assertTrue(before >= 2)
        route.cancel()
        runCurrent()
        stamp.value = 2
        runCurrent()
        assertEquals(before, fullLoads)
    }
}
