package com.gregmking.modemade.music.library.scan

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import java.io.IOException
import com.gregmking.modemade.music.library.model.RawTags
import com.gregmking.modemade.music.library.model.SongResolver
import javax.inject.Inject

/** One audio file as MediaStore sees it. */
data class AudioRow(
    val id: Long,
    val uri: Uri,
    val relativePath: String,
    val fileName: String,
    val size: Long,
    val dateModified: Long,
    val dateAdded: Long,
    /** As MediaStore read it from the tags; may hold several, as "Rock; Pop". */
    val genre: String?,
    val durationMs: Long,
    val mime: String?,
    val storeTags: RawTags,
)

class MediaStoreSource @Inject constructor(private val resolver: ContentResolver) {
    private val validVolume = Regex("[A-Za-z0-9_-]+")

    val collection: Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    /**
     * Every audio file MediaStore knows. Throws [IOException] when MediaStore doesn't answer (it
     * returns no cursor at all while the media provider is restarting): that must never be read
     * as "every file is gone".
     */
    fun queryAll(): List<AudioRow> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.CD_TRACK_NUMBER,
            MediaStore.Audio.Media.DISC_NUMBER,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.VOLUME_NAME,
        )
        val rows = ArrayList<AudioRow>()
        val cursor = resolver.query(collection, projection, null, null, null)
            ?: throw IOException("MediaStore didn't answer")
        cursor.use { c ->
            fun s(i: Int) = if (c.isNull(i)) null else c.getString(i)
            val volumeIdx = c.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
            val volumeBases = HashMap<String, Uri>(2)
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val volume = if (volumeIdx >= 0 && !c.isNull(volumeIdx)) c.getString(volumeIdx)?.takeIf { it.isNotBlank() } else null
                val path = s(1) ?: ""
                val name = s(2) ?: ""
                // Physical identity must remain exact; never truncate a URI/path to fit storage.
                if (path.length.toLong() + name.length > SongResolver.MAX_PATH_CHARS ||
                    name.length > SongResolver.MAX_LABEL_CHARS ||
                    (volume != null && (volume.length > 128 || !volume.matches(validVolume)))) continue
                val base = if (volume != null) volumeBases.getOrPut(volume) { MediaStore.Audio.Media.getContentUri(volume) } else collection
                rows += AudioRow(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    relativePath = path,
                    fileName = name,
                    size = c.getLong(3),
                    dateModified = c.getLong(4),
                    dateAdded = c.getLong(14),
                    genre = SongResolver.boundedRaw(s(15)),
                    durationMs = c.getLong(5).takeIf { it in 0..31_622_400_000L } ?: 0L,
                    mime = s(6)?.takeIf { it.length <= 512 },
                    storeTags = RawTags(
                        title = SongResolver.boundedRaw(s(7)), artist = SongResolver.boundedRaw(s(8)), album = SongResolver.boundedRaw(s(9)), albumArtist = SongResolver.boundedRaw(s(10)),
                        track = SongResolver.boundedRaw(s(11)), disc = SongResolver.boundedRaw(s(12)), year = SongResolver.boundedRaw(s(13)),
                    ),
                )
            }
        }
        return rows
    }
}
