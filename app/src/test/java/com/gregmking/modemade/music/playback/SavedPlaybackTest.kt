package com.gregmking.modemade.music.playback

import androidx.media3.common.Player
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SavedPlaybackTest {
    private val snapshot = SavedPlayback(SavedQueue(listOf(2, 3, 2), intArrayOf(2, 0, 1)),
        PlayContext.Album(5), 2, 2, 12_345L, true, Player.REPEAT_MODE_ALL)

    @Test fun atomicSnapshotRetainsOrderModePositionAndDuplicateIdentity() {
        val store = QueueStore(RuntimeEnvironment.getApplication())
        store.save(snapshot)
        val restored = store.load()!!
        assertEquals(snapshot.queue.songIds, restored.queue.songIds)
        assertArrayEquals(snapshot.queue.shuffleOrder, restored.queue.shuffleOrder)
        assertEquals(snapshot.context, restored.context)
        assertEquals(snapshot.currentIndex, restored.currentIndex)
        assertEquals(snapshot.currentId, restored.currentId)
        assertEquals(snapshot.positionMs, restored.positionMs)
        assertEquals(snapshot.shuffle, restored.shuffle)
        assertEquals(snapshot.repeatMode, restored.repeatMode)
        store.save(null)
        assertNull(store.load())
    }

    @Test fun damagedCurrentIdentityCannotRestoreWrongTrack() {
        val encoded = QueueStore.encode(snapshot)
        assertNull(QueueStore.decode(encoded.replace("\"currentIndex\":2", "\"currentIndex\":1")))
        assertNull(QueueStore.decode("{"))
        val damagedOrder = QueueStore.decode(encoded.replace("2,0,1", "2,0,0"))!!
        assertNull(damagedOrder.queue.shuffleOrder)
        assertEquals(2, damagedOrder.currentIndex)
    }
}
