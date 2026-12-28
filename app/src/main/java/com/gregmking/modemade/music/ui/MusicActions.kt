package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.presentation.MusicViewModel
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
    fun playLikedTrack(songId: Long)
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
    fun playQueueIndex(canonicalIndex: Int)
    fun moveQueue(from: Int, to: Int)
    fun enqueue(id: Long, next: Boolean = false)
    fun clearUpNext()
}

internal class ViewModelMusicActions(private val model: MusicViewModel) : MusicActions {
    override fun refresh() { model.refresh() }
    override fun rescan() { model.rescan() }
    override fun setFolderEnabled(path: String, enabled: Boolean) { model.setFolderEnabled(path, enabled) }
    override fun finishFolderSetup() { model.finishFolderSetup() }
    override fun cancelFolderSetup() { model.cancelFolderSetup() }
    override fun setArtistSort(sort: ArtistSort) { model.setArtistSort(sort) }
    override fun setAlbumSort(sort: AlbumSort) { model.setAlbumSort(sort) }
    override fun setSongSort(sort: SongSort) { model.setSongSort(sort) }
    override fun connectPlayback() { model.connectPlayback() }
    override fun albumsAsGrid(grid: Boolean) { model.setAlbumsAsGrid(grid) }
    override fun setSearchQuery(query: String) { model.setSearchQuery(query) }
    override fun playTrack(id: Long, albumId: Long?) { model.playTrack(id, albumId) }
    override fun playArtistTrack(artistId: Long, songId: Long) { model.playArtistTrack(artistId, songId) }
    override fun playLikedTrack(songId: Long) { model.playLikedTrack(songId) }
    override fun playAlbum(id: Long, shuffle: Boolean) { model.playAlbum(id, shuffle) }
    override fun playArtist(id: Long, shuffle: Boolean) { model.playArtist(id, shuffle) }
    override fun shuffleAll() { model.shuffleAll() }
    override fun setLiked(id: Long, liked: Boolean) { model.setLiked(id, liked) }
    override fun togglePlaying() { model.togglePlaying() }
    override fun seekTo(positionMs: Long) { model.seekTo(positionMs) }
    override fun previous() { model.previous() }
    override fun next() { model.next() }
    override fun toggleShuffle() { model.toggleShuffle() }
    override fun cycleRepeat() { model.cycleRepeat() }
    override fun playQueueIndex(canonicalIndex: Int) { model.playQueueIndex(canonicalIndex) }
    override fun moveQueue(from: Int, to: Int) { model.moveQueue(from, to) }
    override fun enqueue(id: Long, next: Boolean) { model.enqueue(id, next) }
    override fun clearUpNext() { model.clearUpNext() }
}

/** A row tap (or its menu Play action) starts at the song in exactly the displayed collection. */
internal sealed interface MusicTrackContext {
    data object AllSongs : MusicTrackContext
    data class Album(val id: Long) : MusicTrackContext
    data class Artist(val id: Long) : MusicTrackContext
    data object Liked : MusicTrackContext
}
internal data class MusicTrackMenuRequest(val id: Long, val context: MusicTrackContext)

internal fun MusicActions.playInContext(id: Long, context: MusicTrackContext) {
    when (context) {
        MusicTrackContext.AllSongs -> playTrack(id)
        is MusicTrackContext.Album -> playTrack(id, context.id)
        is MusicTrackContext.Artist -> playArtistTrack(context.id, id)
        MusicTrackContext.Liked -> playLikedTrack(id)
    }
}
