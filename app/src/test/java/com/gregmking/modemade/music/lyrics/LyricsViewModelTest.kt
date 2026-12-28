package com.gregmking.modemade.music.lyrics

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.settings.SettingsRepository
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
}
