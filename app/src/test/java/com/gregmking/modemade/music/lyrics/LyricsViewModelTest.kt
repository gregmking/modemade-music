package com.gregmking.modemade.music.lyrics

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.settings.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class LyricsViewModelTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun previouslyFoundLyricsAreKeyedToTheirOriginalSongAndCloseClearsTheRequest() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = File(context.filesDir, "lyrics")
        cache.deleteRecursively()
        cache.mkdirs()
        val first = LyricsRequest(null, "Lanternlight", "Juniper Vale", "Paper Lanterns", 180_000)
        val second = first.copy(title = "Different synthetic track")
        val cacheId = "juniper vale\u0001lanternlight\u0001paper lanterns\u0001180"
        val key = MessageDigest.getInstance("SHA-1").digest(cacheId.toByteArray()).joinToString("") { "%02x".format(it) }
        File(cache, "$key.json").writeText(JSONObject()
            .put("synced", "[00:01.00]synthetic cue")
            .put("plain", "").put("instrumental", false)
            .put("matchVersion", 1).put("at", System.currentTimeMillis()).toString())
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "settings.preferences_pb") },
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "device.preferences_pb") },
        )
        val vm = LyricsViewModel(LyricsRepository(context), settings)
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.presentation.collect() }
        try {
            vm.show(first)
            val found = vm.presentation.first { it.request == first && it.state is LyricsState.Found }
            assertEquals(first, found.request)
            assertEquals(LyricsSource.Cached, (found.state as LyricsState.Found).source)
            vm.show(second)
            val current = vm.presentation.first { it.request == second && it.state !is LyricsState.Loading }
            assertEquals(LyricsState.LookupOff, current.state)
            assertTrue(found.request != current.request)
            vm.hide()
            assertEquals(LyricsPresentation(), vm.presentation.first { it.request == null })
        } finally {
            collector.cancel()
            vm.viewModelScope.cancel()
            cache.deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    /** Stands in for the file and LRCLIB: the file has plain lyrics, LRCLIB has synced ones. */
    private class FakeRepository(context: Context) : LyricsRepository(context) {
        val lookedUp = mutableListOf<String>()
        val answer = CompletableDeferred<Unit>()
        override suspend fun load(
            song: LyricsRequest, lookUpOnline: Boolean, onEmbedded: suspend (LyricsResult.Found) -> Unit,
        ): LyricsResult {
            if (!lookUpOnline) return LyricsResult.LookupOff
            lookedUp += song.title
            onEmbedded(EMBEDDED)
            answer.await()
            return ONLINE
        }
    }

    @Test fun openingLyricsLooksThemUpOnlyWhileOnlineLyricsAreOn() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "auto-settings.preferences_pb") },
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "auto-device.preferences_pb") },
        )
        val repository = FakeRepository(ApplicationProvider.getApplicationContext())
        val vm = LyricsViewModel(repository, settings)
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.presentation.collect() }
        val first = LyricsRequest(null, "Lanternlight", "Juniper Vale", "Paper Lanterns", 180_000)
        val second = first.copy(title = "Different synthetic track")
        try {
            // Off, as on a new install: opening lyrics sends nothing.
            vm.show(first)
            vm.presentation.first { it.request == first && it.state == LyricsState.LookupOff }
            assertEquals(emptyList<String>(), repository.lookedUp)

            // Turned on from the lyrics page: the open song is looked up at once, and the
            // file's own lyrics show until the answer comes.
            settings.setLyricsOnline(true)
            vm.presentation.first { it == LyricsPresentation(first, LyricsState.Found(EMBEDDED.lyrics, EMBEDDED.source)) }
            repository.answer.complete(Unit)
            vm.presentation.first { it == LyricsPresentation(first, LyricsState.Found(ONLINE.lyrics, ONLINE.source)) }

            // The next song needs no further tap.
            vm.show(second)
            vm.presentation.first { it == LyricsPresentation(second, LyricsState.Found(ONLINE.lyrics, ONLINE.source)) }
            assertEquals(listOf(first.title, second.title), repository.lookedUp)

            // Off again: back to nothing sent.
            settings.setLyricsOnline(false)
            vm.presentation.first { it.request == second && it.state == LyricsState.LookupOff }
            vm.hide()
            vm.show(first)
            vm.presentation.first { it.request == first && it.state == LyricsState.LookupOff }
            assertEquals(2, repository.lookedUp.size)
        } finally {
            collector.cancel()
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun fileLyricsStayWhileAFailedLookupIsTriedAgain() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "retry-settings.preferences_pb") },
            PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "retry-device.preferences_pb") },
        )
        settings.setLyricsOnline(true)
        var tries = 0
        val repository = object : LyricsRepository(ApplicationProvider.getApplicationContext()) {
            override suspend fun load(
                song: LyricsRequest, lookUpOnline: Boolean, onEmbedded: suspend (LyricsResult.Found) -> Unit,
            ): LyricsResult {
                onEmbedded(EMBEDDED)
                return if (++tries == 1) LyricsResult.Failed else ONLINE
            }
        }
        val vm = LyricsViewModel(repository, settings)
        val seen = mutableListOf<LyricsState>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.presentation.collect { seen += it.state } }
        val song = LyricsRequest(null, "Lanternlight", "Juniper Vale", "Paper Lanterns", 180_000)
        try {
            vm.show(song)
            vm.presentation.first { it == LyricsPresentation(song, LyricsState.Found(ONLINE.lyrics, ONLINE.source)) }
            assertEquals(2, tries)
            assertTrue(LyricsState.Failed !in seen)
            val shown = seen.indexOf(LyricsState.Found(EMBEDDED.lyrics, EMBEDDED.source))
            assertTrue(shown >= 0 && LyricsState.Loading !in seen.drop(shown))
        } finally {
            collector.cancel()
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private companion object {
        val EMBEDDED = LyricsResult.Found(Lyrics.Plain(listOf("synthetic line")), LyricsSource.Embedded)
        val ONLINE = LyricsResult.Found(Lyrics.Synced(listOf(LyricLine(1_000L, "synthetic cue"))), LyricsSource.Online)
    }
}
