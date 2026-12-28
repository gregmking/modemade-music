// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: app/src/test/java/com/gregmking/refrain/playback/VoiceMatchTest.kt
package com.gregmking.modemade.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceMatchTest {
    private fun spoken(s: String) = VoiceMatch.key(s)

    @Test fun `names starting with a digit match`() {
        assertTrue(VoiceMatch.matches("10,000 Days", spoken("10,000 days")))
        assertTrue(VoiceMatch.matches("Summer of '69", spoken("summer of 69")))
    }

    @Test fun `case, accents, punctuation and a leading article don't count`() {
        assertTrue(VoiceMatch.matches("The Beatles", spoken("beatles")))
        assertTrue(VoiceMatch.matches("Ólafur Arnalds", spoken("olafur arnalds")))
        assertTrue(VoiceMatch.matches("Archspire (Live)", spoken("archspire")))
    }

    @Test fun `a word that only starts the same doesn't match`() {
        assertFalse(VoiceMatch.matches("Archspires", spoken("archspire")))
    }
}
