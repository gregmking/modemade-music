package com.gregmking.modemade.music.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LatestPlaybackIntentTest {
    @Test fun selectingAnotherTrackWhileProviderIsSlowSuppressesOldCommandAndNavigation() = runTest {
        val arbiter = LatestPlaybackIntent(backgroundScope)
        val delayed = CompletableDeferred<String>()
        val commands = mutableListOf<String>()
        val navigation = mutableListOf<String>()
        arbiter.resolve(
            load = { withContext(NonCancellable) { delayed.await() } },
            dispatch = { commands += it; it },
            onResult = { navigation += it },
        )
        runCurrent()
        arbiter.invalidate()
        commands += "new indexed selection"
        delayed.complete("old external file")
        runCurrent()
        assertEquals(listOf("new indexed selection"), commands)
        assertEquals(emptyList<String>(), navigation)
        arbiter.resolve(load = { "current external file" }, dispatch = { commands += it; it }, onResult = { navigation += it })
        runCurrent()
        assertEquals(listOf("new indexed selection", "current external file"), commands)
        assertEquals(listOf("current external file"), navigation)
    }

    @Test fun newerIntentDuringDispatchSuppressesStaleNavigation() = runTest {
        val arbiter = LatestPlaybackIntent(backgroundScope)
        val navigation = mutableListOf<String>()
        arbiter.resolve(load = { "file" }, dispatch = { arbiter.invalidate(); it }, onResult = { navigation += it })
        runCurrent()
        assertEquals(emptyList<String>(), navigation)
    }
}
