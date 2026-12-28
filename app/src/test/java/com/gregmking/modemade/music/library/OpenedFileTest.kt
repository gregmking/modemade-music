package com.gregmking.modemade.music.library

import android.net.Uri
import android.database.MatrixCursor
import android.provider.MediaStore
import com.gregmking.modemade.music.playback.ExternalAudioAccess
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenedFileTest {
    @Test fun indexedMatchRequiresFullVolumeSpecificUriNotJustNumber() {
        val primary = "content://media/external_primary/audio/media/123"
        assertTrue(FileOpener.matchesIndexedUri(primary, Uri.parse(primary)))
        assertFalse(FileOpener.matchesIndexedUri(primary, Uri.parse("content://media/1234-5678/audio/media/123")))
        assertFalse(FileOpener.matchesIndexedUri(primary, Uri.parse("content://media/external_primary/audio/media/124")))
        assertFalse(FileOpener.matchesIndexedUri(primary, Uri.parse("content://com.android.providers.media.documents/document/audio%3A123")))
    }
    @Test fun mergedAliasUsesAuthoritativeVolumeAndRejectsMissingOrAmbiguousRows() {
        val alias = Uri.parse("content://media/external/audio/media/123")
        fun rows(vararg values: Pair<Long,String>) = MatrixCursor(arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.VOLUME_NAME)).apply {
            values.forEach { addRow(arrayOf<Any>(it.first, it.second)) }
        }
        val primary = FileOpener.canonicalAudioUri(alias) { rows(123L to "external_primary") }!!
        val sd = FileOpener.canonicalAudioUri(alias) { rows(123L to "1234-5678") }!!
        assertEquals("content://media/external_primary/audio/media/123", primary.toString())
        assertEquals("content://media/1234-5678/audio/media/123", sd.toString())
        assertFalse(FileOpener.matchesIndexedUri(primary.toString(), sd))
        assertNull(FileOpener.canonicalAudioUri(alias) { rows(123L to "external_primary", 123L to "1234-5678") })
        assertNull(FileOpener.canonicalAudioUri(alias) { rows(124L to "external_primary") })
        assertNull(FileOpener.canonicalAudioUri(alias) { rows() })
        assertNull(FileOpener.canonicalAudioUri(alias) { null })
        assertEquals(sd, FileOpener.canonicalAudioUri(sd) { error("concrete volume must not be guessed") })
    }

    @Test fun grantAllowsUnindexedTransientButNotIndexedGuessing() {
        assertTrue(FileOpener.allowOpenedFile(false, true))
        assertFalse(FileOpener.allowOpenedFile(false, false))
        assertTrue(FileOpener.allowOpenedFile(true, false))
    }

    @Test fun sharedInputIsContentOnlyAndMustBeAudio() {
        assertTrue(ExternalAudioAccess.isContentUri(Uri.parse("content://files/document/song")))
        assertFalse(ExternalAudioAccess.isContentUri(Uri.parse("file:///sdcard/song.flac")))
        assertFalse(ExternalAudioAccess.isContentUri(Uri.parse("https://example.org/song.mp3")))
        assertEquals("audio/flac", ExternalAudioAccess.acceptedMime("audio/flac", null))
        assertEquals("audio/mpeg", ExternalAudioAccess.acceptedMime("application/octet-stream", "audio/mpeg"))
        assertNull(ExternalAudioAccess.acceptedMime("image/png", "audio/mpeg"))
        assertNull(ExternalAudioAccess.acceptedMime(null, null))
    }
}
