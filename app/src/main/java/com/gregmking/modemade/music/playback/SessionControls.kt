@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import android.content.Context
import android.os.Bundle
import android.os.Process
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand

internal fun ownsController(packageName: String, uid: Int, ownPackage: String, ownUid: Int): Boolean =
    packageName == ownPackage && uid == ownUid

internal fun MediaSession.ControllerInfo.isOwnApp(context: Context): Boolean =
    ownsController(packageName, uid, context.packageName, context.applicationInfo.uid)

internal fun MediaSession.ControllerInfo.isVerifiedCar(context: Context): Boolean = CarIds.isCar(context, packageName, uid)
internal fun MediaSession.ControllerInfo.mayBrowse(context: Context): Boolean = isOwnApp(context) || isVerifiedCar(context)
internal fun MediaSession.ControllerInfo.mayResume(context: Context): Boolean = mayBrowse(context) || uid == Process.SYSTEM_UID

/** Standard transport never accepts caller-supplied MediaItems. Verified Auto resolves IDs separately. */
internal fun transportCommands(): Player.Commands =
    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
        .remove(Player.COMMAND_SET_MEDIA_ITEM)
        .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        .remove(Player.COMMAND_SET_PLAYLIST_METADATA)
        .build()

internal fun connectionResult(context: Context, session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
    val own = controller.isOwnApp(context)
    val car = controller.isVerifiedCar(context)
    val recent = controller.uid == Process.SYSTEM_UID
    if (!own && !car && !controller.isTrusted) return MediaSession.ConnectionResult.reject()
    val commands = (if (own || car || recent) MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
        else MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS).buildUpon()
    if (own) Commands.all.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        .setAvailablePlayerCommands(if (car) transportCommands().buildUpon().add(Player.COMMAND_SET_MEDIA_ITEM)
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS).build() else transportCommands())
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
