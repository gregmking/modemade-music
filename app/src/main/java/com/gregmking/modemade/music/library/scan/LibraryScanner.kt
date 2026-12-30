package com.gregmking.modemade.music.library.scan

import android.util.Log
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.gregmking.modemade.music.library.db.FolderEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.db.SongKeyEntity
import com.gregmking.modemade.music.library.model.FolderRules
import com.gregmking.modemade.music.library.model.SongKeys
import com.gregmking.modemade.music.library.model.SongResolver
import com.gregmking.modemade.music.library.model.TagNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ScanState {
    data object Idle : ScanState
    data class ReadingTags(val done: Int, val total: Int) : ScanState
    data class Artwork(val done: Int, val total: Int) : ScanState
}

data class ScanResult(val added: Int, val changed: Int, val removed: Int, val total: Int, val millis: Long)

/**
 * The library pipeline: MediaStore -> diff -> read tags (changed files only) -> group into
 * albums and artists -> one transaction -> artwork. Safe to run often: an unchanged library
 * costs one MediaStore query and a diff.
 */
@Singleton
class LibraryScanner @Inject constructor(
    private val db: MusicDatabase,
    private val source: MediaStoreSource,
    private val tags: TagReader,
    private val art: ArtworkStore,
    private val pendingFolders: PendingFolderChoices,
    private val index: MediaIndex,
) {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    /** The artwork step of the running scan, and whether anyone is to know of it. Both guarded by this scanner. */
    private var artwork: ScanState.Artwork? = null
    private var telling = false

    /** Someone asked for a scan and waits for it: a check that ran without a word shows from here on. */
    @Synchronized fun announce() {
        telling = true
        artwork?.let { _state.value = it }
    }

    @Synchronized private fun artworkAt(step: ScanState.Artwork) {
        artwork = step
        if (telling) _state.value = step
    }

    @Synchronized private fun over() {
        artwork = null
        telling = false
        _state.value = ScanState.Idle
    }

    // Existing active keys can be upgraded from their stored URI; historic orphan volumes
    // are unknowable. Upgrade within the first successful transaction, before removing rows.
    private var keysUpgraded = false

    /**
     * @param full manual Rescan: re-read every file's tags and re-extract every cover, for files
     *   that were retagged without their modified date changing.
     */
    suspend fun scan(full: Boolean = false, onIndexed: suspend () -> Unit = {}): ScanResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        try {
            val (rows, indexVersion) = queryOneIndex()
            val lastVersion = index.scannedVersion()
            val rebuilt = lastVersion != null && indexVersion != null && lastVersion != indexVersion

            // 1. Folders: keep the user's choices, add newly seen folders with the default.
            val enabled = updateFolders(rows)

            // 2. Diff against what's stored.
            val wanted = rows.filter { FolderRules.folderKey(it.relativePath) in enabled }
            val stored = db.songs().fingerprints().associateBy { it.id }
            val toRead = if (full) wanted else wanted.filter { row ->
                val old = stored[row.id]
                old == null || old.dateModified != row.dateModified || old.size != row.size ||
                    old.durationMs != row.durationMs ||
                    // Moved or renamed: the id stays, but the path, folder and file-name title change.
                    old.relativePath != row.relativePath || old.fileName != row.fileName ||
                    // In a rebuilt index the same id and path on another card is another file.
                    (rebuilt && old.uri != row.uri.toString())
            }
            // Songs stored before dates added, genres or volume-specific URIs were kept just get those.
            val readIds = toRead.mapTo(HashSet()) { it.id }
            val newStoreFields = wanted.filter { row ->
                row.id !in readIds && stored[row.id]?.let {
                    it.dateAdded != row.dateAdded || it.genre != row.genre || it.uri != row.uri.toString()
                } == true
            }
            val wantedIds = wanted.mapTo(HashSet()) { it.id }
            val removed = stored.keys.filter { it !in wantedIds }
            val added = toRead.count { it.id !in stored }

            // 3. Read tags for new and changed files, 4 at a time.
            val t0 = System.currentTimeMillis()
            val read = readTags(toRead)
            val t1 = System.currentTimeMillis()

            // 4. Regroup in memory, then write only the rows that differ from what's stored, so a
            //    scan that changes one song doesn't rewrite (and wake every screen observing) the
            //    whole library.
            var touchedAlbums: Set<Long> = emptySet()
            db.withTransaction {
                if (!keysUpgraded) upgradeLiveSongKeys(db)
                if (rebuilt) detachReusedIds(db, rows)
                newStoreFields.forEach { db.songs().setStoreFields(it.id, it.dateAdded, it.genre, it.uri.toString()) }
                // The provider may begin returning volume-specific URIs without retagging the file.
                val volumeChanges = newStoreFields.filter { SongKeys.volume(it.uri.toString()) != SongKeys.volume(stored[it.id]?.uri) }
                if (volumeChanges.isNotEmpty()) {
                    val changed = volumeChanges.map { it.id }.chunked(900).flatMap { db.songs().byIds(it) }
                    writeSongKeys(db, changed)
                }
                if (read.isNotEmpty() || removed.isNotEmpty()) touchedAlbums = applyChanges(read, removed)
                else if (rebuilt || !keysUpgraded || volumeChanges.isNotEmpty()) relinkSongs(db, index.expectedVolumes())
            }
            // Only once the ids are safely moved: a scan cut short does it again.
            if (indexVersion != null && indexVersion != lastVersion) index.setScannedVersion(indexVersion)
            keysUpgraded = true

            val t2 = System.currentTimeMillis()
            // Songs, albums and artists are browsable now; artwork fills in from here.
            onIndexed()
            // 5. Artwork for albums that need it.
            extractArtwork(full, touchedAlbums)
            Log.i(TAG, "Timing: query+diff=${t0 - started}ms tags=${t1 - t0}ms db=${t2 - t1}ms art=${System.currentTimeMillis() - t2}ms")

            ScanResult(added, toRead.size - added, removed.size, wanted.size, System.currentTimeMillis() - started)
                .also { Log.i(TAG, "Scan done: $it") }
        } finally {
            over()
        }
    }

    /** MediaStore's files and the version of the index they all came from, in case it's rebuilt meanwhile. */
    private suspend fun queryOneIndex(): Pair<List<AudioRow>, String?> {
        var version = index.version()
        repeat(3) {
            val rows = queryChecked()
            val after = index.version()
            if (after == version) return rows to version
            version = after
        }
        throw IOException("MediaStore kept changing")
    }

    /**
     * MediaStore's files. An empty answer while songs are stored is asked again a few seconds
     * later before it's believed: just after boot or a storage hiccup MediaStore can briefly list
     * nothing, and taking that at its word would empty the library and the folder choices.
     */
    private suspend fun queryChecked(): List<AudioRow> {
        val rows = source.queryAll()
        if (rows.isNotEmpty() || db.songs().count() == 0) return rows
        delay(EMPTY_RECHECK_MS)
        return source.queryAll()
    }

    /** First run: find the folders that contain audio, without reading any files yet. */
    suspend fun discoverFolders() = withContext(Dispatchers.IO) {
        updateFolders(source.queryAll())
    }

    /**
     * In one transaction, so a folder the user switches on or off while a scan runs keeps that
     * choice: the switch lands either before this reads the folders or after it writes them.
     */
    private suspend fun updateFolders(rows: List<AudioRow>): Set<String> {
        val pending = pendingFolders.pendingFolders()
        val taken = HashSet<String>()
        val enabled = db.withTransaction {
            val counts = rows.groupingBy { FolderRules.folderKey(it.relativePath) }.eachCount()
            val known = db.folders().getAll().associateBy { it.path }
            val folders = counts.map { (path, count) ->
                // A folder new to this phone takes the switch a restored backup had for it.
                val on = known[path]?.enabled ?: pending[path]?.also { taken.add(path) } ?: FolderRules.enabledByDefault(path)
                FolderEntity(path, on, count)
            }
            // A folder with no currently indexed files may return later (for instance on an
            // ejected SD card). Keep its switch, but set its count to zero so it is hidden in
            // the folder picker until it returns. Only write rows that actually changed.
            val absent = known.values.filter { it.path !in counts && it.audioCount != 0 }
                .map { it.copy(audioCount = 0) }
            db.folders().upsertAll(folders.filter { known[it.path] != it } + absent)
            folders.filter { it.enabled }.mapTo(HashSet()) { it.path }
        }
        if (taken.isNotEmpty()) pendingFolders.forgetPendingFolders(taken)
        return enabled
    }

    private suspend fun readTags(rows: List<AudioRow>): List<SongEntity> = coroutineScope {
        if (rows.isEmpty()) return@coroutineScope emptyList()
        val done = AtomicInteger(0)
        _state.value = ScanState.ReadingTags(0, rows.size)
        val io = Dispatchers.IO.limitedParallelism(6)
        rows.chunked(50).map { chunk ->
            async(io) {
                chunk.map { row ->
                    val t = SongResolver.resolve(tags.read(row.uri), row.storeTags, row.fileName, row.relativePath)
                    SongEntity(
                        id = row.id,
                        uri = row.uri.toString(),
                        folderKey = FolderRules.folderKey(row.relativePath),
                        relativePath = row.relativePath,
                        fileName = row.fileName,
                        dateModified = row.dateModified,
                        dateAdded = row.dateAdded,
                        genre = row.genre,
                        size = row.size,
                        mime = row.mime,
                        title = t.title,
                        sortTitle = TagNormalizer.sortKey(t.title),
                        artist = t.artist,
                        album = t.album,
                        albumArtistTag = t.albumArtistTag,
                        trackNo = t.trackNo,
                        discNo = t.discNo,
                        year = t.year,
                        durationMs = row.durationMs,
                    ).also { _state.value = ScanState.ReadingTags(done.incrementAndGet(), rows.size) }
                }
            }
        }.awaitAll().flatten()
    }

    /**
     * Albums and artists are grouped from the whole library, since one new song can move others
     * (a second artist turns an album into a compilation), but only the songs, albums, artists
     * and search entries that come out different from the stored ones are written or deleted.
     * Runs inside the caller's transaction.
     */
    internal suspend fun applyChanges(read: List<SongEntity>, removed: List<Long>): Set<Long> {
        val storedSongs = db.songs().getAll().associateBy { it.id }
        val gone = removed.toHashSet().apply { read.forEach { add(it.id) } }
        // In song id order, as grouping takes an album's title and artist name from its first song:
        // any other order could flip their spelling ("The Beatles" / "Beatles") between scans.
        val songs = (storedSongs.values.filter { it.id !in gone } + read).sortedBy { it.id }
        val storedAlbums = db.albums().getAll()
        val aggregates = Aggregates.build(songs, storedAlbums.associateBy { it.id })

        removed.chunked(900).forEach { db.songs().deleteByIds(it) }
        aggregates.songs.filter { storedSongs[it.id] != it }.chunked(500).forEach { db.songs().upsertAll(it) }
        if (read.isNotEmpty()) writeSongKeys(db, read)
        relinkSongs(db, index.expectedVolumes())

        upsertChanged(aggregates.albums, storedAlbums, { it.id }, db.albums()::deleteByIds, db.albums()::upsertAll)
        // Artist art isn't decided here: keep what's stored, and let refreshArt move it if needed.
        val storedArtists = db.artists().getAll()
        val storedArt = storedArtists.associate { it.id to it.artKey }
        val artists = aggregates.artists.map { it.copy(artKey = storedArt[it.id]) }
        upsertChanged(artists, storedArtists, { it.id }, db.artists()::deleteByIds, db.artists()::upsertAll)
        db.artists().refreshArt()

        // Search rows have no identity of their own: one per (kind, id). A stored row is kept if
        // its text is still right (and it's the first for its key); anything else is deleted, and
        // missing or changed entries are added under new rowids past the highest in use.
        val storedSearch = db.search().getAll()
        val wantedText = aggregates.search.associate { (it.kind to it.refId) to it.text }
        val kept = HashSet<Pair<String, Long>>()
        val stale = ArrayList<Int>()
        for (e in storedSearch) {
            val key = e.kind to e.refId
            if (wantedText[key] != e.text || !kept.add(key)) stale += e.rowId
        }
        stale.chunked(900).forEach { db.search().deleteByRowIds(it) }
        var row = (storedSearch.maxOfOrNull { it.rowId } ?: 0) + 1
        val fresh = aggregates.search.filter { (it.kind to it.refId) !in kept }.map { it.copy(rowId = row++) }
        fresh.chunked(500).forEach { db.search().insertAll(it) }

        val readIds = read.mapTo(HashSet()) { it.id }
        return buildSet {
            removed.forEach { id -> storedSongs[id]?.albumId?.let(::add) }
            read.forEach { s -> storedSongs[s.id]?.albumId?.let(::add) }
            aggregates.songs.forEach { s -> if (s.id in readIds) add(s.albumId) }
        }
    }

    /** Deletes stored rows that are no longer wanted and writes wanted rows that differ from storage. */
    private suspend fun <T> upsertChanged(
        wanted: List<T>,
        stored: List<T>,
        id: (T) -> Long,
        delete: suspend (List<Long>) -> Unit,
        upsert: suspend (List<T>) -> Unit,
    ) {
        val storedById = stored.associateBy(id)
        val wantedIds = wanted.mapTo(HashSet(), id)
        storedById.keys.filter { it !in wantedIds }.chunked(900).forEach { delete(it) }
        wanted.filter { storedById[id(it)] != it }.chunked(500).forEach { upsert(it) }
    }

    internal suspend fun extractArtwork(refreshAll: Boolean, touchedAlbums: Set<Long> = emptySet()) = coroutineScope {
        if (refreshAll) {
            coverlessAlbums.clear()
            greyCovers.clear()
        } else if (touchedAlbums.isNotEmpty()) {
            coverlessAlbums.removeAll(touchedAlbums)
        }
        val albums = db.albums().getAll()
        if (touchedAlbums.isNotEmpty()) {
            val liveIds = albums.mapTo(HashSet()) { it.id }
            coverlessAlbums.retainAll(liveIds)
        }
        val pending = if (refreshAll) albums else albums.filter {
            (it.artKey == null && it.id !in coverlessAlbums) || it.id in touchedAlbums
        }
        var anyArtChanged = false
        if (pending.isNotEmpty()) {
            val songsByAlbum = db.songs().getAll().groupBy { it.albumId }
            val done = AtomicInteger(0)
            // Albums with no cover are looked at again each time the app starts. That isn't worth
            // mentioning, unless one turns out to have a cover after all or someone asks.
            if (refreshAll || touchedAlbums.isNotEmpty()) announce()
            artworkAt(ScanState.Artwork(0, pending.size))
            // Batches, so lists update in visible steps instead of re-querying after every album.
            pending.chunked(48).forEach { batch ->
                val results = batch.map { album ->
                    async(artDispatcher) {
                        val tracks = songsByAlbum[album.id]
                            ?.sortedWith(compareBy({ it.discNo ?: 0 }, { it.trackNo ?: 0 }, { it.id }))
                            .orEmpty()
                        val key = tracks.firstNotNullOfOrNull { art.extract(it.uri.toUri()) }
                        if (key == null) coverlessAlbums.add(album.id) else coverlessAlbums.remove(album.id)
                        if (key != null) announce()
                        artworkAt(ScanState.Artwork(done.incrementAndGet(), pending.size))
                        album to key
                    }
                }.awaitAll()
                val changed = results.filter { (album, key) -> key != album.artKey }
                if (changed.isNotEmpty()) {
                    anyArtChanged = true
                    db.withTransaction {
                        changed.forEach { (album, key) -> db.albums().setArt(album.id, key) }
                        db.artists().refreshArt()
                    }
                }
            }
        }
        if (refreshAll || anyArtChanged || touchedAlbums.isNotEmpty()) {
            art.prune(db.albums().getAll().mapNotNull { it.artKey }.toSet())
        }
        if (refreshAll || anyArtChanged || albums.any { it.artKey != null && it.seedColor == null && it.artKey !in greyCovers }) {
            computeSeeds()
        }
    }

    /**
     * Album color seeds for covers that don't have one yet. Covers without a usable color keep
     * null and are retried only when their art changes. Each distinct cover is read once.
     */
    private suspend fun computeSeeds() = coroutineScope {
        val pending = db.albums().getAll().filter { it.artKey != null && it.seedColor == null && it.artKey !in greyCovers }
        if (pending.isEmpty()) return@coroutineScope
        val started = System.currentTimeMillis()
        val seeds = pending.mapNotNull { it.artKey }.distinct().map { key ->
            async(artDispatcher) { key to art.seed(key) }
        }.awaitAll().toMap()
        greyCovers += seeds.filterValues { it == null }.keys
        db.withTransaction {
            pending.forEach { album -> seeds[album.artKey]?.let { db.albums().setSeed(album.id, it) } }
        }
        Log.i(TAG, "Seed colors: ${seeds.size} covers in ${System.currentTimeMillis() - started}ms")
    }

    /** Albums confirmed to have no cover art, so unchanged foreground scans don't re-probe them. */
    private val coverlessAlbums = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /** Covers with no usable color, so they aren't re-read on every scan of this process. */
    private val greyCovers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val artDispatcher = Dispatchers.IO.limitedParallelism(4)

    private companion object {
        const val TAG = "LibraryScanner"
        const val EMPTY_RECHECK_MS = 5_000L
    }
}

/** Preserve a known volume when a provider temporarily gives only the merged external alias. */
private fun keyOf(s: SongEntity, previous: SongKeyEntity?): SongKeyEntity {
    val volume = SongKeys.volume(s.uri) ?: previous?.pathKey?.let(SongKeys::volumeOf)
    return SongKeyEntity(
        s.id,
        SongKeys.qualify(SongKeys.path(s.relativePath, s.fileName), volume),
        SongKeys.qualify(SongKeys.tags(s.relativePath, s.title, s.artist, s.album, s.durationMs), volume),
    )
}

/** Atomic, non-destructive key-format upgrade: never guess the volume of absent/orphaned songs. */
internal suspend fun upgradeLiveSongKeys(db: MusicDatabase) {
    val user = db.userData()
    val old = user.allKeys().associateBy { it.songId }
    val changed = db.songs().getAll().map { keyOf(it, old[it.id]) }.filter { old[it.songId] != it }
    changed.chunked(500).forEach { user.upsertKeys(it) }
}

private suspend fun writeSongKeys(db: MusicDatabase, songs: List<SongEntity>) {
    val user = db.userData()
    val previous = songs.map { it.id }.chunked(900).flatMap { user.keysForIds(it) }.associateBy { it.songId }
    val changed = songs.map { keyOf(it, previous[it.id]) }.filter { previous[it.songId] != it }
    changed.chunked(500).forEach { user.upsertKeys(it) }
}

/**
 * After Android rebuilt its media index, an id in [rows] may be another file than the one that was
 * liked, played or put in a playlist. Everything named by an id that isn't provably the same file
 * moves to an id of its own (negative, so never MediaStore's) with the old song's key, from where
 * [relinkSongs] takes it to the right song, now or when its file turns up. Runs before new keys
 * are written, inside the scan's transaction.
 */
internal suspend fun detachReusedIds(db: MusicDatabase, rows: List<AudioRow>) {
    val user = db.userData()
    val byId = rows.associateBy { it.id }
    val keys = user.allKeys().associateBy { it.songId }
    fun same(key: SongKeyEntity): Boolean {
        val row = byId[key.songId] ?: return false
        val volume = SongKeys.volumeOf(key.pathKey)
        val here = SongKeys.volume(row.uri.toString())
        return SongKeys.unqualified(key.pathKey) == SongKeys.path(row.relativePath, row.fileName) &&
            (volume == null || here == null || volume == here)
    }
    val named = user.namedMediaIds().toHashSet()
    for (id in named + keys.keys.filter { it >= 0 }) {
        val key = keys[id]
        if (key != null && same(key)) continue
        if (id in named) {
            val own = -(TagNormalizer.stableId("rebuilt:$id:${key?.pathKey}:${key?.tagKey}") and Long.MAX_VALUE) - 1
            if (key != null) user.upsertKeys(listOf(key.copy(songId = own)))
            user.moveLike(id, own)
            user.deleteLike(id)
            user.movePlays(id, own)
            user.movePlaylistPlaces(id, own)
        }
        if (key != null) user.deleteKey(id)
    }
}

/**
 * Songs that likes, plays or playlists still name but that are gone: if one came back under a
 * new id (same file path, or same tags in the same folder and volume), move what named it.
 *
 * Legacy orphans have no volume proof. Their exact relative path alone is no longer enough:
 * require matching tags in the same folder and a unique candidate. A path-only legacy orphan
 * waits rather than risking a transfer to a different recording on another card.
 *
 * Music moved to a new card (or a backup restored on a new phone) has the same paths and tags on
 * another volume. That's only taken for a move when the old volume isn't in [expectedVolumes], so
 * a card that's merely out keeps its songs, and when exactly one file matches both.
 */
internal suspend fun relinkSongs(db: MusicDatabase, expectedVolumes: Set<String>? = null) {
    val user = db.userData()
    val orphans = user.orphanKeys()
    // Only old imports/old app databases need the legacy map. New known-volume keys use indexes.
    fun volumeIsGone(key: SongKeyEntity) =
        expectedVolumes != null && SongKeys.volumeOf(key.pathKey)?.let { it !in expectedVolumes } == true
    val candidatesByVolumeUnknown = if (orphans.any { (SongKeys.volumeOf(it.pathKey) == null || volumeIsGone(it)) && it.tagKey.isNotBlank() })
        db.songs().getAll() else emptyList()
    val legacy = candidatesByVolumeUnknown.groupBy { SongKeys.tags(it.relativePath, it.title, it.artist, it.album, it.durationMs) }
    val identities = if (orphans.any { it.pathKey.isBlank() && SongKeys.identityFields(it.tagKey) != null })
        candidatesByVolumeUnknown.groupBy { SongKeys.identityNames(it.title, it.artist, it.album) } else emptyMap()
    for (old in orphans) {
        val now = (if (SongKeys.volumeOf(old.pathKey) != null) {
            user.songsAtPath(old.pathKey).singleOrNull()
                ?: user.songsWithTags(old.tagKey).singleOrNull()
                ?: legacy.takeIf { volumeIsGone(old) }?.get(SongKeys.unqualified(old.tagKey))
                    ?.singleOrNull { SongKeys.path(it.relativePath, it.fileName) == SongKeys.unqualified(old.pathKey) }?.id
        } else if (old.pathKey.isBlank()) {
            val identity = SongKeys.identityFields(old.tagKey) ?: continue
            SongKeys.matchingVersion(identities[identity.names].orEmpty(), identity.durationMs, identity.rounded)?.id
        } else {
            val candidates = legacy[SongKeys.unqualified(old.tagKey)].orEmpty()
            val exact = candidates.filter { SongKeys.path(it.relativePath, it.fileName) == old.pathKey }
            if (exact.isNotEmpty()) exact.singleOrNull()?.id else candidates.singleOrNull()?.id
        }) ?: continue
        user.moveLike(old.songId, now)
        user.deleteLike(old.songId)
        user.movePlays(old.songId, now)
        user.movePlaylistPlaces(old.songId, now)
        user.deleteKey(old.songId)
        Log.i("LibraryScanner", "Relinked song ${old.songId} -> $now")
    }
    user.pruneKeys()
}
