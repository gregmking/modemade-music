package com.gregmking.modemade.music.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.library.model.M3u
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What an import made: the playlist, and how many of the file's songs were found. [playlistId]
 * is Liked songs' own id when the songs were liked instead, and null when none were found and
 * nothing was made.
 */
data class ImportResult(val playlistId: Long?, val name: String, val matched: Int, val total: Int)

/**
 * Turns an .m3u / .m3u8 file the user picked into a playlist of the songs found in the library,
 * and saves a playlist as an .m3u8 file. A file named after Liked songs, as exporting that list
 * makes, adds to the likes rather than making a second list of the same name.
 */
@Singleton
class PlaylistImporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: MusicDatabase,
    private val userData: UserDataRepository,
) {
    /** Null if the file couldn't be read, isn't text, or listed no songs. */
    suspend fun import(uri: Uri): ImportResult? = withContext(Dispatchers.IO) {
        // Any file can be picked (playlists rarely carry a reliable type), so a large video or
        // archive must not be read whole.
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { readAtMost(it, MAX_BYTES) } }
            .getOrElse { if (it is kotlin.coroutines.cancellation.CancellationException) throw it else null } ?: return@withContext null
        val text = decode(bytes) ?: return@withContext null
        val entries = try { M3u.entries(text) } catch (_: IOException) { return@withContext null }
        if (entries.isEmpty()) return@withContext null
        val ids = M3u.match(entries, db.songs().getAll()).filterNotNull()
        val fileName = importName(displayName(uri), context.getString(R.string.imported_playlist))
        val likedName = context.getString(R.string.liked_songs)
        val liked = isLikedSongs(fileName, likedName)
        val name = if (liked) likedName else fileName
        val id = when {
            ids.isEmpty() -> null
            liked -> { userData.addLikes(ids); SmartList.Liked.id }
            else -> userData.createPlaylist(name, ids)
        }
        ImportResult(id, name, ids.size, entries.size)
    }

    /** Writes [songs] as an .m3u8 to the file the user created at [uri]; false if it couldn't. */
    suspend fun export(uri: Uri, songs: List<SongEntity>): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = encodeExport(songs)
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(encoded) } != null
        }.getOrElse { if (it is kotlin.coroutines.cancellation.CancellationException) throw it else false }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    internal companion object {
        internal fun importName(displayName: String?, fallback: String): String =
            displayName?.takeIf { it.length <= 512 }?.substringBeforeLast('.')?.replace(PLAYLIST_EXTENSION, "")?.trim()
                ?.takeIf { it.isNotBlank() && it.length <= 200 } ?: fallback

        /** Left over when the app that saved the file added its own extension: "Mix.m3u8.m3u". */
        private val PLAYLIST_EXTENSION = Regex("""\.m3u8?$""", RegexOption.IGNORE_CASE)

        /** Whether a file's [name] is [likedName], allowing the " (1)" Android adds to a second copy. */
        internal fun isLikedSongs(name: String, likedName: String): Boolean =
            name.replace(COPY_NUMBER, "").trim().equals(likedName, ignoreCase = true)

        // Two digits at most, so a list named for a year, "Liked songs (2024)", stays a playlist.
        private val COPY_NUMBER = Regex("""\s*\([1-9]\d?\)$""")

        /** Far more than any real playlist: 5 MiB is around 50,000 entries. */
        const val MAX_BYTES = 5 * 1024 * 1024

        internal fun encodeExport(songs: List<SongEntity>, max: Int = MAX_BYTES): ByteArray {
            val bytes = ByteArrayOutputStream()
            val bounded = object : OutputStream() {
                override fun write(b: Int) {
                    if (bytes.size() >= max) throw IOException("Playlist exceeds size limit")
                    bytes.write(b)
                }
                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (len > max - bytes.size()) throw IOException("Playlist exceeds size limit")
                    bytes.write(b, off, len)
                }
            }
            bounded.writer(Charsets.UTF_8).use { M3u.writeTo(it, songs) { song -> M3u.volumeRoot(song.uri) } }
            return bytes.toByteArray()
        }

        /** The stream's bytes, or null if there are more than [max]. */
        fun readAtMost(input: InputStream, max: Int): ByteArray? {
            val bytes = input.readNBytes(max + 1)
            return if (bytes.size > max) null else bytes
        }

        /**
         * The file as text: UTF-16 when it starts with that byte-order mark, else UTF-8, else
         * Latin-1 (older .m3u files, which show up as broken UTF-8). Null for a binary file,
         * which a NUL byte gives away.
         */
        fun decode(bytes: ByteArray): String? {
            val utf16 = bytes.size >= 2 &&
                ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) || (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
            if (utf16) return bytes.toString(Charsets.UTF_16)
            if (bytes.any { it == 0.toByte() }) return null
            val utf8 = bytes.toString(Charsets.UTF_8)
            return if ('\uFFFD' in utf8) bytes.toString(Charsets.ISO_8859_1) else utf8
        }
    }
}
