package com.gregmking.modemade.music.playback

/** All duplicate occurrences of a deleted library item, highest index first. */
internal fun matchingQueueIndices(mediaIds: List<String>, songId: Long): List<Int> =
    mediaIds.indices.reversed().filter { mediaIds[it] == songId.toString() }

/** An upcoming index refers to display/play order, not numeric canonical index. */
internal fun isUpcomingIndex(order: List<Int>, currentIndex: Int, canonicalIndex: Int): Boolean {
    val current = order.indexOf(currentIndex)
    return current >= 0 && order.indexOf(canonicalIndex) > current
}
