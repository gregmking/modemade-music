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
        store.awaitWrites()
        val restored = QueueStore(RuntimeEnvironment.getApplication()).load()!!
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
        store.awaitWrites()
        assertNull(QueueStore(RuntimeEnvironment.getApplication()).load())
    }

    @Test fun immediateReplacementServiceReadsNewestAndClearBeforeQueuedDiskWrites() {
        var disk: SavedPlayback? = snapshot.copy(positionMs = 1)
        val tasks = mutableListOf<Runnable>()
        val ordered = OrderedPlaybackSnapshots(java.util.concurrent.Executor { tasks.add(it) },
            write = { disk = it }, read = { disk })
        assertEquals(1L, ordered.load()!!.positionMs)
        ordered.save(snapshot) // final submission by old service
        assertEquals(12_345L, ordered.load()!!.positionMs) // immediate replacement, disk still old
        assertEquals(1L, disk!!.positionMs)
        val next = snapshot.copy(positionMs = 50_000)
        ordered.save(next)
        assertEquals(50_000L, ordered.load()!!.positionMs)
        ordered.save(null)
        assertNull(ordered.load()) // clear cannot resurrect the prior file
        tasks.removeAt(0).run()
        assertEquals(12_345L, disk!!.positionMs)
        tasks.removeAt(0).run()
        assertEquals(50_000L, disk!!.positionMs)
        tasks.removeAt(0).run()
        assertNull(disk)
        assertNull(ordered.load())
    }

    @Test fun publicationWhileInitialDiskReadIsInFlightWins() {
        val tasks = mutableListOf<Runnable>()
        lateinit var ordered: OrderedPlaybackSnapshots
        ordered = OrderedPlaybackSnapshots(java.util.concurrent.Executor { tasks.add(it) }, write = {},
            read = { ordered.save(null); snapshot })
        assertNull(ordered.load())
        assertNull(ordered.load())
        assertEquals(1, tasks.size)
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
