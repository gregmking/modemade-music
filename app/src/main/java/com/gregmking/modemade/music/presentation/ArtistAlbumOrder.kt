package com.gregmking.modemade.music.presentation

/** Refrain's dedicated artist-discography controls, shared by both skins. */
enum class ArtistAlbumOrder { Newest, Oldest, Title }

/** Unknown release dates always come last, regardless of direction. */
fun List<MusicAlbumUi>.orderedArtistAlbums(order: ArtistAlbumOrder): List<MusicAlbumUi> = when (order) {
    ArtistAlbumOrder.Newest -> sortedWith(compareBy<MusicAlbumUi>({ it.year == null }, { -(it.year ?: 0) }, { it.sortTitle }, { it.id }))
    ArtistAlbumOrder.Oldest -> sortedWith(compareBy<MusicAlbumUi>({ it.year == null }, { it.year ?: 0 }, { it.sortTitle }, { it.id }))
    ArtistAlbumOrder.Title -> sortedWith(compareBy<MusicAlbumUi>({ it.sortTitle }, { it.id }))
}
