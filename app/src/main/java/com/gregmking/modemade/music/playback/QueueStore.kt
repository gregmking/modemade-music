package com.gregmking.modemade.music.playback

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.media3.common.Player
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Canonical item IDs, plus the optional shuffled permutation of canonical indices. */
class SavedQueue(val songIds: List<Long>, val shuffleOrder: IntArray?)

internal data class SavedPlayback(
    val queue: SavedQueue, val context: PlayContext, val currentId: Long, val currentIndex: Int,
    val positionMs: Long, val shuffle: Boolean, val repeatMode: Int,
)

/**
 * One atomic private snapshot keeps the queue, position and mode in the same revision. Only
 * authoritative library IDs (not URIs or arbitrary files) are persisted. Read/write off main.
 */
@Singleton
class QueueStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = AtomicFile(File(context.filesDir, "playback-session.json"))

    @Synchronized internal fun save(snapshot: SavedPlayback?) {
        if (snapshot == null) { file.delete(); return }
        var stream: java.io.FileOutputStream? = null
        try {
            val bytes = encode(snapshot).toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_BYTES) return
            stream = file.startWrite()
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            stream?.let { file.failWrite(it) }
            Log.w(TAG, "Couldn't save playback")
        }
    }

    @Synchronized internal fun load(): SavedPlayback? = try {
        file.openRead().use { input ->
            val bytes = input.readNBytes(MAX_BYTES + 1)
            if (bytes.size > MAX_BYTES) null else decode(bytes.toString(Charsets.UTF_8))
        }
    } catch (_: java.io.FileNotFoundException) {
        null
    } catch (_: Exception) {
        Log.w(TAG, "Couldn't read saved playback")
        null
    }

    internal companion object {
        private const val TAG = "MusicQueueStore"
        private const val MAX_BYTES = 8 * 1024 * 1024
        private const val MAX_ITEMS = 200_000

        fun parseOrder(line: String?, size: Int): IntArray? {
            if (line.isNullOrBlank()) return null
            val order = line.split(',').map { it.toIntOrNull() ?: return null }
            if (order.size != size || order.toSet() != (0 until size).toSet()) return null
            return order.toIntArray()
        }

        fun encode(snapshot: SavedPlayback): String = JSONObject()
            .put("version", 1)
            .put("ids", JSONArray(snapshot.queue.songIds))
            .put("order", snapshot.queue.shuffleOrder?.joinToString(",") ?: "")
            .put("kind", snapshot.context.kind).put("contextId", snapshot.context.refId)
            .put("currentId", snapshot.currentId).put("currentIndex", snapshot.currentIndex)
            .put("positionMs", snapshot.positionMs).put("shuffle", snapshot.shuffle)
            .put("repeatMode", snapshot.repeatMode).toString()

        fun decode(text: String): SavedPlayback? { return try {
            val obj = JSONObject(text)
            if (obj.getInt("version") != 1) return null
            val array = obj.getJSONArray("ids")
            if (array.length() !in 1..MAX_ITEMS) return null
            val ids = List(array.length()) { array.getLong(it) }
            val index = obj.getInt("currentIndex")
            val id = obj.getLong("currentId")
            if (ids.getOrNull(index) != id) return null
            val context = PlayContext.of(obj.getString("kind"), obj.getLong("contextId")) ?: return null
            val repeat = obj.getInt("repeatMode")
            if (repeat !in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL) return null
            val shuffle = obj.getBoolean("shuffle")
            SavedPlayback(SavedQueue(ids, parseOrder(obj.optString("order"), ids.size)), context, id, index,
                obj.getLong("positionMs").coerceAtLeast(0), shuffle, repeat)
        } catch (_: Exception) { null } }
    }
}
