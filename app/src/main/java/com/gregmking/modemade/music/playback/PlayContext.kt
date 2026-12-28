package com.gregmking.modemade.music.playback

import android.os.Bundle

/**
 * What the user asked to play: an album, an artist, a playlist, a smart list or the whole library. The UI never builds
 * queues itself; it sends one of these and the service builds the playlist.
 */
sealed interface PlayContext {
    data object AllSongs : PlayContext
    data class Album(val id: Long) : PlayContext
    data class Artist(val id: Long) : PlayContext
    /** An artist's liked songs, most recently liked first. */
    data class LikedByArtist(val artistId: Long) : PlayContext
    /** A playlist; a negative id is a [com.gregmking.modemade.music.library.SmartList]. */
    data class Playlist(val id: Long) : PlayContext
    /** A genre, by [com.gregmking.modemade.music.library.model.Genres.id]. */
    data class Genre(val id: Long) : PlayContext
    /** A folder and everything below it, by [com.gregmking.modemade.music.library.model.Folders.id]. */
    data class Folder(val id: Long) : PlayContext

    val kind: String get() = when (this) {
        AllSongs -> KIND_SONGS
        is Album -> KIND_ALBUM
        is Artist -> KIND_ARTIST
        is LikedByArtist -> KIND_LIKED_BY_ARTIST
        is Playlist -> KIND_PLAYLIST
        is Genre -> KIND_GENRE
        is Folder -> KIND_FOLDER
    }
    val refId: Long get() = when (this) {
        AllSongs -> 0
        is Album -> id
        is Artist -> id
        is LikedByArtist -> artistId
        is Playlist -> id
        is Genre -> id
        is Folder -> id
    }

    companion object {
        const val KIND_SONGS = "songs"
        const val KIND_ALBUM = "album"
        const val KIND_ARTIST = "artist"
        const val KIND_LIKED_BY_ARTIST = "liked_artist"
        const val KIND_PLAYLIST = "playlist"
        const val KIND_GENRE = "genre"
        const val KIND_FOLDER = "folder"

        fun of(kind: String?, id: Long): PlayContext? = when (kind) {
            KIND_SONGS -> AllSongs
            KIND_ALBUM -> Album(id)
            KIND_ARTIST -> Artist(id)
            KIND_LIKED_BY_ARTIST -> LikedByArtist(id)
            KIND_PLAYLIST -> Playlist(id)
            KIND_GENRE -> Genre(id)
            KIND_FOLDER -> Folder(id)
            else -> null
        }
    }
}

/** Arguments of the "play context" session command. */
internal object PlayArgs {
    private const val KIND = "kind"
    private const val ID = "id"
    private const val START = "start"
    private const val SHUFFLE = "shuffle"

    fun bundle(context: PlayContext, startSongId: Long?, shuffle: Boolean) = Bundle().apply {
        putString(KIND, context.kind)
        putLong(ID, context.refId)
        putLong(START, startSongId ?: -1)
        putBoolean(SHUFFLE, shuffle)
    }

    fun context(b: Bundle) = PlayContext.of(b.getString(KIND), b.getLong(ID))
    fun start(b: Bundle) = b.getLong(START, -1).takeIf { it >= 0 }
    fun shuffle(b: Bundle) = b.getBoolean(SHUFFLE)
}

/** These commands are granted only to our own controller (same package and UID). */
internal object Commands {
    const val PLAY_CONTEXT = "com.gregmking.modemade.music.PLAY_CONTEXT"
    const val TOGGLE_SHUFFLE = "com.gregmking.modemade.music.TOGGLE_SHUFFLE"
    const val CYCLE_REPEAT = "com.gregmking.modemade.music.CYCLE_REPEAT"
    const val REMOVE_QUEUE_INDEX = "com.gregmking.modemade.music.REMOVE_QUEUE_INDEX"
    const val MOVE_IN_QUEUE = "com.gregmking.modemade.music.MOVE_IN_QUEUE"
    const val REMOVE_SONG = "com.gregmking.modemade.music.REMOVE_SONG"
    const val TOGGLE_LIKE = "com.gregmking.modemade.music.TOGGLE_LIKE"
    const val SKIP_NEXT = "com.gregmking.modemade.music.SKIP_NEXT"
    const val SKIP_PREVIOUS = "com.gregmking.modemade.music.SKIP_PREVIOUS"
    const val PLAY_EXTERNAL = "com.gregmking.modemade.music.PLAY_EXTERNAL"
    const val PLAY_PLAYLIST_SLOT = "com.gregmking.modemade.music.PLAY_PLAYLIST_SLOT"
    const val PLAY_FROM_SEARCH = "com.gregmking.modemade.music.PLAY_FROM_SEARCH"
    const val SET_SLEEP_TIMER = "com.gregmking.modemade.music.SET_SLEEP_TIMER"
    const val RESTORE = "com.gregmking.modemade.music.RESTORE"
    const val ENQUEUE = "com.gregmking.modemade.music.ENQUEUE"
    const val CLEAR_UP_NEXT = "com.gregmking.modemade.music.CLEAR_UP_NEXT"
    const val PERMISSION_LOST = "com.gregmking.modemade.music.PERMISSION_LOST"
    const val TOGGLE_PLAY_PAUSE = "com.gregmking.modemade.music.TOGGLE_PLAY_PAUSE"
    const val PLAY_QUEUE_INDEX = "com.gregmking.modemade.music.PLAY_QUEUE_INDEX"
    val all = listOf(PLAY_CONTEXT, TOGGLE_SHUFFLE, CYCLE_REPEAT, MOVE_IN_QUEUE, RESTORE,
        ENQUEUE, CLEAR_UP_NEXT, PERMISSION_LOST, TOGGLE_PLAY_PAUSE, PLAY_QUEUE_INDEX, SET_SLEEP_TIMER, REMOVE_SONG, PLAY_FROM_SEARCH, PLAY_EXTERNAL, PLAY_PLAYLIST_SLOT, TOGGLE_LIKE, SKIP_NEXT, SKIP_PREVIOUS, REMOVE_QUEUE_INDEX)
}

/** Arguments of [Commands.ENQUEUE]. A song, or an album or artist as a [PlayContext] kind. */
internal object EnqueueArgs {
    const val KIND_SONG = "song"
    private const val KIND = "kind"
    private const val ID = "id"
    private const val NEXT = "next"

    fun bundle(kind: String, id: Long, next: Boolean) = Bundle().apply {
        putString(KIND, kind)
        putLong(ID, id)
        putBoolean(NEXT, next)
    }

    fun kind(b: Bundle) = b.getString(KIND)
    fun id(b: Bundle) = b.getLong(ID)
    fun next(b: Bundle) = b.getBoolean(NEXT)
}

/** Extras on each song's MediaMetadata, and on the playlist metadata. */
object PlaybackExtras {
    const val ALBUM_ID = "albumId"
    const val ARTIST_ID = "artistId"
    const val FILE_SIZE = "fileSize"
    const val CONTEXT_KIND = "contextKind"
    const val CONTEXT_ID = "contextId"

    /** A folder's path, on the playlist metadata of a folder's queue. */
    const val CONTEXT_PATH = "contextPath"
}

/** Arguments of [Commands.MOVE_IN_QUEUE]: positions in play order, counted from its start. */
internal object QueueArgs {
    const val FROM = "from"
    const val TO = "to"

    fun bundle(from: Int, to: Int) = Bundle().apply { putInt(FROM, from); putInt(TO, to) }
}
