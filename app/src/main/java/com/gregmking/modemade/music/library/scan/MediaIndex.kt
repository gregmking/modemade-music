package com.gregmking.modemade.music.library.scan

import android.content.Context
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which build of Android's media index the stored song ids belong to. Android can rebuild that
 * index (its data was cleared, or a system update replaced it) and then hands the same ids to
 * other files, so an id is only proof of identity while the version is the same.
 */
interface MediaIndex {
    /** The index's version now; null when it can't be told, which is never read as a change. */
    fun version(): String?

    /** The version the stored ids came from; null before the first scan that recorded one. */
    fun scannedVersion(): String?

    fun setScannedVersion(version: String)

    /**
     * Storage volumes that are mounted, or that Android expects back (a card that's out for now);
     * null when that can't be told.
     */
    fun expectedVolumes(): Set<String>?

    /** Ids that never change meaning, for tests that aren't about this. */
    object Stable : MediaIndex {
        override fun version(): String? = null
        override fun scannedVersion(): String? = null
        override fun setScannedVersion(version: String) = Unit
        override fun expectedVolumes(): Set<String>? = null
    }
}

@Singleton
class AndroidMediaIndex @Inject constructor(@ApplicationContext private val context: Context) : MediaIndex {
    // Its own file, which isn't backed up: the version means nothing on another phone.
    private val prefs by lazy { context.getSharedPreferences("media_index", Context.MODE_PRIVATE) }

    override fun version(): String? = runCatching { MediaStore.getVersion(context) }.getOrNull()?.ifBlank { null }

    override fun scannedVersion(): String? = prefs.getString(VERSION, null)

    override fun setScannedVersion(version: String) {
        prefs.edit().putString(VERSION, version).commit()
    }

    override fun expectedVolumes(): Set<String>? = runCatching {
        (MediaStore.getExternalVolumeNames(context) + MediaStore.getRecentExternalVolumeNames(context))
            .mapTo(HashSet()) { it.lowercase(java.util.Locale.ROOT) }
    }.getOrNull()?.ifEmpty { null }

    private companion object {
        const val VERSION = "scanned_version"
    }
}
