package com.gregmking.modemade.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.presentation.MusicExternalOpenResult

internal data class ExternalNavigationRequest(val nonce: Long,val result: MusicExternalOpenResult)

/** Retained across Activity configuration changes, intentionally never serialized to disk. */
internal class ExternalNavigationState : ViewModel() {
    private var sequence = 0L
    var pending by mutableStateOf<ExternalNavigationRequest?>(null)
        private set
    var failedNonce by mutableLongStateOf(0L)
        private set

    fun begin(): Long {
        pending = null; failedNonce = 0L
        return ++sequence
    }
    fun complete(nonce: Long,result: MusicExternalOpenResult?) {
        if (nonce != sequence) return // a newer explicit file intent won
        if (result == null) failedNonce = nonce else pending = ExternalNavigationRequest(nonce,result)
    }
    fun invalidate() { begin() }
    fun consume(nonce: Long): Boolean {
        if (pending?.nonce != nonce) return false
        pending = null; return true
    }
    fun clearFailure(nonce: Long) { if (failedNonce == nonce) failedNonce = 0L }
}

internal fun externalPlayerReady(request: ExternalNavigationRequest, playback: PlaybackState): Boolean {
    if (!playback.connected) return false
    val current = playback.current ?: return false
    val result = request.result
    result.expectedSongId?.let { return !current.isExternal && current.id == it }
    val expected = result.expectedExternalUri ?: return false
    if (!current.isExternal) return false
    // The controller may redact the URI; only a newer actual external transition can
    // satisfy that case, not the older file that was already playing before dispatch.
    return if (current.uri != null) current.uri == expected
        else playback.interactionRevision != result.previousInteractionRevision
}
