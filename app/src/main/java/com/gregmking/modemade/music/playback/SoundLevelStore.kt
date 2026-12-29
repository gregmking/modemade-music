package com.gregmking.modemade.music.playback

import com.gregmking.modemade.design.api.LevelStore
import com.gregmking.modemade.design.api.RecordedLevels
import javax.inject.Inject
import javax.inject.Singleton

/** How loud the songs played lately were, for the player's progress bar and moving marks. Kept in memory only. */
@Singleton
class SoundLevelStore @Inject constructor() {
    private val store = LevelStore()

    fun of(mediaId: String): RecordedLevels = store.of(mediaId)

    /** Forgets everything, such as when the library permission goes away. */
    fun clear() = store.clear()
}
