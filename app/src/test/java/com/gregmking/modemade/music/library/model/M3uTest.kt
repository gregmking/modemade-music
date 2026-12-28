package com.gregmking.modemade.music.library.model

import com.gregmking.modemade.music.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class M3uTest {
    private fun song(id: Long, path: String, file: String, volume: String = "external_primary") = SongEntity(
        id = id, uri = "content://media/$volume/audio/media/$id", folderKey = "", relativePath = path,
        fileName = file, dateModified = 0, dateAdded = 0,
        size = 0, mime = null, title = file, sortTitle = file, artist = "", album = "", albumArtistTag = null,
        trackNo = null, discNo = null, year = null, durationMs = 0,
    )

    private val library = listOf(
        song(1, "Music/Band/First/", "01 - Intro.flac"),
        song(2, "Music/Band/Second/", "01 - Intro.flac"),
        song(3, "Music/Other Band/Album/", "Song Name.mp3"),
    )

    @Test
    fun write_isReadBackAsTheSameSongs() {
        val text = M3u.write(library)
        assertEquals(
            "#EXTM3U\n#EXTINF:0,01 - Intro.flac\n/storage/emulated/0/Music/Band/First/01 - Intro.flac\n",
            text.lineSequence().take(3).joinToString("\n", postfix = "\n"),
        )
        assertEquals(listOf(1L, 2L, 3L), M3u.match(M3u.entries(text), library))
    }

    @Test
    fun write_songOnAMemoryCard_usesItsMountPoint() {
        val text = M3u.write(library.take(1)) { M3u.volumeRoot("content://media/1a2b-3c4d/audio/media/1") }
        assertEquals("/storage/1A2B-3C4D/Music/Band/First/01 - Intro.flac", M3u.entries(text).single())
        assertEquals(M3u.PRIMARY_ROOT, M3u.volumeRoot("content://media/external_primary/audio/media/1"))
    }

    @Test
    fun writeAndMatch_identicalPathsOnDifferentVolumes_roundTripWithoutDependingOnLibraryOrder() {
        val primary = song(10, "Music/Band/", "Song Name.mp3")
        val card = song(11, "Music/Band/", "Song Name.mp3", volume = "1a2b-3c4d")
        val text = M3u.write(listOf(card, primary)) { M3u.volumeRoot(it.uri) }
        val entries = M3u.entries(text)
        assertEquals(
            listOf("/storage/1A2B-3C4D/Music/Band/Song Name.mp3", "/storage/emulated/0/Music/Band/Song Name.mp3"),
            entries,
        )
        assertEquals(listOf(11L, 10L), M3u.match(entries, listOf(primary, card)))
        assertEquals(listOf(11L, 10L), M3u.match(entries, listOf(card, primary)))
        assertEquals(
            listOf(11L),
            M3u.match(listOf("file:///storage/1a2b-3c4d/music/band/SONG%20NAME.mp3"), listOf(primary, card)),
        )
    }

    @Test
    fun match_portablePathsWithEquallyGoodSuffixes_areUnresolved() {
        val primary = song(10, "Music/Band/", "Song.mp3")
        val card = song(11, "Music/Band/", "Song.mp3", volume = "1a2b-3c4d")
        val entries = listOf("Song.mp3", "Band/Song.mp3", "/storage/DEAD-BEEF/Music/Band/Song.mp3")
        assertEquals(listOf(null, null, null), M3u.match(entries, listOf(primary, card)))
        assertEquals(listOf(null, null, null), M3u.match(entries, listOf(card, primary)))
    }

    @Test
    fun match_movedStorageOrComputer_preservesUniqueBestSuffix() {
        val first = song(10, "Music/Band/First/", "Song.mp3", volume = "1a2b-3c4d")
        val second = song(11, "Music/Band/Second/", "Song.mp3")
        val entries = listOf("/storage/DEAD-BEEF/Music/Band/First/Song.mp3", "C:/Music/Band/Second/Song.mp3")
        assertEquals(listOf(10L, 11L), M3u.match(entries, listOf(second, first)))
        assertEquals(listOf(10L), M3u.match(listOf("Some/Other/Folder/Song.mp3"), listOf(first)))
    }

    @Test
    fun match_caseSensitiveFullPath_precedesInsensitiveMatch() {
        val upper = song(10, "Music/", "TRACK.mp3")
        val lower = song(11, "Music/", "track.mp3")
        val entries = listOf("/storage/emulated/0/Music/track.mp3", "/storage/emulated/0/music/Track.mp3")
        assertEquals(listOf(11L, null), M3u.match(entries, listOf(upper, lower)))
    }

    @Test
    fun entries_skipCommentsAndBlankLines() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:123,Band - Intro\nBand/First/01 - Intro.flac\n\n  \r\nOther.mp3\n"
        assertEquals(listOf("Band/First/01 - Intro.flac", "Other.mp3"), M3u.entries(text))
    }

    @Test
    fun match_absoluteAndroidPath() {
        assertEquals(listOf(3L), M3u.match(listOf("/storage/emulated/0/Music/Other Band/Album/Song Name.mp3"), library))
    }

    @Test
    fun match_windowsRelativePath_pickingTheRightAlbum() {
        assertEquals(listOf(2L), M3u.match(listOf("..\\Band\\Second\\01 - Intro.flac"), library))
    }

    @Test
    fun match_fileUrl_isDecoded_andCaseIgnored() {
        assertEquals(listOf(3L), M3u.match(listOf("file:///C:/music/other%20band/album/SONG%20NAME.mp3"), library))
    }

    @Test
    fun match_missingAndStreams_areNull() {
        assertEquals(listOf(null, null), M3u.match(listOf("Nope.mp3", "https://radio.example/stream.mp3"), library))
    }

    @Test
    fun match_fileUrl_preservesNonBmpEmojiAndLiteralPercentSequences() {
        val tricky = listOf(
            song(10, "Music/", "🎵 Track.mp3"),
            song(11, "Music/", "100%-5 Mix.mp3"),
            song(12, "Music/", "A%+1.mp3"),
        )
        assertEquals(
            listOf(10L, 11L, 12L),
            M3u.match(
                listOf(
                    "file:///storage/emulated/0/Music/🎵%20Track.mp3",
                    "file:///storage/emulated/0/Music/100%-5%20Mix.mp3",
                    "file:///storage/emulated/0/Music/A%+1.mp3",
                ),
                tricky,
            ),
        )
    }

    @Test fun boundsEntriesWithoutDroppingDuplicatesAndRejectsLongLines() {
        assertEquals(listOf("a", "a"), M3u.entries("#comment\na\na", 2, 8))
        org.junit.Assert.assertTrue(runCatching { M3u.entries("a\na\na", 2, 8) }.isFailure)
        org.junit.Assert.assertTrue(runCatching { M3u.entries("long", 2, 3) }.isFailure)
        val out = StringBuilder()
        M3u.writeTo(out, library.take(2), { M3u.PRIMARY_ROOT }, 2, 200)
        assertEquals(2, M3u.entries(out.toString(), 2, 200).size)
        org.junit.Assert.assertTrue(runCatching { M3u.writeTo(StringBuilder(), library, { M3u.PRIMARY_ROOT }, 2, 200) }.isFailure)
        org.junit.Assert.assertTrue(runCatching { M3u.writeTo(StringBuilder(), library.take(1), { M3u.PRIMARY_ROOT }, 2, 10) }.isFailure)
    }
}
