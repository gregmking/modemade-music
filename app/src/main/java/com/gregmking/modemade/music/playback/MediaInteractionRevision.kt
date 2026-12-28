package com.gregmking.modemade.music.playback

import androidx.media3.common.Player

/**
 * Guard in-flight UI media gestures against transitions (including repeat and equal IDs) and
 * playlist replacement. A playlist edit conservatively invalidates a draft. Metadata/source
 * updates and elapsed-position samples are not new media occurrences.
 */
internal class MediaInteractionRevision {
    var value = 0L
        private set
    fun attachmentChanged() { value++ }
    fun mediaTransition() { value++ }
    fun timelineChanged(reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) value++
    }
}
