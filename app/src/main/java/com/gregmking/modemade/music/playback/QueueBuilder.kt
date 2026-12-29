package com.gregmking.modemade.music.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.SmartList
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.library.db.AlbumEntity
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.model.Folders
import com.gregmking.modemade.music.library.model.Genres
import com.gregmking.modemade.music.library.model.Sorting
import com.gregmking.modemade.music.library.scan.ArtworkStore
import com.gregmking.modemade.music.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** A built playlist plus the "Playing from …" label Now Playing shows above the art. */
class Queue(val items: List<MediaItem>, val metadata: MediaMetadata)

@Singleton
class QueueBuilder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: MusicDatabase,
    private val artwork: ArtworkStore,
    private val settings: SettingsRepository,
    private val userData: UserDataRepository,
) {
    /** Built off the main thread: a whole library is thousands of items. */
    suspend fun build(playContext: PlayContext): Queue = withContext(Dispatchers.IO) {
        val albums = db.albums().getAll().associateBy { it.id }
        val songs = when (playContext) {
            // In the Songs tab's order, so the queue follows the list it was started from.
            PlayContext.AllSongs -> Sorting.songs(db.songs().observeAll().first(), settings.songSort.first())
            is PlayContext.Album -> db.songs().forAlbum(playContext.id)
            is PlayContext.Artist -> db.songs().observeForArtist(playContext.id).first()
            is PlayContext.LikedByArtist -> userData.likedBy(playContext.artistId).first()
            is PlayContext.Playlist -> SmartList.of(playContext.id)?.let { userData.songs(it).first() }
                ?: userData.playlistSongs(playContext.id)
            is PlayContext.Genre -> Genres.one(db.songs().getAll(), playContext.id)?.songs.orEmpty()
            is PlayContext.Folder -> db.songs().getAll().let { all ->
                Folders.pathOf(all, playContext.id)?.let { Folders.songsUnder(all, it) }.orEmpty()
            }
        }
        // Each album's cover is looked up once, not once per song.
        val art = HashMap<Long, Uri?>()
        Queue(songs.mapNotNull { item(it, albums[it.albumId], art) }, metadata(playContext))
    }

    /** A persisted playlist occurrence: require the slot and ID to still agree with the UI. */
    suspend fun playlistSlot(playlistId: Long, position: Int, expectedId: Long): Pair<Queue, Int>? = withContext(Dispatchers.IO) {
        if (playlistId < 0 || position < 0 || expectedId < 0) return@withContext null
        val rows = userData.tracks(playlistId).first()
        val albums = db.albums().getAll().associateBy { it.id }
        val art = HashMap<Long, Uri?>()
        val projected = rows.mapNotNull { row -> item(row.song, albums[row.song.albumId], art)?.let { row.position to it } }
        val index = projected.indexOfFirst { it.first == position && it.second.mediaId == expectedId.toString() }
        if (index < 0) return@withContext null
        Queue(projected.map { it.second }, metadata(PlayContext.Playlist(playlistId))) to index
    }

    /** Songs by id, in the order given; any no longer in the library are left out. */
    suspend fun songs(ids: List<Long>): List<MediaItem> = withContext(Dispatchers.IO) {
        val albums = db.albums().getAll().associateBy { it.id }
        val byId = ids.distinct().chunked(900).flatMap { db.songs().byIds(it) }.associateBy { it.id }
        val art = HashMap<Long, Uri?>()
        ids.mapNotNull { id -> byId[id]?.let { item(it, albums[it.albumId], art) } }
    }

    /** The queue's label ("Playing from album · …") and the context it came from. */
    suspend fun metadata(playContext: PlayContext): MediaMetadata = withContext(Dispatchers.IO) {
        // Folders are opened by path, which their id can't be turned back into without the library.
        val folderPath = (playContext as? PlayContext.Folder)?.let { Folders.pathOf(db.songs().getAll(), it.id) }
        val (label, name) = when (playContext) {
            PlayContext.AllSongs -> R.string.playing_from to context.getString(R.string.ui_music_songs)
            is PlayContext.Album -> R.string.playing_from_album to (db.albums().observe(playContext.id).first()?.title ?: "")
            is PlayContext.Artist -> R.string.playing_from_artist to (db.artists().observe(playContext.id).first()?.name ?: "")
            is PlayContext.LikedByArtist -> R.string.playing_from to
                context.getString(R.string.liked_songs_by, db.artists().observe(playContext.artistId).first()?.name ?: "")
            is PlayContext.Playlist -> when (SmartList.of(playContext.id)) {
                SmartList.Liked -> R.string.playing_from to context.getString(R.string.liked_songs)
                SmartList.RecentlyAdded -> R.string.playing_from to context.getString(R.string.recently_added)
                SmartList.RecentlyPlayed -> R.string.playing_from to context.getString(R.string.recently_played)
                null -> R.string.playing_from_playlist to (userData.playlistName(playContext.id) ?: "")
            }
            is PlayContext.Genre -> R.string.playing_from_genre to
                (Genres.nameOf(db.songs().getAll(), playContext.id) ?: "")
            is PlayContext.Folder -> R.string.playing_from_folder to
                (folderPath?.let(Folders::name)?.ifEmpty { null } ?: context.getString(R.string.ui_parity_folders_browse))
        }
        MediaMetadata.Builder()
            .setTitle(name)
            .setSubtitle(context.getString(label))
            .setExtras(Bundle().apply {
                putString(PlaybackExtras.CONTEXT_KIND, playContext.kind)
                putLong(PlaybackExtras.CONTEXT_ID, playContext.refId)
                folderPath?.let { putString(PlaybackExtras.CONTEXT_PATH, it) }
            })
            .build()
    }

    private fun item(song: SongEntity, album: AlbumEntity?, art: HashMap<Long, Uri?>): MediaItem? {
        if (!isLocalAudioUri(song.uri)) return null
        val cover = art.getOrPut(song.albumId) { album?.artKey?.let { artwork.large(it) }?.takeIf { it.exists() }?.toUri() }
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setAlbumArtist(album?.artistName)
            .setTrackNumber(song.trackNo)
            .setDiscNumber(song.discNo)
            .setReleaseYear(song.year)
            .setDurationMs(song.durationMs)
            .setArtworkUri(cover)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setExtras(Bundle().apply {
                putLong(PlaybackExtras.ALBUM_ID, song.albumId)
                putLong(PlaybackExtras.ARTIST_ID, song.artistId)
                putLong(PlaybackExtras.FILE_SIZE, song.size)
            })
            .build()
        return MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(song.uri)
            .setMimeType(song.mime)
            .setMediaMetadata(metadata)
            .build()
    }
}

/** Only MediaStore audio items indexed by the authoritative library enter the service. */
internal fun isLocalAudioUri(raw: String): Boolean {
    val uri = Uri.parse(raw)
    val segments = uri.pathSegments
    return uri.scheme == "content" && uri.authority == "media" &&
        uri.query == null && uri.fragment == null && segments.size == 4 &&
        segments[0].isNotBlank() && segments[1] == "audio" && segments[2] == "media" &&
        (segments[3].toLongOrNull()?.let { it >= 0 } == true)
}
