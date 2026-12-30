package com.gregmking.modemade.music.lyrics

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.library.model.TagNormalizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class LyricsRepositoryTest {
    private val song = LyricsRequest(null, "Lanternlight", "Juniper Vale", "Paper Lanterns", 180_000L)

    private fun candidate(
        title: String = song.title,
        artist: String = song.artist,
        album: String = song.album.orEmpty(),
        duration: Double = 180.0,
        synced: String? = null,
        plain: String? = null,
        instrumental: Boolean = false,
    ) = JSONObject()
        .put("trackName", title)
        .put("artistName", artist)
        .put("albumName", album)
        .put("duration", duration)
        .put("syncedLyrics", synced ?: JSONObject.NULL)
        .put("plainLyrics", plain ?: JSONObject.NULL)
        .put("instrumental", instrumental)

    private fun pick(vararg candidates: JSONObject, request: LyricsRequest = song) =
        LyricsRepository.pickSearchResult(JSONArray().apply { candidates.forEach { put(it) } }, request)

    @Test fun pickSearchResultSkipsBlankSyncedLyricsForRealSyncedCandidate() {
        val picked = pick(
            candidate(synced = "   ", plain = "plain only"),
            candidate(duration = 181.0, synced = "[00:05.00]real synced", plain = "real synced"),
        )
        assertEquals("[00:05.00]real synced", picked.synced)
    }

    @Test fun pickSearchResultFallsBackToPlainWhenNoCandidateHasSyncedLyrics() {
        val picked = pick(candidate(synced = "", plain = "just words"))
        assertNull(picked.synced)
        assertEquals("just words", picked.plain)
    }

    @Test fun pickSearchResultRejectsWrongTrackOrArtistBeforePreferringSyncedLyrics() {
        val picked = pick(
            candidate(title = "Lanternlight (Live)", synced = "[00:01.00]wrong version"),
            candidate(title = "Lanternlight Again", synced = "[00:01.00]wrong track"),
            candidate(artist = "Juniper Vale Tribute", synced = "[00:01.00]wrong artist"),
            candidate(plain = "correct plain"),
        )
        assertEquals(LyricsRepository.Entry(null, "correct plain", false), picked)
    }

    @Test fun pickSearchResultAcceptsNormalizedIdentityOnAlternateAlbum() {
        val request = song.copy(title = "  Lantérnlight  ", artist = "JUNIPER   VALE")
        val picked = pick(
            candidate(title = "Lante\u0301rnlight", artist = "Juniper Vale", album = "A compilation", synced = "[00:01.00]right"),
            request = request,
        )
        assertEquals("[00:01.00]right", picked.synced)
    }

    @Test fun pickSearchResultRejectsMissingIdentityWrongDurationAndNearMatches() {
        val picked = pick(
            candidate(title = "", synced = "[00:01.00]no title"),
            candidate(synced = "[00:01.00]no artist").apply { remove("artistName") },
            candidate(title = "The Lanternlight", plain = "wrong article"),
            candidate(artist = "Juniper Vale Jr.", plain = "wrong artist"),
            candidate(duration = 183.1, plain = "wrong duration"),
            candidate(title = "Lantérnlight", plain = "different spelling"),
            candidate(title = "Lanternlight (Instrumental)", instrumental = true),
        )
        assertEquals(LyricsRepository.Entry(null, null, false), picked)
    }

    @Test fun pickSearchResultPrefersMatchingAlbumThenCloserDurationAmongSyncedMatches() {
        val picked = pick(
            candidate(album = "A compilation", synced = "[00:01.00]alternate"),
            candidate(duration = 181.0, synced = "[00:01.00]album less close"),
            candidate(duration = 180.1, synced = "[00:01.00]album closest"),
        )
        assertEquals("[00:01.00]album closest", picked.synced)
    }

    @Test fun pickSearchResultSkipsEmptyEntries() {
        val picked = pick(candidate(), candidate(album = "A compilation", plain = "available"))
        assertEquals("available", picked.plain)
    }

    @Test fun oldUnverifiableCacheIsIgnoredButCurrentCacheStillWorksWithLookupsOff() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.filesDir, "lyrics")
        cacheDir.deleteRecursively()
        cacheDir.mkdirs()
        // Recreate the existing legacy filename and entry exactly, with no matching provenance.
        val id = "juniper vale\u0001lanternlight\u0001paper lanterns\u0001180"
        val key = MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val file = File(cacheDir, "$key.json")
        val cached = JSONObject()
            .put("synced", "[00:01.00]cached")
            .put("plain", "")
            .put("instrumental", false)
            .put("at", System.currentTimeMillis())
        try {
            file.writeText(cached.toString())
            val repo = LyricsRepository(context)
            assertEquals(LyricsResult.LookupOff, repo.load(song, lookUpOnline = false))

            file.writeText(cached.put("matchVersion", 1).toString())
            val result = repo.load(song, lookUpOnline = false)
            assertTrue(result is LyricsResult.Found && result.lyrics is Lyrics.Synced)
            assertEquals(LyricsSource.Cached, (result as LyricsResult.Found).source)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test fun canLookUpOnlineRejectsMissingOrUnknownArtistAndBlankTitle() {
        assertFalse(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "Voice Memo 001", TagNormalizer.UNKNOWN_ARTIST, null, 60_000L),
            ),
        )
        assertFalse(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "Voice Memo 001", "   ", null, 60_000L),
            ),
        )
        assertFalse(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "   ", "Juniper Vale", null, 60_000L),
            ),
        )
        assertTrue(
            LyricsRepository.canLookUpOnline(
                LyricsRequest(null, "Lanternlight", "Juniper Vale", "Paper Lanterns", 200_000L),
            ),
        )
    }

    @Test fun loadSkipsNetworkAndCacheWhenArtistIsUnknown() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.filesDir, "lyrics")
        cacheDir.deleteRecursively()
        val repo = LyricsRepository(context)
        val req = LyricsRequest(
            uri = null,
            title = "Private Recording",
            artist = TagNormalizer.UNKNOWN_ARTIST,
            album = null,
            durationMs = 90_000L,
        )
        assertEquals(LyricsResult.Untagged, repo.load(req, lookUpOnline = true))
        assertEquals(LyricsResult.Untagged, repo.load(req, lookUpOnline = false))
        assertTrue(cacheDir.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancellingALookupFreesTheCallerAndClosesTheSocket() = runBlocking<Unit> {
        // A server that takes the request and never answers.
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val asked = CompletableDeferred<Unit>()
            val closed = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    input.read()
                    asked.complete(Unit)
                    // Ends, or fails, only once the other side has closed.
                    runCatching { while (input.read() >= 0) Unit }
                }
            }
            val url = URL("http://${server.inetAddress.hostAddress}:${server.localPort}/")
            val lookup = launch {
                (url.openConnection() as HttpURLConnection).request {
                    readTimeout = 60_000
                    responseCode
                }
            }
            withTimeout(10_000) {
                asked.await()
                lookup.cancelAndJoin()
                closed.await()
            }
        }
    }

    /** Real lookup rules, with the file's lyrics, the connection and LRCLIB's answers stood in for. */
    private class StubbedRepository(context: Context) : LyricsRepository(context) {
        var connected = true
        var answer: (String) -> String? = { null }
        val asked = mutableListOf<String>()
        override fun isOnline() = connected
        override fun embedded(uri: Uri): Lyrics = Lyrics.Plain(listOf("synthetic line"))
        override suspend fun get(path: String): String? { asked += path; return answer(path) }
    }

    private fun stubbed(test: suspend (StubbedRepository) -> Unit) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.filesDir, "lyrics")
        cacheDir.deleteRecursively()
        try { test(StubbedRepository(context)) } finally { cacheDir.deleteRecursively() }
    }

    @Test fun plainFileLyricsAreGivenButAMissedLookupIsStillReported() = stubbed { repo ->
        val tagged = song.copy(uri = Uri.parse("content://test/1"))
        val given = mutableListOf<LyricsResult.Found>()
        repo.connected = false
        assertEquals(LyricsResult.Offline, repo.load(tagged, lookUpOnline = true) { given += it })
        repo.connected = true
        repo.answer = { throw IOException("synthetic outage") }
        assertEquals(LyricsResult.Failed, repo.load(tagged, lookUpOnline = true) { given += it })
        assertEquals(listOf(LyricsSource.Embedded, LyricsSource.Embedded), given.map { it.source })

        repo.answer = { """{"syncedLyrics":"[00:01.00]synthetic cue"}""" }
        val found = repo.load(tagged, lookUpOnline = true) as LyricsResult.Found
        assertTrue(found.lyrics is Lyrics.Synced)
    }

    @Test fun lengthsLrclibRefusesGoStraightToSearch() = stubbed { repo ->
        repo.answer = { "[]" }
        for (length in listOf(0L, 4_500_000L)) {
            repo.asked.clear()
            assertEquals(LyricsResult.NotFound, repo.load(song.copy(durationMs = length), lookUpOnline = true))
            assertEquals(1, repo.asked.size)
            assertTrue(repo.asked.single().startsWith("/api/search?"))
        }
    }
}
