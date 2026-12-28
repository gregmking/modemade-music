package com.gregmking.modemade.music.library.model

import java.util.Locale
import com.gregmking.modemade.music.library.db.SongEntity

/**
 * Ways to recognise a song again when MediaStore gives it a new id (the file was copied back,
 * or the phone re-indexed its storage), so likes, plays and playlists can follow it.
 *
 * Versioned volume prefixes distinguish the same path and metadata on internal and removable
 * storage without changing the Room schema. Old relative keys remain readable and unqualified.
 */
object SongKeys {
    internal const val IDENTITY_ONLY = "\u001Eidentity1:"
    internal const val IDENTITY_EXACT = "\u001Eidentity2:"
    internal data class PathlessIdentity(val names: List<String>, val durationMs: Long, val rounded: Boolean)

    /** Pathless keys remain distinct from volume/folder-qualified song keys. */
    internal fun identityNames(title: String, artist: String, album: String): List<String> =
        listOf(title, artist, album).map(TagNormalizer::searchKey)

    internal fun identityKey(title: String, artist: String, album: String, durationMs: Long?, rounded: Boolean = false): String {
        val names = identityNames(title, artist, album)
        if (names.all { it.isBlank() }) return ""
        val duration = durationMs ?: 0L
        return (if (rounded) IDENTITY_ONLY else IDENTITY_EXACT) +
            (listOf("") + names + (if (rounded) duration / 1000 else duration).toString()).joinToString("\u001F")
    }

    internal fun identityFields(key: String): PathlessIdentity? {
        val rounded = key.startsWith(IDENTITY_ONLY)
        val prefix = if (rounded) IDENTITY_ONLY else IDENTITY_EXACT.takeIf { key.startsWith(it) } ?: return null
        val parts = key.removePrefix(prefix).split('\u001F')
        if (parts.size != 5 || parts[0].isNotEmpty() || parts.subList(1, 4).all { it.isBlank() }) return null
        val raw = parts[4].toLongOrNull()?.takeIf { it in 0..(if (rounded) 31_622_400L else 31_622_400_000L) } ?: return null
        return PathlessIdentity(parts.subList(1, 4), if (rounded) raw * 1000 else raw, rounded)
    }

    /** Same names and provably compatible recorded duration, for restoring or relinking. */
    internal fun matchingVersion(candidates: List<SongEntity>, durationMs: Long?, rounded: Boolean = false): SongEntity? {
        if (!rounded && (durationMs == null || durationMs <= 0)) return candidates.singleOrNull()
        candidates.singleOrNull()?.takeIf { it.durationMs <= 0 }?.let { return it }
        val center = durationMs ?: 0L
        if (!rounded) return candidates.singleOrNull { it.durationMs > 0 && kotlin.math.abs(it.durationMs - center) <= 1_000L }
        // v1 rounded to the nearest second. A candidate must match every plausible original
        // duration, with no second candidate matching even one possible original duration.
        val low = (center - 500L).coerceAtLeast(1L)
        val high = center + 499L
        val possible = candidates.filter { it.durationMs > 0 && it.durationMs in (low - 1_000L)..(high + 1_000L) }
        if (center == 0L && candidates.size != 1) return null // could also mean unknown length
        return possible.singleOrNull()?.takeIf { it.durationMs in (high - 1_000L)..(low + 1_000L) }
    }

    private const val PREFIX = "\u001Evolume1:"
    private const val SEPARATOR = '\u001F'
    private val mediaUri = Regex("^content://media/([A-Za-z0-9_-]+)/audio/media/[0-9]+$")
    private val validVolume = Regex("[a-z0-9_-]+")

    /** The merged MediaStore "external" collection is not proof of a physical volume. */
    fun volume(uri: String?): String? =
        uri?.substringBefore('?')?.let(mediaUri::matchEntire)?.groupValues?.get(1)
            ?.lowercase(Locale.ROOT)?.takeUnless { it == "external" }

    fun volumeOf(key: String): String? {
        if (!key.startsWith(PREFIX)) return null
        val separator = key.indexOf(SEPARATOR, PREFIX.length)
        if (separator < 0) return null
        return key.substring(PREFIX.length, separator).takeIf { validVolume.matches(it) && it != "external" }
    }

    fun unqualified(key: String): String =
        if (volumeOf(key) == null) key else key.substring(key.indexOf(SEPARATOR, PREFIX.length) + 1)

    /** The caller must supply a verified volume from a local MediaStore URI or an existing key. */
    fun qualify(key: String, volume: String?): String {
        val plain = unqualified(key)
        val id = volume?.lowercase(Locale.ROOT)?.takeIf { validVolume.matches(it) && it != "external" } ?: return plain
        return PREFIX + id + SEPARATOR + plain
    }

    /** Where the file is: volume, folder and name, ignoring case as Android storage does. */
    fun path(relativePath: String, fileName: String, uri: String? = null): String =
        qualify((relativePath.trimEnd('/') + "/" + fileName).lowercase(Locale.ROOT), volume(uri))

    /**
     * What it is, for a file renamed in the same folder and volume: title, artist, album,
     * folder and length. A copy on a different volume never takes over a merely missing song.
     */
    fun tags(relativePath: String, title: String, artist: String, album: String, durationMs: Long, uri: String? = null): String =
        qualify(listOf(
            relativePath.trimEnd('/').lowercase(Locale.ROOT),
            TagNormalizer.searchKey(title),
            TagNormalizer.searchKey(artist),
            TagNormalizer.searchKey(album),
            ((durationMs + 500) / 1000).toString(),
        ).joinToString("\u001F"), volume(uri))
}
