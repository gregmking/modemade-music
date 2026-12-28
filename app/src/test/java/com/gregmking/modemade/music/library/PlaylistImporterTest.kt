package com.gregmking.modemade.music.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class PlaylistImporterTest {
    private val decode = PlaylistImporter::decode

    @Test fun `reads UTF-8, and Latin-1 when it isn't valid UTF-8`() {
        assertEquals("Été.flac", decode("Été.flac".toByteArray(Charsets.UTF_8)))
        assertEquals("Été.flac", decode("Été.flac".toByteArray(Charsets.ISO_8859_1)))
    }

    @Test fun `reads UTF-16 with a byte-order mark`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "a.mp3".toByteArray(Charsets.UTF_16LE)
        assertEquals("a.mp3", decode(bytes))
    }

    @Test fun `refuses a binary file`() {
        assertNull(decode(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00)))
    }

    @Test fun `refuses a file over the limit without reading it all`() {
        assertNull(PlaylistImporter.readAtMost(ByteArrayInputStream(ByteArray(11)), 10))
        assertNotNull(PlaylistImporter.readAtMost(ByteArrayInputStream(ByteArray(10)), 10))
    }

    @Test fun boundedUtf8ExportAllowsExactBytesAndRejectsOneByteLess() {
        val song = com.gregmking.modemade.music.library.db.SongEntity(
            1, "content://media/external_primary/audio/media/1", "Music", "Music/", "歌曲.flac",
            0, size=1, mime="audio/flac", title="Écoute", sortTitle="ecoute", artist="示例",
            album="Album", albumArtistTag=null, trackNo=null, discNo=null, year=null, durationMs=60_000)
        val expected = com.gregmking.modemade.music.library.model.M3u.write(listOf(song)) { com.gregmking.modemade.music.library.model.M3u.volumeRoot(it.uri) }.toByteArray()
        org.junit.Assert.assertArrayEquals(expected, PlaylistImporter.encodeExport(listOf(song), expected.size))
        org.junit.Assert.assertTrue(runCatching { PlaylistImporter.encodeExport(listOf(song), expected.size - 1) }.isFailure)
    }

    @Test fun oversizedSafDisplayNameUsesSafePortableFallback() {
        assertEquals("音楽 Écoute", PlaylistImporter.importName("音楽 Écoute.m3u8", "Imported"))
        assertEquals("x".repeat(200), PlaylistImporter.importName("x".repeat(200) + ".m3u8", "Imported"))
        assertEquals("Imported", PlaylistImporter.importName("x".repeat(201) + ".m3u", "Imported"))
    }
}
