package com.gregmking.modemade.music.playback

/** All duplicate occurrences of a deleted library item, highest index first. */
internal fun matchingQueueIndices(mediaIds: List<String>, songId: Long): List<Int> =
    mediaIds.indices.reversed().filter { mediaIds[it] == songId.toString() }
