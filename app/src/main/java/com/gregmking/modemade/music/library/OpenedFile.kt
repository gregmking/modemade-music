// Adapted from Refrain (MIT), v1.9.3 commit 711d7d3b56832b8f6f97a116242ef65b163a1960.
// Source: app/src/main/java/com/gregmking/refrain/library/OpenedFile.kt
package com.gregmking.modemade.music.library

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import com.gregmking.modemade.music.playback.ExternalAudioAccess
import com.gregmking.modemade.music.playback.isLocalAudioUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class OpenedFile(val uri: Uri, val song: SongEntity?, val name: String, val mime: String?)

@Singleton
class FileOpener @Inject constructor(@ApplicationContext private val context: Context, private val db: MusicDatabase) {
    suspend fun open(uri: Uri, declaredMime: String? = null): OpenedFile? = withContext(Dispatchers.IO) {
        if (!ExternalAudioAccess.isContentUri(uri)) return@withContext null
        val grant = ExternalAudioAccess.hasReadGrant(context, uri)
        val indexed = if (ExternalAudioAccess.hasLibraryPermission(context)) {
            // A document may map to MediaStore, but a numeric ID or a matching name/size alone
            // is not identity. The whole volume-qualified URI must also match the scanned song.
            val canonical = if (isLocalAudioUri(uri.toString())) uri
                else if (uri.authority == "com.android.providers.media.documents")
                    runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
                else null
            canonical?.takeIf { isLocalAudioUri(it.toString()) }?.let { media ->
                val id = media.lastPathSegment?.toLongOrNull()
                id?.let { number -> db.songs().byIds(listOf(number)).singleOrNull()?.takeIf { matchesIndexedUri(it.uri, media) } }
            }
        } else null
        if (indexed == null && !grant) return@withContext null
        val providerMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val mime = ExternalAudioAccess.acceptedMime(providerMime, declaredMime ?: indexed?.mime)
        if (mime == null && indexed == null) return@withContext null
        val name = if (indexed != null) indexed.title else runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (!c.moveToFirst()) null else c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }
                    ?.let(c::getString)?.substringBeforeLast('.')?.trim()?.take(256)?.ifBlank { null }
            }
        }.getOrNull() ?: context.getString(R.string.music_shared_audio)
        OpenedFile(uri, indexed, name, mime)
    }

    companion object {
        internal fun matchesIndexedUri(indexedUri: String, resolvedUri: Uri): Boolean =
            isLocalAudioUri(indexedUri) && isLocalAudioUri(resolvedUri.toString()) && indexedUri == resolvedUri.toString()
    }
}
