package com.gregmking.modemade.music.ui

import com.gregmking.modemade.music.library.model.*
import com.gregmking.modemade.music.presentation.MusicAlbumUi
import com.gregmking.modemade.music.presentation.MusicTrackUi
import java.util.Locale

internal fun scrollInitial(key:String):String =
    key.firstOrNull()?.takeIf { it.isLetter() }?.toString()?.uppercase(Locale.ROOT) ?: "#"
internal fun artistScrollSection(name:String,sort:ArtistSort):String =
    if(sort==ArtistSort.Name) scrollInitial(TagNormalizer.sortKey(name)) else ""
internal fun albumScrollSection(album:MusicAlbumUi,sort:AlbumSort):String = when(sort) {
    AlbumSort.Title -> scrollInitial(album.sortTitle)
    AlbumSort.Artist -> scrollInitial(TagNormalizer.sortKey(album.artist))
    AlbumSort.Year -> album.year?.toString() ?: "#"
    AlbumSort.DateAdded -> ""
}
internal fun songScrollSection(track:MusicTrackUi,sort:SongSort):String = when(sort) {
    SongSort.Title -> scrollInitial(TagNormalizer.sortKey(track.title))
    SongSort.Artist -> scrollInitial(TagNormalizer.sortKey(track.artist))
    SongSort.Album -> scrollInitial(TagNormalizer.sortKey(track.album))
    SongSort.DateAdded -> ""
}
