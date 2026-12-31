package com.gregmking.modemade.music.library.model

import com.gregmking.modemade.common.searchKey

/** Raw tag values from one source (the file itself, or MediaStore's copy). All nullable, all untrusted. */
data class RawTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val track: String? = null,
    val disc: String? = null,
    val year: String? = null,
    val date: String? = null,
)

data class ResolvedTags(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtistTag: String?,
    val trackNo: Int?,
    val discNo: Int?,
    val year: Int?,
)

/**
 * Picks the best value for each field: the file's own tags first, then MediaStore's copy,
 * then the file and folder names.
 */
object SongResolver {
    internal const val MAX_LABEL_CHARS = 4_096
    internal const val MAX_PATH_CHARS = 12_000

    /** Discard an invalid tag and let the ordinary lower-priority source/fallback win. */
    internal fun boundedRaw(value: String?): String? = value?.takeIf { it.length <= MAX_LABEL_CHARS }
    private fun label(value: String?): String? = TagNormalizer.clean(boundedRaw(value))
        ?.takeIf { searchKey(it).length <= MAX_LABEL_CHARS }

    fun resolve(file: RawTags, store: RawTags, fileName: String, relativePath: String): ResolvedTags {
        val folder = TagNormalizer.lastFolder(relativePath)
        fun pick(a: String?, b: String?) = label(a) ?: label(b)
        // For untagged files MediaStore fills in the file name as the title and the folder name as
        // the album. Those aren't real tags, so ignore them and use our own cleaner fallbacks.
        val storeTitle = store.title.takeUnless { it == fileName.substringBeforeLast('.', fileName) }
        val storeAlbum = store.album.takeUnless { it != null && it == folder }
        return ResolvedTags(
            title = pick(file.title, storeTitle) ?: label(boundedRaw(fileName)?.let(TagNormalizer::titleFromFileName)) ?: "Unknown title",
            artist = pick(file.artist, store.artist) ?: TagNormalizer.UNKNOWN_ARTIST,
            album = pick(file.album, storeAlbum)
                ?: label(boundedRaw(folder)?.let(TagNormalizer::albumFromFolderName))
                ?: TagNormalizer.UNKNOWN_ALBUM,
            albumArtistTag = pick(file.albumArtist, store.albumArtist),
            trackNo = TagNormalizer.parseNumber(boundedRaw(file.track)) ?: TagNormalizer.parseNumber(boundedRaw(store.track)),
            discNo = TagNormalizer.parseNumber(boundedRaw(file.disc)) ?: TagNormalizer.parseNumber(boundedRaw(store.disc)),
            year = TagNormalizer.parseYear(boundedRaw(file.year)) ?: TagNormalizer.parseYear(boundedRaw(file.date))
                ?: TagNormalizer.parseYear(boundedRaw(store.year)) ?: TagNormalizer.yearFromFolderName(boundedRaw(folder)),
        )
    }
}
