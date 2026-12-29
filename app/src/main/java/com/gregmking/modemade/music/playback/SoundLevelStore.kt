package com.gregmking.modemade.music.playback

import com.gregmking.modemade.design.api.RecordedLevels
import javax.inject.Inject
import javax.inject.Singleton

/**
 * How loud the songs played lately were, for the player's progress bar and moving marks. Measured from
 * the samples this app is already decoding: no microphone, no extra decoding, and nothing is saved.
 */
@Singleton
class SoundLevelStore @Inject constructor() {
    private val songs = object : LinkedHashMap<String, RecordedLevels>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RecordedLevels>) = size > KEPT
    }

    /** The levels for the song with [mediaId], made the first time it's asked for. */
    @Synchronized fun of(mediaId: String): RecordedLevels = songs.getOrPut(mediaId) { RecordedLevels() }

    /** Forgets everything, such as when the library permission goes away. */
    @Synchronized fun clear() = songs.clear()

    private companion object { const val KEPT = 6 }
}

/** Turns samples into [RecordedLevels] steps. Used only by the thread that plays the audio. */
internal class LevelTap {
    private var into: RecordedLevels? = null
    private var framesPerStep = 0
    private var stepMs = 0L
    private var frames = 0
    private var power = 0.0

    /** Playback starts, or restarts after a seek, at [positionUs] in the song. */
    fun start(levels: RecordedLevels?, positionUs: Long, sampleRate: Int) {
        into = levels
        framesPerStep = (sampleRate * RecordedLevels.STEP_MS / 1000L).toInt().coerceAtLeast(1)
        stepMs = positionUs / 1000L
        frames = 0
        power = 0.0
    }

    /** One frame's mean square across its channels. */
    fun frame(square: Float) {
        power += square
        if (++frames < framesPerStep) return
        into?.add(stepMs, (power / frames).toFloat())
        stepMs += RecordedLevels.STEP_MS
        frames = 0
        power = 0.0
    }
}
