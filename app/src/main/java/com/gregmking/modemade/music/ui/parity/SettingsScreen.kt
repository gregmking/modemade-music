package com.gregmking.modemade.music.ui.parity

import com.gregmking.modemade.music.ui.durationWords
import com.gregmking.modemade.music.ui.musicPagePadding
import android.content.ActivityNotFoundException
import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gregmking.modemade.design.api.*
import com.gregmking.modemade.music.BuildConfig
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.SelectedSkin
import com.gregmking.modemade.music.library.BackupActivity
import com.gregmking.modemade.music.library.BackupOutcome
import com.gregmking.modemade.music.playback.PlaybackState
import com.gregmking.modemade.music.settings.ThemeMode
import com.gregmking.modemade.music.ui.MusicActions
import com.gregmking.modemade.music.ui.MusicSettingIcon
import com.gregmking.modemade.music.ui.musicSettingEnd
import com.gregmking.modemade.music.ui.scanLine
import com.gregmking.modemade.music.ui.PlatformMusicHeading
import com.gregmking.modemade.music.ui.PlatformMusicSection
import com.gregmking.modemade.music.ui.mediaTime
import java.text.DateFormat
import java.util.Date

@Composable
internal fun MusicSettingsScreen(
    state: MusicParityState, playback: PlaybackState, actions: MusicParityActions,
    basic: MusicActions, openFolders: ()->Unit, openNotices: ()->Unit, onMessage: (String)->Unit,
) {
    val settings = state.settings
    val resources = LocalResources.current
    val links = LocalUriHandler.current
    fun openLink(url:String) { try { links.openUri(url) } catch (_:Exception) { onMessage(resources.getString(R.string.ui_parity_operation_failed)) } }
    var restoreConfirm by rememberSaveable { mutableStateOf(false) }
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && !actions.backUp(uri)) onMessage(resources.getString(R.string.ui_parity_backup_busy))
    }
    val reader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !actions.restore(uri)) onMessage(resources.getString(R.string.ui_parity_backup_busy))
    }
    val aboutCard = SelectedSkin.decisions.aboutCard
    val total = settings.libraryStats?.let { if (aboutCard) durationWords(it.durationMs) else mediaTime(it.durationMs) }.orEmpty()
    LazyColumn(Modifier.fillMaxSize(),contentPadding = musicPagePadding()) {
        item("header") { PlatformMusicHeading(stringResource(R.string.ui_parity_settings),null) }
        val summary = settings.libraryStats?.let {
            librarySummaryMessage(resources, it.songs, it.albums, it.artists, total)
        }
        if (aboutCard) item("brand") {
            AppAboutCard(
                name = stringResource(R.string.app_name),
                version = BuildConfig.VERSION_NAME,
                mark = { AppIconMark(painterResource(R.drawable.ic_launcher_foreground), colorResource(R.color.icon_background)) },
                modifier = Modifier.padding(bottom = 8.dp),
                summary = summary,
            )
        }
        item("appearance") {
            MusicThemePreferences(com.gregmking.modemade.design.api.ThemeMode.valueOf(settings.themeMode.name),
                { actions.setThemeMode(ThemeMode.valueOf(it.name)) })
        }
        item("playback") {
            MusicPlaybackPreferences(settings.normalizeVolume,actions::setNormalization,
                settings.crossfadeSeconds,actions::setCrossfadeSeconds,
                settings.lyricsOnline,actions::setLyricsOnline,playback.audioSessionId)
        }
        item("library") {
            PlatformMusicSection(stringResource(R.string.ui_music_library))
            AppListGroup {
                AppListRow(stringResource(R.string.ui_music_folders),leading = { AppSettingIcon(UiSymbol.Folder, SettingTone.Green) },
                    trailing = { AppSymbol(UiSymbol.ChevronRight) },groupPosition = GroupPosition(0,2),onClick = openFolders)
                val scan = scanLine()
                AppListRow(stringResource(R.string.ui_music_rescan),
                    leading = { MusicSettingIcon(UiSymbol.Refresh, SettingTone.Green, scan != null, scan?.progress) },
                    trailing = musicSettingEnd(scan != null, scan?.progress),
                    subtitle = scan?.label ?: settings.lastSyncedAt?.let { stringResource(R.string.ui_parity_last_synced,
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT).format(Date(it))) },
                    groupPosition = GroupPosition(1,2),onClick = basic::rescan)
            }
        }
        item("backup") {
            PlatformMusicSection(stringResource(R.string.ui_parity_backup))
            AppText(stringResource(R.string.ui_parity_backup_description),Modifier.padding(horizontal = Modemade.tokens.spacing.textInset,vertical = 8.dp),TextRole.Supporting,TextTone.Secondary)
            val backingUp = state.backupActivity == BackupActivity.BackingUp
            val restoring = state.backupActivity != null && !backingUp
            AppListGroup {
                AppListRow(stringResource(if (backingUp) R.string.ui_parity_backing_up else R.string.ui_parity_backup_file),leading = { MusicSettingIcon(UiSymbol.Download, SettingTone.Cool, backingUp) },
                    trailing = musicSettingEnd(backingUp),
                    groupPosition = GroupPosition(0,2),enabled = state.backupActivity == null,onClick = {
                        try { writer.launch("Modemade Music backup.json") }
                        catch (_: ActivityNotFoundException) { onMessage(resources.getString(R.string.ui_parity_backup_failed)) }
                    })
                AppListRow(stringResource(if (restoring) R.string.ui_parity_restoring else R.string.ui_parity_restore_file),leading = { MusicSettingIcon(UiSymbol.Undo, SettingTone.Cool, restoring) },
                    trailing = musicSettingEnd(restoring),
                    groupPosition = GroupPosition(1,2),enabled = state.backupActivity == null,onClick = { restoreConfirm = true })
            }
        }
        item("about") {
            PlatformMusicSection(stringResource(R.string.ui_parity_about))
            val first = if (aboutCard) 0 else 1
            AppListGroup {
                if (!aboutCard) AppListRow(stringResource(R.string.app_name),subtitle = summary,trailingText = BuildConfig.VERSION_NAME,
                    groupPosition = GroupPosition(0,4))
                AppListRow(stringResource(R.string.ui_parity_licenses),leading = { AppSettingIcon(UiSymbol.Info, SettingTone.Neutral) },
                    trailing = { AppSymbol(UiSymbol.ChevronRight) },groupPosition = GroupPosition(first,first+3),onClick = openNotices)
                AppListRow(stringResource(R.string.ui_parity_feedback),leading = { AppSettingIcon(UiSymbol.Edit, SettingTone.Neutral) },
                    trailing = { AppSymbol(UiSymbol.OpenLink) },groupPosition=GroupPosition(first+1,first+3),onClick={openLink("https://github.com/gregmking/modemade-music/issues")})
                AppListRow(stringResource(R.string.ui_parity_privacy),leading = { AppSettingIcon(UiSymbol.Shield, SettingTone.Neutral) },
                    trailing = { AppSymbol(UiSymbol.OpenLink) },groupPosition=GroupPosition(first+2,first+3),onClick={openLink("https://github.com/gregmking/modemade-music/blob/main/PRIVACY.md")})
            }
        }
    }
    if (restoreConfirm) AppDialog(
        stringResource(R.string.ui_parity_restore_file),stringResource(R.string.ui_parity_restore_confirm),
        stringResource(R.string.ui_parity_choose_backup),stringResource(R.string.ui_parity_cancel),
        onConfirm = {
            restoreConfirm = false
            try { reader.launch(arrayOf("application/json","text/plain","application/octet-stream","*/*")) }
            catch (_: ActivityNotFoundException) { onMessage(resources.getString(R.string.ui_parity_restore_failed)) }
        },onDismiss = { restoreConfirm = false },
    )
}

/** Outcomes are consumed once by the app host, even if the user leaves Settings during IO. */
internal fun backupMessage(resources: Resources,outcome: BackupOutcome): String = when(outcome) {
    is BackupOutcome.BackedUp -> outcome.contents?.let {
        backupCountMessage(resources, R.string.ui_parity_backup_done,it.likes.size,it.playlists.size,it.plays.size)
    } ?: resources.getString(R.string.ui_parity_backup_failed)
    is BackupOutcome.Restored -> outcome.result?.let {
        if (it.likes == 0 && it.playlists == 0 && it.plays == 0) resources.getString(
            if (it.settings || it.folderChanges.isNotEmpty()) R.string.ui_parity_restore_settings_only else R.string.ui_parity_restore_nothing_new)
        else backupCountMessage(resources, R.string.ui_parity_restore_done,it.likes,it.playlists,it.plays)
    } ?: resources.getString(R.string.ui_parity_restore_failed)
}

internal fun librarySummaryMessage(resources:Resources,songs:Int,albums:Int,artists:Int,duration:String):String =
    resources.getString(R.string.ui_parity_library_summary,
        resources.getQuantityString(R.plurals.ui_music_song_count,songs,songs),
        resources.getQuantityString(R.plurals.ui_music_album_count,albums,albums),
        resources.getQuantityString(R.plurals.ui_music_artist_count,artists,artists),duration)

internal fun backupCountMessage(resources:Resources,@androidx.annotation.StringRes message:Int,likes:Int,playlists:Int,listens:Int):String =
    resources.getString(message,
        resources.getQuantityString(R.plurals.ui_parity_like_count,likes,likes),
        resources.getQuantityString(R.plurals.ui_parity_playlist_count,playlists,playlists),
        resources.getQuantityString(R.plurals.ui_parity_listen_count,listens,listens))
