@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand

internal fun ownsController(packageName: String, uid: Int, ownPackage: String, ownUid: Int): Boolean =
    packageName == ownPackage && uid == ownUid

internal fun MediaSession.ControllerInfo.isOwnApp(context: Context): Boolean =
    ownsController(packageName, uid, context.packageName, context.applicationInfo.uid)

/** Never accept caller-supplied MediaItems, even from our UI: the service builds the queue from the library. */
internal fun transportCommands(): Player.Commands =
    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
        .remove(Player.COMMAND_SET_MEDIA_ITEM)
        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        .remove(Player.COMMAND_SET_PLAYLIST_METADATA)
        .build()

internal fun connectionResult(context: Context, session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
    val own = controller.isOwnApp(context)
    if (!own && !controller.isTrusted) return MediaSession.ConnectionResult.reject()
    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
    if (own) Commands.all.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        .setAvailablePlayerCommands(transportCommands())
        .setAvailableSessionCommands(commands.build())
        .build()
}

internal fun PlaybackException.isTheSong(): Boolean = errorCode in 2000..2999 ||
    errorCode in 3000..3999 ||
    errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
    errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
    errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED

/** Same decision as PlaybackService.togglePlaying, including idle with a pending play intent. */
internal fun shouldShowPause(playWhenReady: Boolean, playbackState: Int, hasMedia: Boolean): Boolean =
    hasMedia && playWhenReady && playbackState != Player.STATE_ENDED
