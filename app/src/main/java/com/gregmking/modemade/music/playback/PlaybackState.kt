package com.gregmking.modemade.music.playback

/** Skin-independent presentation values. Queue indices are canonical; playOrder is the presentation order. */
data class PlaybackTrack(
    val id: Long,
    val uri: String?,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val artworkUri: String? = null,
    val isExternal: Boolean = false,
)

enum class RepeatMode { Off, All, One }

data class PlaybackState(
    val connected: Boolean = false,
    val queue: List<PlaybackTrack> = emptyList(),
    val playOrder: List<Int> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val playing: Boolean = false,
    val playWhenReady: Boolean = false,
    // The label describes the service toggle, not the instantaneous audio output.
    val showPause: Boolean = playWhenReady,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    val contextLabel: String? = null,
    /** What the queue was started from, when it is something with a page of its own. */
    val context: PlayContext? = null,
    val error: String? = null,
    /** Identity of the active media occurrence; never changes on position ticks. */
    val interactionRevision: Long = 0L,
    val sleepTimer: SleepTimer = SleepTimer.OFF,
    val audioSessionId: Int = 0,
    val normalizationEnabled: Boolean = false,
    val crossfadeSeconds: Int = 0,
    /** Service-owned queue edit revision; captured at drag start and checked on mutation. */
    val queueRevision: Long = 0L,
) {
    val current: PlaybackTrack? get() = queue.getOrNull(currentIndex)
    val externalPlaying: Boolean get() = current?.isExternal == true
}
