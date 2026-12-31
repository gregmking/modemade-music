package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.library.model.AlbumSort
import com.gregmking.modemade.music.library.model.ArtistSort
import com.gregmking.modemade.music.library.model.SongSort

/** UI commands are deliberately media-engine-free. The ViewModel owns all actual mutations. */
internal interface MusicActions {
    fun refresh()
    fun rescan()
    fun setFolderEnabled(path: String, enabled: Boolean)
    fun finishFolderSetup()
    fun cancelFolderSetup()
    fun setArtistSort(sort: ArtistSort)
    fun setAlbumSort(sort: AlbumSort)
    fun setSongSort(sort: SongSort)
    fun connectPlayback()
    fun albumsAsGrid(grid: Boolean)
    fun setSearchQuery(query: String)
    fun playTrack(id: Long, albumId: Long? = null)
    fun playArtistTrack(artistId: Long, songId: Long)
    fun playAlbum(id: Long, shuffle: Boolean = false)
    fun playArtist(id: Long, shuffle: Boolean = false)
    fun shuffleAll()
    fun setLiked(id: Long, liked: Boolean)
    fun togglePlaying()
    fun seekTo(positionMs: Long)
    fun previous()
    fun next()
    fun toggleShuffle()
    fun cycleRepeat()
    fun enqueue(id: Long, next: Boolean = false)
    fun clearUpNext()
}


/** A row tap (or its menu Play action) starts at the song in exactly the displayed collection. */
internal sealed interface MusicTrackContext {
    data object AllSongs : MusicTrackContext
    data class Album(val id: Long) : MusicTrackContext
    data class Artist(val id: Long) : MusicTrackContext
}

internal fun MusicActions.playInContext(id: Long, context: MusicTrackContext) {
    when (context) {
        MusicTrackContext.AllSongs -> playTrack(id)
        is MusicTrackContext.Album -> playTrack(id, context.id)
        is MusicTrackContext.Artist -> playArtistTrack(context.id, id)
    }
}
