package com.gregmking.modemade.music.library.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongKeysTest {
    @Test fun distinguishesPhysicalVolumesAndKeepsLegacyRelativePath() {
        val root = "Music/Example/"
        val name = "Track.flac"
        val legacy = SongKeys.path(root, name)
        val primary = SongKeys.path(root, name, "content://media/external_primary/audio/media/1")
        val sd = SongKeys.path(root, name, "content://media/ABCD-1234/audio/media/2")
        assertNotEquals(primary, sd)
        assertEquals("external_primary", SongKeys.volumeOf(primary))
        assertEquals("abcd-1234", SongKeys.volumeOf(sd))
        assertEquals(legacy, SongKeys.unqualified(primary))
        assertEquals(legacy, SongKeys.unqualified(sd))
        assertEquals(legacy, SongKeys.path(root, name, "content://media/external/audio/media/1"))
        assertNull(SongKeys.volumeOf(legacy))
        assertNull(SongKeys.volume("content://example/ABCD-1234/audio/media/1"))
    }
}
