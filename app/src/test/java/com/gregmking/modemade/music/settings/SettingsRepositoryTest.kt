package com.gregmking.modemade.music.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The split between backed-up settings and this phone's own state, and the move from one store. */
class SettingsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = TestScope(UnconfinedTestDispatcher())
    private fun file(name: String) = File(folder.root, "$name.preferences_pb")

    @Test
    fun earlierVersionsSettings_moveThisPhonesStateOut_andKeepTheRest() = runTest {
        // An earlier version kept everything in the one store.
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("settings") }
        settings.edit {
            it[stringPreferencesKey("theme")] = "Dark"
            it[booleanPreferencesKey("onboarded")] = true
            it[longPreferencesKey("last_synced_at")] = 1234L
            it[stringPreferencesKey("last_context_kind")] = "album"
            it[longPreferencesKey("last_song")] = 42L
        }
        val device = PreferenceDataStoreFactory.create(
            scope = scope,
            migrations = listOf(SettingsRepository.deviceStateMigration(settings)),
        ) { file("device") }
        val repo = SettingsRepository(settings, device)

        assertTrue(repo.onboarded.first())
        assertEquals(1234L, repo.lastSyncedAt.first())
        assertEquals(42L, device.data.first()[longPreferencesKey("last_song")])
        assertEquals(ThemeMode.Dark, repo.themeMode.first())
        // The backed-up store keeps only the user's choices.
        val left: Set<Preferences.Key<*>> = settings.data.first().asMap().keys
        assertEquals(setOf(stringPreferencesKey("theme")), left)
    }

    @Test
    fun restoredSettingsOnANewPhone_stillRunFirstTimeSetup() = runTest {
        // A restore brings back only the settings store.
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("settings") }
        settings.edit { it[stringPreferencesKey("theme")] = "Light" }
        val device = PreferenceDataStoreFactory.create(
            scope = scope,
            migrations = listOf(SettingsRepository.deviceStateMigration(settings)),
        ) { file("device") }
        val repo = SettingsRepository(settings, device)

        assertEquals(false, repo.onboarded.first())
        assertEquals(ThemeMode.Light, repo.themeMode.first())
    }

    @Test
    fun outOfRangeStoredValues_areClampedOrResetOnRead() = runTest {
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("settings-bounds") }
        val device = PreferenceDataStoreFactory.create(scope = scope) { file("device-bounds") }
        settings.edit {
            it[intPreferencesKey("crossfade_seconds")] = 99
        }
        val repo = SettingsRepository(settings, device)

        assertEquals(MAX_CROSSFADE_SECONDS, repo.crossfadeSeconds.first())

        settings.edit {
            it[intPreferencesKey("crossfade_seconds")] = -5
        }
        assertEquals(0, repo.crossfadeSeconds.first())
    }

    @Test fun onlineLyricsRequireLocalOptInAndAreNotRestoredFromBackup() = runTest {
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("lyrics-settings") }
        val device = PreferenceDataStoreFactory.create(scope = scope) { file("lyrics-device") }
        val repo = SettingsRepository(settings, device)
        assertEquals(false, repo.lyricsOnline.first())
        repo.restoreChoices(mapOf("lyrics_online" to true, "lyrics_online_on_open" to true))
        assertEquals(false, repo.lyricsOnline.first())
        repo.setLyricsOnline(true)
        assertEquals(true, repo.lyricsOnline.first())
        assertEquals(false, repo.choices().keys.any { it.startsWith("lyrics_online") })
        repo.restoreChoices(mapOf("lyrics_online" to false))
        assertEquals(true, repo.lyricsOnline.first()) // consent belongs to this install
        repo.setLyricsOnline(false)
        assertEquals(false, repo.lyricsOnline.first())
    }

    @Test fun androidRestoredSettingsCannotTransferLyricsNetworkConsent() = runTest {
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("restored-lyrics-settings") }
        val consentKey = booleanPreferencesKey("lyrics_online")
        settings.edit { it[consentKey] = true; it[stringPreferencesKey("theme")] = "Dark" }
        val device = PreferenceDataStoreFactory.create(
            scope = scope,
            migrations = listOf(SettingsRepository.deviceStateMigration(settings)),
        ) { file("restored-lyrics-device") }
        val repo = SettingsRepository(settings, device)
        assertEquals(false, repo.lyricsOnline.first())
        assertNull(settings.data.first()[consentKey])
        assertEquals(ThemeMode.Dark, repo.themeMode.first())
        repo.setLyricsOnline(true)
        assertEquals(true, repo.lyricsOnline.first())
        assertNull(settings.data.first()[consentKey])
        assertNull(settings.data.first()[booleanPreferencesKey("lyrics_online_on_open")])
    }

    @Test fun consentToLookUpSongsOneByOneDoesNotCoverAutomaticLookups() = runTest {
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("v010-settings") }
        val device = PreferenceDataStoreFactory.create(scope = scope) { file("v010-device") }
        val oldConsent = booleanPreferencesKey("lyrics_online")
        device.edit { it[oldConsent] = true }
        val repo = SettingsRepository(settings, device)
        assertEquals(false, repo.lyricsOnline.first())
        repo.setLyricsOnline(true)
        assertEquals(true, repo.lyricsOnline.first())
        assertNull(device.data.first()[oldConsent])
    }

    @Test fun wallpaperPreferenceUsesSkinDefaultUntilExplicitAndIsPortable() = runTest {
        val settings = PreferenceDataStoreFactory.create(scope = scope) { file("wallpaper-settings") }
        val device = PreferenceDataStoreFactory.create(scope = scope) { file("wallpaper-device") }
        val repo = SettingsRepository(settings, device)
        assertNull(repo.wallpaperColors.first())
        repo.setWallpaperColors(true)
        assertEquals(true, repo.wallpaperColors.first())
        assertEquals(true, repo.choices()["wallpaper_colors"])
        repo.restoreChoices(mapOf("wallpaper_colors" to false))
        assertEquals(false, repo.wallpaperColors.first())
        repo.setWallpaperColors(null)
        assertNull(repo.wallpaperColors.first())
        assertFalse("wallpaper_colors" in repo.choices())
    }
}
