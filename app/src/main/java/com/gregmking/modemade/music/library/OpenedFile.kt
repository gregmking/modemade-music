package com.gregmking.modemade.music.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.MediaStore
import com.gregmking.modemade.music.library.db.MusicDatabase
import com.gregmking.modemade.music.library.db.SongEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** An audio file another app asked Modemade Music to open: the library song it is, if any, and a name for it. */
data class OpenedFile(val uri: Uri, val song: SongEntity?, val name: String)

/** Works out what a file opened from the Files app (or a download, or an attachment) is. */
@Singleton
class FileOpener @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val db: MusicDatabase,
) {
    suspend fun open(uri: Uri): OpenedFile = withContext(Dispatchers.IO) {
        require(uri.scheme == "content" || uri.scheme == "file") { "Not a local file URI" }
        val name = displayName(uri)
        val canonical = if (uri.authority == "com.android.providers.media.documents") {
            runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
        } else uri
        // A provider's display name/size cannot prove file identity. Only resolve a scanned
        // item if the canonical MediaStore URI also matches; otherwise play the granted URI.
        val song = canonical?.let { mediaUri ->
            mediaStoreId(mediaUri)?.let { id ->
                db.songs().byIds(listOf(id)).singleOrNull()?.takeIf { it.uri == mediaUri.toString() }
            }
        }
        OpenedFile(uri, song, song?.title ?: name?.substringBeforeLast('.')?.ifBlank { null } ?: uri.lastPathSegment.orEmpty())
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let(c::getString)
        }
    }.getOrNull()

    companion object {
        /**
         * The MediaStore id in a media uri (content://media/external/audio/media/123) or a
         * Media documents uri (document id "audio:123"); null for anything else.
         */
        fun mediaStoreId(uri: Uri): Long? = if (uri.scheme != "content") null else when (uri.authority) {
            "media" -> uri.pathSegments.takeIf { "audio" in it }?.lastOrNull()?.toLongOrNull()
            "com.android.providers.media.documents" ->
                runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                    ?.takeIf { it.startsWith("audio:") }?.substringAfter(':')?.toLongOrNull()
            else -> null
        }
    }
}
