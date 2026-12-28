@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.gregmking.modemade.music.playback

import android.content.Context
import android.os.Bundle
import android.os.Process
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import com.google.common.collect.ImmutableList
import com.gregmking.modemade.music.R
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

/**
 * Media3 advertises to the whole system what its own notification controller may do, and voice
 * requests ("play ...") are only advertised when it may set an item. It never does so itself, and
 * PlaybackService.onSetMediaItems still refuses everyone but a verified car.
 */
internal fun playerCommands(car: Boolean, notificationHost: Boolean): Player.Commands =
    transportCommands().buildUpon()
        .addIf(Player.COMMAND_SET_MEDIA_ITEM, car || notificationHost)
        .addIf(Player.COMMAND_CHANGE_MEDIA_ITEMS, car)
        .build()

internal val presentationCommands = setOf(Commands.TOGGLE_LIKE, Commands.TOGGLE_SHUFFLE, Commands.CYCLE_REPEAT)
internal fun mayUsePresentation(own: Boolean, verifiedCar: Boolean, trusted: Boolean, notificationHost: Boolean): Boolean =
    own || verifiedCar || (trusted && notificationHost)

internal fun MediaSession.ControllerInfo.mayUsePresentation(context: Context, session: MediaSession): Boolean =
    mayUsePresentation(isOwnApp(context), isVerifiedCar(context), isTrusted, session.isMediaNotificationController(this))

internal fun connectionResult(context: Context, session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
    val own = controller.isOwnApp(context)
    val car = controller.isVerifiedCar(context)
    val recent = controller.uid == Process.SYSTEM_UID
    if (!own && !car && !controller.isTrusted) return MediaSession.ConnectionResult.reject()
    val commands = (if (own || car || recent) MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
        else MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS).buildUpon()
    if (own) Commands.all.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
    else if (controller.mayUsePresentation(context, session)) presentationCommands.forEach { commands.add(SessionCommand(it, Bundle.EMPTY)) }
    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
        .setAvailablePlayerCommands(playerCommands(car, session.isMediaNotificationController(controller)))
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

/** Media3 semantic icons, supplied by the system host rather than OEM assets. */
internal fun Player.mediaButtons(context: Context, likedIds: Set<Long>): ImmutableList<CommandButton> =
    mediaButtons(context, currentMediaItem?.mediaId?.toLongOrNull(), shuffleModeEnabled, repeatMode, likedIds,
        ExternalAudioAccess.hasLibraryPermission(context), currentMediaItem != null)

internal fun mediaButtons(context: Context, currentId: Long?, shuffle: Boolean, repeatMode: Int,
    likedIds: Set<Long>, libraryAllowed: Boolean, hasMedia: Boolean): ImmutableList<CommandButton> {
    val buttons = ImmutableList.builder<CommandButton>()
    fun add(icon: Int, label: Int, action: String) {
        buttons.add(CommandButton.Builder(icon).setDisplayName(context.getString(label))
            .setSessionCommand(SessionCommand(action, Bundle.EMPTY)).setSlots(CommandButton.SLOT_OVERFLOW).build())
    }
    if (libraryAllowed && currentId != null) {
        val liked = currentId in likedIds
        add(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
            if (liked) R.string.music_media_unlike else R.string.music_media_like, Commands.TOGGLE_LIKE)
    }
    if (libraryAllowed) add(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        if (shuffle) R.string.music_media_shuffle_off else R.string.music_media_shuffle_on, Commands.TOGGLE_SHUFFLE)
    if (libraryAllowed || hasMedia) {
        val (icon, label) = when (repeatMode) {
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to R.string.music_media_repeat_one
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to R.string.music_media_repeat_off
            else -> CommandButton.ICON_REPEAT_OFF to R.string.music_media_repeat_all
        }
        add(icon, label, Commands.CYCLE_REPEAT)
    }
    return buttons.build()
}
