package com.gregmking.modemade.music.library

import android.net.Uri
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
