package com.gregmking.modemade.music.ui
import com.gregmking.modemade.music.library.model.*
import com.gregmking.modemade.music.presentation.MusicAlbumUi
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicFastScrollTest {
    @Test fun reflectsActiveSortInsteadOfDisplayInitial() {
        val album=MusicAlbumUi(1L,"The Echo","Ártist",2L,1,120000L,null,null,year=1987,sortTitle="echo")
        assertEquals("E",albumScrollSection(album,AlbumSort.Title))
        assertEquals("A",albumScrollSection(album,AlbumSort.Artist))
        assertEquals("1987",albumScrollSection(album,AlbumSort.Year))
        assertEquals("#",albumScrollSection(album.copy(year=null),AlbumSort.Year))
        assertEquals("",albumScrollSection(album,AlbumSort.DateAdded))
        assertEquals("E",artistScrollSection("The Écho",ArtistSort.Name))
        assertEquals("",artistScrollSection("The Écho",ArtistSort.MostSongs))
    }
}
