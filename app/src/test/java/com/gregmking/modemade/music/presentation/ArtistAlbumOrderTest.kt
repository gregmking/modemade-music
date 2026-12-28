package com.gregmking.modemade.music.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistAlbumOrderTest {
    private fun album(id: Long, title: String, year: Int?, sortTitle: String) =
        MusicAlbumUi(id, title, "Album artist", 1, 1, 60_000, null, null, year = year, sortTitle = sortTitle)

    @Test fun unknownYearsAlwaysLastAndYearTiesUseNormalizedTitle() {
        val albums = listOf(
            album(1, "The Zed", 2020, "zed"),
            album(2, "Undated", null, "undated"),
            album(3, "The Alpha", 2020, "alpha"),
            album(4, "Early", 1990, "early"),
        )
        assertEquals(listOf(3L,1L,4L,2L), albums.orderedArtistAlbums(ArtistAlbumOrder.Newest).map { it.id })
        assertEquals(listOf(4L,3L,1L,2L), albums.orderedArtistAlbums(ArtistAlbumOrder.Oldest).map { it.id })
        assertEquals(listOf(3L,4L,2L,1L), albums.orderedArtistAlbums(ArtistAlbumOrder.Title).map { it.id })
    }
}
