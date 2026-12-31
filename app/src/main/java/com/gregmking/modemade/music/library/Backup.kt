package com.gregmking.modemade.music.library

import android.content.Context
import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import android.util.Log
import androidx.room.withTransaction
import com.gregmking.modemade.music.di.ApplicationScope
import com.gregmking.modemade.music.library.db.BackupSongRow
import com.gregmking.modemade.music.library.db.FolderEntity
import com.gregmking.modemade.music.library.db.LikedEntity
import com.gregmking.modemade.music.library.db.PlaylistEntity
import com.gregmking.modemade.music.library.db.PlaylistSongEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongKeyEntity
import com.gregmking.modemade.music.library.model.SongKeys
import com.gregmking.modemade.music.library.scan.upgradeLiveSongKeys
import com.gregmking.modemade.music.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** A song as a backup names it: enough to find it again on another phone, or after a reinstall. */
data class SongRef(
    /** The file's folder and name, lowercased (SongKeys.path), when known. */
    val path: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val durationMs: Long?,
    /** Older pathless orphan exports retained only a rounded second. */
    val durationRounded: Boolean = false,
)

data class LikeEntry(val likedAt: Long, val song: SongRef)

data class PlaylistBackup(val name: String, val createdAt: Long, val updatedAt: Long, val songs: List<SongRef>)

/** A music folder and whether it was switched on. */
data class FolderChoice(val path: String, val enabled: Boolean)

/** Everything the user made in Modemade Music, as one file holds it. */
data class BackupContents(
    val createdAt: Long,
    val settings: Map<String, Any>,
    val folders: List<FolderChoice>,
    val likes: List<LikeEntry>,
    val playlists: List<PlaylistBackup>,
    val plays: List<HistoryEntry>,
)

/**
 * The backup file: JSON, with likes, playlists, listening history and settings. Songs are named
 * by where their file is and by their names, never by this phone's media ids, so the file can be
 * restored on another phone, or before the music has been copied over. Listens are written as
 * in a listening history file.
 */
object BackupFile {
    const val FORMAT = "modemade-music-backup"
    const val LEGACY_FORMAT = "refrain-backup"
    private const val MAX_BYTES = 64L * 1024 * 1024
    private const val MAX_ENTRIES = 250_000
    const val VERSION = 2

    fun write(out: OutputStream, b: BackupContents) {
        writeBounded(out, b, MAX_BYTES, MAX_ENTRIES)
    }

    internal fun writeBounded(out: OutputStream, b: BackupContents, maxBytes: Long, maxEntries: Int) {
        validateBackupFields(b)
        val entryCount = b.settings.size.toLong() + b.folders.size + b.likes.size + b.playlists.size +
            b.plays.size + b.playlists.sumOf { it.songs.size.toLong() }
        if (entryCount > maxEntries) throw BackupTooLargeException()
        JsonWriter(BackupOutput(out, maxBytes).bufferedWriter()).use { w ->
            w.setIndent("  ")
            w.beginObject()
            w.name("format").value(FORMAT)
            w.name("version").value(VERSION.toLong())
            w.name("createdAt").value(b.createdAt)
            w.name("settings").beginObject()
            for ((name, value) in b.settings.toSortedMap()) {
                when (value) {
                    is Boolean -> w.name(name).value(value)
                    is Number -> w.name(name).value(value)
                    is String -> w.name(name).value(value)
                }
            }
            w.endObject()
            w.name("folders").beginArray()
            for (f in b.folders) w.beginObject().name("path").value(f.path).name("enabled").value(f.enabled).endObject()
            w.endArray()
            w.name("likes").beginArray()
            for (l in b.likes) {
                w.beginObject()
                w.name("likedAt").value(l.likedAt)
                writeSong(w, l.song)
                w.endObject()
            }
            w.endArray()
            w.name("playlists").beginArray()
            for (p in b.playlists) {
                w.beginObject()
                w.name("name").value(p.name)
                w.name("createdAt").value(p.createdAt)
                w.name("updatedAt").value(p.updatedAt)
                w.name("songs").beginArray()
                for (s in p.songs) {
                    w.beginObject()
                    writeSong(w, s)
                    w.endObject()
                }
                w.endArray()
                w.endObject()
            }
            w.endArray()
            w.name("plays").beginArray()
            for (e in b.plays) HistoryFile.writeEntry(w, e)
            w.endArray()
            w.endObject()
        }
    }

    private fun writeSong(w: JsonWriter, s: SongRef) {
        s.title?.let { w.name("title").value(it) }
        s.artist?.let { w.name("artist").value(it) }
        s.album?.let { w.name("album").value(it) }
        s.durationMs?.let { w.name("durationMs").value(it) }
        if (s.durationRounded) w.name("durationRounded").value(true)
        s.path?.let { w.name("path").value(it) }
    }

    /** What [input] holds; throws if it isn't a backup file of a version this app reads. */
    fun read(input: InputStream): BackupContents = readBounded(input, MAX_BYTES, MAX_ENTRIES)

    /** The byte budget also bounds unknown fields; the entry budget bounds retained objects. */
    internal fun readBounded(input: InputStream, maxBytes: Long, maxEntries: Int): BackupContents =
        JsonReader(BackupInput(input, maxBytes).bufferedReader()).use { r ->
        val budget = EntryBudget(maxEntries)
        var format: String? = null
        var version = 0
        var createdAt = 0L
        var settings: Map<String, Any> = emptyMap()
        val folders = mutableListOf<FolderChoice>()
        val likes = mutableListOf<LikeEntry>()
        val playlists = mutableListOf<PlaylistBackup>()
        val plays = mutableListOf<HistoryEntry>()
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "format" -> format = r.nextString()
                "version" -> version = r.nextInt()
                "createdAt" -> createdAt = r.nextLong()
                "settings" -> settings = readSettings(r, budget)
                "folders" -> r.array(budget) { readFolder(r)?.let(folders::add) }
                "likes" -> r.array(budget) { readLike(r)?.let(likes::add) }
                "playlists" -> r.array(budget) { readPlaylist(r, budget)?.let(playlists::add) }
                "plays" -> r.array(budget) { HistoryFile.readEntry(r)?.let(plays::add) }
                else -> r.skipValue()
            }
        }
        r.endObject()
        require(r.peek() == JsonToken.END_DOCUMENT) { "Unexpected backup content" }
        require((format == FORMAT || format == LEGACY_FORMAT) && version in 1..VERSION) { "Not a supported music backup" }
        // v1 Modemade pathless orphan exports omitted precision. Whole-second values
        // may be reconstructed, so retain uncertainty rather than treating them as exact.
        fun legacyPrecision(ref: SongRef): SongRef =
            if (format == FORMAT && version == 1 && ref.path.isNullOrBlank() &&
                ref.durationMs?.let { it % 1000L == 0L } == true) ref.copy(durationRounded = true) else ref
        BackupContents(createdAt, settings, folders,
            likes.map { it.copy(song = legacyPrecision(it.song)) },
            playlists.map { it.copy(songs = it.songs.map(::legacyPrecision)) }, plays).also(::validateBackupFields)
    }

    private class EntryBudget(private var remaining: Int) {
        fun take() {
            if (remaining <= 0) throw IOException("Backup has too many entries")
            remaining--
        }
    }

    private inline fun JsonReader.array(budget: EntryBudget, each: () -> Unit) {
        beginArray()
        while (hasNext()) {
            budget.take()
            each()
        }
        endArray()
    }

    /** Booleans, whole numbers and text; anything else is skipped. */
    private fun readSettings(r: JsonReader, budget: EntryBudget): Map<String, Any> = buildMap {
        r.beginObject()
        while (r.hasNext()) {
            budget.take()
            val name = r.nextName()
            when (r.peek()) {
                JsonToken.BOOLEAN -> put(name, r.nextBoolean())
                JsonToken.NUMBER -> r.nextString().toLongOrNull()?.let { put(name, it) }
                JsonToken.STRING -> put(name, r.nextString())
                else -> r.skipValue()
            }
        }
        r.endObject()
    }

    private fun readFolder(r: JsonReader): FolderChoice? {
        var path: String? = null
        var enabled: Boolean? = null
        r.obj { name ->
            when (name) {
                "path" -> { path = r.nextString() }
                "enabled" -> { enabled = r.nextBoolean() }
                else -> r.skipValue()
            }
        }
        return FolderChoice(path ?: return null, enabled ?: return null)
    }

    private fun readLike(r: JsonReader): LikeEntry? {
        var likedAt: Long? = null
        val song = SongFields()
        r.obj { name ->
            if (name == "likedAt") {
                likedAt = r.nextLong()
            } else {
                song.read(r, name)
            }
        }
        return LikeEntry(likedAt ?: return null, song.ref() ?: return null)
    }

    private fun readPlaylist(r: JsonReader, budget: EntryBudget): PlaylistBackup? {
        var name: String? = null
        var createdAt = 0L
        var updatedAt = 0L
        val songs = mutableListOf<SongRef>()
        r.obj { field ->
            when (field) {
                "name" -> { name = r.nextString() }
                "createdAt" -> { createdAt = r.nextLong() }
                "updatedAt" -> { updatedAt = r.nextLong() }
                "songs" -> r.array(budget) {
                    val song = SongFields()
                    r.obj { song.read(r, it) }
                    song.ref()?.let(songs::add)
                }
                else -> r.skipValue()
            }
        }
        return PlaylistBackup(name?.trim()?.ifEmpty { null } ?: return null, createdAt, updatedAt, songs)
    }

    /** Reads an object's fields, skipping nulls. */
    private inline fun JsonReader.obj(field: (String) -> Unit) {
        beginObject()
        while (hasNext()) {
            val name = nextName()
            if (peek() == JsonToken.NULL) nextNull() else field(name)
        }
        endObject()
    }

    private class SongFields {
        var path: String? = null
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var durationMs: Long? = null
        var durationRounded = false

        fun read(r: JsonReader, name: String) {
            when (name) {
                "path" -> path = r.nextString()
                "title" -> title = r.nextString()
                "artist" -> artist = r.nextString()
                "album" -> album = r.nextString()
                "durationMs" -> durationMs = r.nextLong()
                "durationRounded" -> durationRounded = r.nextBoolean()
                else -> r.skipValue()
            }
        }

        /** Null for a song with neither a path nor a title, which nothing could find again. */
        fun ref(): SongRef? =
            if (path == null && title == null) null else SongRef(path, title, artist, album, durationMs, durationRounded)
    }
}

/** Bounded UTF-8 SAF stream. A byte beyond the limit is an error, not an EOF. */
private class BackupInput(private val source: InputStream, private var remaining: Long) : InputStream() {
    override fun read(): Int {
        val next = source.read()
        if (next < 0) return -1
        if (remaining <= 0) throw IOException("Backup is too large")
        remaining--
        return next
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining <= 0) return read() // exact limit: only true EOF may succeed
        val count = source.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        if (count > 0) remaining -= count
        return count
    }

    override fun close() = source.close()
}

/** What was to be written is past the limits a backup file can be read back within. */
internal class BackupTooLargeException : IOException("Backup is too large")

/** Enforce the same byte budget when writing, so a successful export can always be read. */
private class BackupOutput(private val destination: OutputStream, private var remaining: Long) : OutputStream() {
    override fun write(value: Int) {
        if (remaining <= 0) throw BackupTooLargeException()
        destination.write(value)
        remaining--
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        if (length > remaining) throw BackupTooLargeException()
        destination.write(buffer, offset, length)
        remaining -= length
    }

    override fun flush() = destination.flush()
    override fun close() = destination.close()
}

/**
 * What a restore added. [folderChanges] are the file's folder switches that differ here, for the
 * caller to apply through LibraryRepository, which rescans. Switches for folders that aren't on
 * this phone yet are kept for the scan that finds them (PendingFolderChoices).
 */
data class RestoreResult(
    val likes: Int,
    val playlists: Int,
    val plays: Int,
    val settings: Boolean,
    val folderChanges: List<FolderChoice>,
)

/** Saves likes, playlists, listening history and settings to one file, and restores them from it. */
@Singleton
class Backup @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: MusicDatabase,
    private val history: ListeningHistory,
    private val settings: SettingsRepository,
) {
    private val dao = db.userData()

    /** Writes the backup to [uri]; returns what it holds, or null if the file couldn't be written. */
    suspend fun export(uri: Uri): BackupContents? = withContext(Dispatchers.IO) {
        val contents = collect()
        runCatching {
            // Stage the bounded export privately first. Never report success or replace the
            // selected document with a backup this version would refuse to import.
            val tmp = File.createTempFile("music-backup-", ".json", context.cacheDir)
            try {
                tmp.outputStream().use { BackupFile.write(it, contents) }
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                } ?: return@runCatching null
                contents
            } finally {
                tmp.delete()
            }
        }.getOrElse { if (it is kotlin.coroutines.cancellation.CancellationException) throw it else null }
    }

    /** Everything a backup holds, read in one transaction so the parts agree. */
    internal suspend fun collect(): BackupContents {
        val (likes, playlists, plays, folders) = db.withTransaction {
            upgradeLiveSongKeys(db)
            val likes = dao.likesForBackup().map { LikeEntry(it.at, ref(it)) }
            val places = dao.playlistSongsForBackup().groupBy { it.listId }
            val playlists = dao.allPlaylists().map { p ->
                PlaylistBackup(p.name, p.createdAt, p.updatedAt, places[p.id].orEmpty().map(::ref))
            }
            val plays = dao.allPlaysWithPaths().map {
                val p = it.play
                HistoryEntry(p.playedAt, p.msPlayed, p.title, p.artist, p.albumArtist, p.album, p.durationMs, it.path)
            }
            val folders = db.folders().getAll().sortedBy { it.path }.map { FolderChoice(it.path, it.enabled) }
            Parts(likes, playlists, plays, folders)
        }
        val mergedFolders = settings.pendingFolders() + folders.associate { it.path to it.enabled }
        return BackupContents(System.currentTimeMillis(), settings.choices(), mergedFolders.toSortedMap().map { FolderChoice(it.key, it.value) }, likes, playlists, plays)
    }

    private data class Parts(
        val likes: List<LikeEntry>,
        val playlists: List<PlaylistBackup>,
        val plays: List<HistoryEntry>,
        val folders: List<FolderChoice>,
    )

    private fun ref(row: BackupSongRow): SongRef {
        // Pathless identities carry their exact or legacy rounded precision across exports.
        val identity = row.tagKey?.let(SongKeys::identityFields)
        val parts = row.tagKey?.let(SongKeys::unqualified)?.split('\u001F')?.takeIf { it.size == 5 }
        val seconds = parts?.get(4)?.toLongOrNull()?.takeIf { it in 0..MAX_LISTEN_DURATION_MS / 1000 }
        val names = identity?.names ?: parts?.subList(1, 4)
        return SongRef(row.path?.takeIf { it.isNotBlank() }, row.title ?: names?.get(0)?.ifBlank { null },
            row.artist ?: names?.get(1)?.ifBlank { null }, row.album ?: names?.get(2)?.ifBlank { null },
            row.durationMs ?: identity?.durationMs ?: seconds?.times(1000),
            row.durationMs == null && identity?.rounded == true)
    }

    /** Restores the backup in [uri]; null if it isn't a backup file. See [restore]. */
    suspend fun import(uri: Uri): RestoreResult? = withContext(Dispatchers.IO) {
        val contents = runCatching { context.contentResolver.openInputStream(uri)?.use(BackupFile::read) }
            .getOrElse { if (it is kotlin.coroutines.cancellation.CancellationException) throw it else null }
            ?: return@withContext null
        restore(contents)
    }

    /**
     * Adds what [b] holds to what's here; nothing here is removed. Likes and listens already
     * here are skipped, and so is a playlist with the same name and songs as one here. Settings
     * take the file's values; folder switches that differ are returned, not applied.
     *
     * Songs are found as a listening history import finds them: by path, then by unambiguous
     * names and length. A missing or ambiguous song keeps its place under an id of its own,
     * with a key that lets the next scan move it when its file turns up (see relinkSongs).
     *
     * [onAdded] is called as soon as all of it is stored, before the settings.
     */
    internal suspend fun restore(b: BackupContents, onAdded: () -> Unit = {}): RestoreResult {
        validateBackupFields(b)
        val result = db.withTransaction {
            // Preflight the entire selected file before any database or preference mutation.
            history.validateForImport(b.plays)
            b.likes.forEach { validateListenDuration(it.song.durationMs) }
            b.playlists.forEach { list -> list.songs.forEach { validateListenDuration(it.durationMs) } }
            upgradeLiveSongKeys(db)
            val match = SongMatcher(db.songs().getAll(), dao.allKeys().associateBy { it.songId })
            // Keep an established but missing song's exact path under its own id until a
            // scan can relink it. Re-importing when a names/length match becomes unique must
            // not create a second like or playlist while the old reference remains orphaned.
            val orphans = dao.orphanKeys()
            val known = orphans.groupBy { it.pathKey }
            val knownLegacy = orphans.groupBy { SongKeys.unqualified(it.pathKey) }
            val keys = HashMap<Long, SongKeyEntity>()
            val upgrades = HashMap<Long, SongKeyEntity>()
            val incomingPathless = sequence {
                for (like in b.likes) yield(like.song)
                for (playlist in b.playlists) yieldAll(playlist.songs)
                for (play in b.plays) yield(SongRef(play.path, play.title, play.artist, play.album, play.durationMs))
            }.filter { it.path.isNullOrBlank() && !it.durationRounded }
                .map { keyOf(0, it, "").tagKey }
            val pathless = PathlessOrphanIndex(known[""].orEmpty(), incomingPathless)
            fun idOf(s: SongRef): Long {
                val normPath = s.path?.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT)
                normPath?.let { path ->
                    known[path]?.singleOrNull()?.let { return it.songId }
                    // A selected legacy file may refer to a previously volume-qualified
                    // orphan. Reuse only a unique same-folder metadata match; never merge
                    // two distinct known volumes or a path-only legacy reference.
                    val volume = SongKeys.volumeOf(path)
                    val expected = keyOf(0, s, path).tagKey
                    if (expected.isNotBlank()) {
                        val compatible = knownLegacy[SongKeys.unqualified(path)].orEmpty()
                            .map { upgrades[it.songId] ?: it }.filter { old ->
                            val oldVolume = SongKeys.volumeOf(old.pathKey)
                            (volume == null || oldVolume == null || volume == oldVolume) &&
                                SongKeys.unqualified(old.tagKey) == SongKeys.unqualified(expected)
                        }.singleOrNull()
                        if (compatible != null) {
                            if (volume != null && SongKeys.volumeOf(compatible.pathKey) == null) {
                                upgrades[compatible.songId] = keyOf(compatible.songId, s, path)
                            }
                            return compatible.songId
                        }
                    }
                }
                if (normPath == null) {
                    val expectedKey = keyOf(0, s, "").tagKey
                    pathless.find(expectedKey)?.let { compatible ->
                        if (compatible.refine) {
                            val refined = keyOf(compatible.id, s, "")
                            if (compatible.id in keys) keys[compatible.id] = refined
                            else upgrades[compatible.id] = refined
                            pathless.put(refined)
                        }
                        return compatible.id
                    }
                }
                val found = match(s.path, s.title, s.artist, s.album, s.durationMs, s.durationRounded)
                if (found >= 0 || (normPath == null && s.title.isNullOrBlank() && s.artist.isNullOrBlank() && s.album.isNullOrBlank())) return found
                val existing = keys[found]
                if (existing == null || (existing.tagKey.isEmpty() && s.title != null)) {
                    val key = keyOf(found, s, normPath.orEmpty())
                    keys[found] = key
                    pathless.put(key)
                }
                return found
            }

            val liked = dao.likedIds().toHashSet()
            val likes = b.likes.map { LikedEntity(idOf(it.song), it.likedAt) }.filter { liked.add(it.songId) }
            dao.likeIfNew(likes)

            val here = dao.allPlaylists().map { it.name.trim().lowercase(Locale.ROOT) to dao.playlistSongIds(it.id) }.toHashSet()
            var playlists = 0
            for (p in b.playlists) {
                val ids = p.songs.map(::idOf)
                if (!here.add(p.name.trim().lowercase(Locale.ROOT) to ids)) continue
                val now = System.currentTimeMillis()
                val created = p.createdAt.takeIf { it > 0 } ?: now
                val id = dao.insertPlaylist(PlaylistEntity(name = p.name, createdAt = created, updatedAt = p.updatedAt.takeIf { it > 0 } ?: created))
                dao.insertPlaylistSongs(ids.mapIndexed { i, song -> PlaylistSongEntity(id, i, song) })
                playlists++
            }

            val plays = history.add(b.plays) { e ->
                idOf(SongRef(e.path, e.title, e.artist, e.album, e.durationMs))
            }

            dao.addKeys(keys.values.toList())
            dao.upsertKeys(upgrades.values.toList())
            val folders = db.folders().getAll().associateBy { it.path }
            val chosen = b.folders.associate { it.path to it.enabled }
            val folderChanges = chosen.mapNotNull { (path, enabled) ->
                folders[path]?.takeIf { it.enabled != enabled }?.let { FolderChoice(path, enabled) }
            }
            // Include unavailable folders with count zero: the next scan retains their switch.
            db.folders().upsertAll(chosen.mapNotNull { (path, enabled) ->
                val old = folders[path]
                when {
                    old == null -> FolderEntity(path, enabled, 0)
                    old.enabled != enabled -> old.copy(enabled = enabled)
                    else -> null
                }
            })
            RestoreResult(likes.size, playlists, plays, settings = b.settings.isNotEmpty(), folderChanges)
        }
        onAdded()
        if (b.settings.isNotEmpty()) settings.restoreChoices(b.settings)
        // Room now owns all restored choices, including absent folders. Older pending entries
        // for those paths are superseded; other pending preferences remain intact.
        settings.forgetPendingFolders(b.folders.mapTo(HashSet()) { it.path })
        return result
    }

    /** How the next scan recognises a song that isn't here yet: its path, and its names in that folder. */
    private fun keyOf(id: Long, s: SongRef, path: String): SongKeyEntity {
        val folder = SongKeys.unqualified(path).substringBeforeLast('/', "")
        val rawTags = if (s.title.isNullOrBlank() && s.artist.isNullOrBlank() && s.album.isNullOrBlank()) "" else
            SongKeys.tags(folder, s.title.orEmpty(), s.artist.orEmpty(), s.album.orEmpty(), s.durationMs ?: 0)
        val tags = if (rawTags.isBlank()) "" else if (path.isBlank())
            SongKeys.identityKey(s.title.orEmpty(), s.artist.orEmpty(), s.album.orEmpty(), s.durationMs, s.durationRounded)
            else SongKeys.qualify(rawTags, SongKeys.volumeOf(path))
        return SongKeyEntity(id, path, tags)
    }
}

/**
 * Transaction-local index of referenced pathless orphans, including ones created or refined
 * by this import. Exact tag lookup and opposite-precision bucket lookup each take one map
 * probe; there is no traversal of orphan keys per imported reference. Duplicate identities
 * remain ambiguous, including when a refinement removes one member from an old bucket.
 */
internal class PathlessOrphanIndex(
    initial: Iterable<SongKeyEntity>,
    incomingExactTags: Sequence<String> = emptySequence(),
) {
    data class Match(val id: Long, val refine: Boolean)
    private data class Bucket(val names: List<String>, val seconds: Long, val rounded: Boolean)
    private data class Indexed(val tag: String, val bucket: Bucket)

    private val byId = HashMap<Long, Indexed>()
    private val exact = HashMap<String, MutableSet<Long>>()
    private val buckets = HashMap<Bucket, MutableSet<Long>>()

    // Only distinct exact tags matter here. Track at most two per bucket: one
    // proves a unique input identity; two prove ambiguity for the whole import.
    private val incoming = HashMap<Bucket, MutableSet<String>>()

    init {
        initial.forEach(::put)
        incomingExactTags.forEach { tag ->
            val identity = SongKeys.identityFields(tag)
            if (identity != null && !identity.rounded) {
                val tags = incoming.getOrPut(identity.bucket()) { HashSet() }
                if (tags.size < 2) tags.add(tag)
            }
        }
    }

    private fun SongKeys.PathlessIdentity.bucket() =
        Bucket(names, (durationMs + 500L) / 1000L, rounded)

    private fun <K> remove(map: MutableMap<K, MutableSet<Long>>, key: K, id: Long) {
        val ids = map[key] ?: return
        ids.remove(id)
        if (ids.isEmpty()) map.remove(key)
    }

    fun put(key: SongKeyEntity) {
        val id = key.songId
        byId.remove(id)?.let { old ->
            remove(exact, old.tag, id)
            remove(buckets, old.bucket, id)
        }
        if (key.pathKey.isNotBlank()) return
        val identity = SongKeys.identityFields(key.tagKey) ?: return
        val entry = Indexed(key.tagKey, identity.bucket())
        byId[id] = entry
        exact.getOrPut(entry.tag) { LinkedHashSet() }.add(id)
        buckets.getOrPut(entry.bucket) { LinkedHashSet() }.add(id)
    }

    fun find(tag: String): Match? {
        val identity = SongKeys.identityFields(tag) ?: return null
        exact[tag]?.let { ids ->
            return ids.singleOrNull()?.let { Match(it, false) }
        }
        val bucket = identity.bucket()
        val preciseBucket = bucket.copy(rounded = false)
        val planned = incoming[preciseBucket].orEmpty()
        if (planned.size > 1) return null
        val id = buckets[bucket.copy(rounded = !identity.rounded)]?.singleOrNull() ?: return null
        if (identity.rounded) {
            // An incoming exact identity may arrive after this rounded entry.
            if (planned.isNotEmpty() && planned.single() != byId[id]?.tag) return null
        } else {
            // An already indexed different exact version prevents refining the
            // rounded identity to this new version, regardless of input order.
            if (!buckets[preciseBucket].isNullOrEmpty()) return null
            if (planned.isNotEmpty() && planned.single() != tag) return null
        }
        return Match(id, refine = !identity.rounded)
    }
}

/** Which backup operation is currently running, if any. */
enum class BackupActivity { BackingUp, Restoring }

/** Completed backup or restore result, shown by the shell as a message. */
sealed interface BackupOutcome {
    data class BackedUp(val contents: BackupContents?) : BackupOutcome
    data class Restored(val result: RestoreResult?) : BackupOutcome
}

/**
 * Runs backup and restore on [@ApplicationScope] with a single-flight busy guard so navigating
 * away from Settings or rotating never aborts a write/restore mid-flight or drops its confirmation.
 */
@Singleton
class BackupCoordinator @Inject constructor(
    @ApplicationScope private val appScope: CoroutineScope,
    private val backup: Backup,
    private val library: LibraryRepository,
) {
    private val _activity = MutableStateFlow<BackupActivity?>(null)
    val activity: StateFlow<BackupActivity?> = _activity.asStateFlow()

    private val _outcomes = Channel<BackupOutcome>(Channel.BUFFERED)
    val outcomes: Flow<BackupOutcome> = _outcomes.receiveAsFlow()

    /** Starts a backup to [uri] if idle; returns false if another backup/restore is already running. */
    fun backUp(uri: Uri): Boolean {
        if (!_activity.compareAndSet(null, BackupActivity.BackingUp)) return false
        appScope.launch {
            val result = try {
                backup.export(uri)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BackupCoordinator", "Backup failed", e)
                null
            } finally {
                _activity.value = null
            }
            _outcomes.trySend(BackupOutcome.BackedUp(result))
        }
        return true
    }

    /** Starts a restore from [uri] if idle; returns false if another backup/restore is already running. */
    fun restore(uri: Uri): Boolean {
        if (!_activity.compareAndSet(null, BackupActivity.Restoring)) return false
        appScope.launch {
            val result = try {
                backup.import(uri)?.also { imported ->
                    // The restore transaction already persisted every switch; request one scan.
                    library.refresh()
                }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("BackupCoordinator", "Restore failed", e)
                null
            } finally {
                _activity.value = null
            }
            _outcomes.trySend(BackupOutcome.Restored(result))
        }
        return true
    }
}

/** Verify every portable metadata row before any restore mutation or successful export. */
internal fun validateBackupFields(b: BackupContents) {
    fun song(ref: SongRef) {
        validateBackupStrings(ref.path, ref.title, ref.artist, ref.album)
        validateListenDuration(ref.durationMs)
        if (ref.durationRounded && (!ref.path.isNullOrBlank() || ref.durationMs == null || ref.durationMs % 1000L != 0L))
            throw IOException("Invalid rounded song duration")
    }
    b.folders.forEach { validateBackupStrings(it.path) }
    b.likes.forEach { song(it.song) }
    b.playlists.forEach { list ->
        validateBackupStrings(list.name)
        list.songs.forEach(::song)
    }
    b.plays.forEach(::validateHistoryEntry)
    b.settings.forEach { (key, value) -> validateBackupStrings(key, value as? String) }
}
