package com.gregmking.modemade.music.playback

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process

/** Deliberately distinct from the indexed MediaStore path: a caller must grant this exact content URI. */
object ExternalAudioAccess {
    fun isContentUri(uri: Uri): Boolean = uri.scheme == "content" && !uri.authority.isNullOrBlank() &&
        uri.fragment == null

    fun hasLibraryPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun hasReadGrant(context: Context, uri: Uri): Boolean = isContentUri(uri) &&
        context.checkUriPermission(uri, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun audioMime(value: String?): Boolean = value?.lowercase()?.substringBefore(';')?.trim()?.let {
        it.startsWith("audio/") || it == "application/ogg"
    } == true

    /** Provider MIME takes precedence, except generic/unknown provider MIME may use the VIEW hint. */
    fun acceptedMime(provider: String?, hint: String?): String? =
        when {
            audioMime(provider) -> provider
            provider.isNullOrBlank() || provider == "application/octet-stream" -> hint?.takeIf(::audioMime)
            else -> null
        }
}
