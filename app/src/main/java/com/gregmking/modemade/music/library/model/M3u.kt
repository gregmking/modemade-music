package com.gregmking.modemade.music.library.model

import com.gregmking.modemade.music.library.db.SongEntity
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

/**
 * Reads .m3u / .m3u8 playlists made anywhere: by another phone app (absolute
 * /storage/emulated/0/... paths), on a computer (relative or Windows paths), or as file: URLs.
 * Prefer the full on-device path, including its storage volume. For portable paths, match by
 * file name and longest shared folder suffix, leaving equally good matches unresolved.
 */
object M3u {
    /** The song entries, in order: everything but blank lines and #comments (#EXTM3U, #EXTINF). */
    internal const val MAX_ENTRIES = 50_000
    internal const val MAX_LINE_CHARS = 16_384

    fun entries(text: String): List<String> = entries(text, MAX_ENTRIES, MAX_LINE_CHARS)

    internal fun entries(text: String, maxEntries: Int, maxLineChars: Int): List<String> = buildList {
        for (raw in text.lineSequence()) {
            if (raw.length > maxLineChars) throw IOException("Playlist line exceeds limit")
            val line = raw.removePrefix("\uFEFF").trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (size >= maxEntries) throw IOException("Playlist entry count exceeds limit")
            add(line)
        }
    }

    /** Each entry's song id, or null for a missing or ambiguous match. */
    fun match(entries: List<String>, songs: List<SongEntity>): List<Long?> {
        val byName = songs.groupBy { it.fileName.lowercase(Locale.ROOT) }
        return entries.map { entry ->
            if (entry.contains("://") && !entry.startsWith("file:", ignoreCase = true)) return@map null // a stream URL
            val path = if (entry.startsWith("file:", ignoreCase = true)) percentDecode(entry.substring(5)) else entry
            val parts = segments(path)
            val folded = parts.folded()
            val candidates = byName[folded.lastOrNull() ?: return@map null].orEmpty()
            when (candidates.size) {
                0 -> null
                1 -> candidates[0].id
                else -> matchPath(path, parts, folded, candidates)
            }
        }
    }

    private fun matchPath(
        path: String, parts: List<String>, folded: List<String>, candidates: List<SongEntity>,
    ): Long? {
        // Export writes absolute paths, including the mount point. Prefer an exact path before
        // considering portable suffixes; try a case-insensitive match for other players' files.
        if (path.startsWith('/')) {
            val paths = candidates.map { it to segments(mountedPath(it, volumeRoot(it.uri))) }
            val exact = paths.filter { (_, full) -> full == parts }
            if (exact.isNotEmpty()) return exact.singleOrNull()?.first?.id
            val insensitive = paths.filter { (_, full) -> full.folded() == folded }
            if (insensitive.isNotEmpty()) return insensitive.singleOrNull()?.first?.id
        }

        // A playlist may have travelled from another phone or computer, or a card may have
        // moved. Match only against relative folders and accept a unique best suffix.
        var best: SongEntity? = null
        var bestScore = 0
        for (song in candidates) {
            val score = sharedTail(folded, segments(relativeFilePath(song)).folded())
            if (score > bestScore) {
                best = song
                bestScore = score
            } else if (score == bestScore) {
                best = null
            }
        }
        return best?.id
    }

    /**
     * An .m3u8 file of [songs], in order, that other players can read: each song's length,
     * artist and title, then its full path on the phone. Paths are absolute because the file
     * can be saved anywhere; [volumeRoot] turns a song's storage volume into the folder it's
     * mounted at.
     */
    fun write(songs: List<SongEntity>, volumeRoot: (SongEntity) -> String = { PRIMARY_ROOT }): String = buildString {
        writeTo(this, songs, volumeRoot)
    }

    fun writeTo(out: Appendable, songs: List<SongEntity>, volumeRoot: (SongEntity) -> String = { PRIMARY_ROOT }) =
        writeTo(out, songs, volumeRoot, MAX_ENTRIES, MAX_LINE_CHARS)

    internal fun writeTo(out: Appendable, songs: List<SongEntity>, volumeRoot: (SongEntity) -> String,
        maxEntries: Int, maxLineChars: Int) = with(out) {
        if (songs.size > maxEntries) throw IOException("Playlist entry count exceeds limit")
        append("#EXTM3U\n")
        for (s in songs) {
            val info = (if (s.artist.isBlank()) s.title else "${s.artist} - ${s.title}").replace('\n', ' ').replace('\r', ' ')
            val metadata = "#EXTINF:" + ((s.durationMs + 500) / 1000) + "," + info
            val path = mountedPath(s, volumeRoot(s))
            if (metadata.length > maxLineChars || path.length > maxLineChars || path.any { it == '\n' || it == '\r' })
                throw IOException("Playlist line exceeds limit or cannot be represented")
            append(metadata).append('\n')
            append(path).append('\n')
        }
    }

    /** Where the phone's own storage is mounted. */
    const val PRIMARY_ROOT = "/storage/emulated/0"

    /**
     * The folder a song's volume is mounted at, from its content:// uri: the phone's own storage,
     * or /storage/XXXX-XXXX for a memory card.
     */
    fun volumeRoot(uri: String): String {
        val volume = uri.removePrefix("content://media/").substringBefore('/')
        return if (volume.isEmpty() || volume == "external" || volume == "external_primary") PRIMARY_ROOT
        else "/storage/" + volume.uppercase(Locale.ROOT)
    }

    private fun relativeFilePath(song: SongEntity): String {
        val folder = song.relativePath.trim('/')
        return if (folder.isEmpty()) song.fileName else "$folder/${song.fileName}"
    }

    private fun mountedPath(song: SongEntity, root: String): String =
        "${root.trimEnd('/')}/${relativeFilePath(song)}"

    /** Path segments, accepting either slash. Decode file URLs only on input, not library names. */
    private fun segments(path: String): List<String> =
        path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }

    private fun List<String>.folded(): List<String> = map { it.lowercase(Locale.ROOT) }

    /** How many trailing segments two paths share. */
    private fun sharedTail(a: List<String>, b: List<String>): Int {
        var n = 0
        while (n < a.size && n < b.size && a[a.size - 1 - n] == b[b.size - 1 - n]) n++
        return n
    }

    /** %20 and friends, as UTF-8; a "+" stays a plus, unlike form decoding. */
    private fun percentDecode(s: String): String {
        val out = ByteArrayOutputStream()
        var i = 0
        var runStart = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 <= s.lastIndex) {
                val hi = hexDigit(s[i + 1])
                val lo = hexDigit(s[i + 2])
                if (hi >= 0 && lo >= 0) {
                    if (runStart < i) out.write(s.substring(runStart, i).toByteArray(Charsets.UTF_8))
                    out.write((hi shl 4) or lo)
                    i += 3
                    runStart = i
                    continue
                }
            }
            i++
        }
        if (runStart < s.length) out.write(s.substring(runStart).toByteArray(Charsets.UTF_8))
        return out.toString(Charsets.UTF_8)
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }
}
