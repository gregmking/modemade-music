package com.gregmking.modemade.music

import com.gregmking.modemade.design.api.FoldAwareWindow
import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import androidx.activity.result.IntentSenderRequest
import android.app.SearchManager
import android.provider.MediaStore
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.design.api.ThemeMode
import com.gregmking.modemade.design.api.handOverLaunch
import com.gregmking.modemade.music.library.LibrarySnapshot
import com.gregmking.modemade.music.lyrics.LyricsViewModel
import com.gregmking.modemade.music.presentation.MusicViewModel
import com.gregmking.modemade.music.presentation.MusicStatisticsUiState
import com.gregmking.modemade.music.playback.SoundLevelStore
import com.gregmking.modemade.music.ui.LocalMusicScan
import com.gregmking.modemade.music.ui.LocalSongLevels
import com.gregmking.modemade.music.ui.MusicScreen
import com.gregmking.modemade.music.ui.pages.*
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.collect

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var levels: SoundLevelStore
    @Inject lateinit var snapshot: LibrarySnapshot
    private val model: MusicViewModel by viewModels()
    private val lyricsModel: LyricsViewModel by viewModels()
    private val externalNavigation: ExternalNavigationState by viewModels()
    private var notificationSequence = 0L
    private var pendingNotificationOpen by mutableLongStateOf(0L)
    private var pendingDeleteId:Long? = null
    private var deleteNotice by mutableStateOf<String?>(null)
    private val deleteLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val id = pendingDeleteId
        pendingDeleteId = null
        if(id != null && result.resultCode == Activity.RESULT_OK) {
            model.onTrackDeleted(id)
            deleteNotice = getString(R.string.ui_track_deleted)
        }
    }
    private fun requestTrackDeletion(id:Long,request:PendingIntent):Boolean {
        if(pendingDeleteId != null) return false
        pendingDeleteId=id
        return try { deleteLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build()); true }
        catch (_:Exception) {pendingDeleteId=null;false}
    }
    private var pendingShortcut by mutableStateOf<String?>(null)

    /** Consume each explicit Android launch action once; notification navigation never starts playback. */
    private fun handlePlayerIntent(intent: Intent?) {
        if (intent == null) return
        when {
            opensMusicPlayer(intent.action,intent.data != null,intent.clipData != null) -> {
                pendingShortcut = null
                externalNavigation.invalidate()
                pendingNotificationOpen = ++notificationSequence
            }
            intent.action in setOf(AppShortcuts.ACTION_SHUFFLE_ALL, AppShortcuts.ACTION_OPEN_LIKED, AppShortcuts.ACTION_OPEN_SEARCH) && intent.data == null && intent.clipData == null -> {
                pendingShortcut = intent.action
                pendingNotificationOpen = 0L
                externalNavigation.invalidate()
            }
            intent.action == OpenFileActivity.ACTION_OPEN_FILE -> {
                pendingShortcut = null
                // Only a content URI forwarded from the explicit Open With flow is considered.
                // The ViewModel re-resolves local identity and checks the grant before playback.
                pendingNotificationOpen = 0L
                val navigation = externalNavigation
                val nonce = navigation.begin()
                val uri = intent.data
                if (uri?.scheme != "content") navigation.complete(nonce,null)
                else model.openExternalFileResult(uri,intent.type) { navigation.complete(nonce,it) }
            }
            intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                pendingShortcut = null
                externalNavigation.invalidate()
                model.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty(),intent.extras ?: Bundle.EMPTY)
                pendingNotificationOpen = ++notificationSequence
            }
            else -> return
        }
        // A relaunch or rotation must not replay a previous explicit user request. The
        // temporary external URI is retained only in the UI ViewModel, never a saved Bundle.
        setIntent(Intent(this,MainActivity::class.java))
    }
    private val requestAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.refreshPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handOverLaunch(SelectedSkin)
        if (savedInstanceState == null) handlePlayerIntent(intent)
        else {
            pendingNotificationOpen = savedInstanceState.getLong(PLAYER_REQUEST)
            notificationSequence = pendingNotificationOpen
            pendingShortcut = savedInstanceState.getString(SHORTCUT_REQUEST)
            pendingDeleteId = savedInstanceState.getLong(DELETE_REQUEST).takeIf { savedInstanceState.containsKey(DELETE_REQUEST) }
        }
        AppShortcuts.publish(this)
        // Android's splash stays up until the permission, setup and theme are read. Otherwise a
        // returning user can see the permission page or the wrong theme for a moment.
        val content = findViewById<View>(android.R.id.content)
        val giveUpAt = SystemClock.uptimeMillis() + FIRST_FRAME_LIMIT_MS
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val library = model.libraryState.value
                // A library that is nearly read is worth the wait too: it then opens in one go.
                val opening = library.permissionGranted && library.onboarded && library.loading
                val ready = (library.restored && !opening && model.settingsState.value.restored) ||
                    SystemClock.uptimeMillis() >= giveUpAt
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
        val openPlayerIfPlaying = savedInstanceState == null && pendingShortcut == null && pendingNotificationOpen == 0L
        setContent {
            val library by model.libraryState.collectAsStateWithLifecycle()
            val search by model.searchState.collectAsStateWithLifecycle()
            val collections by model.collectionsState.collectAsStateWithLifecycle()
            val playlist by model.playlistDetailState.collectAsStateWithLifecycle()
            val genre by model.genreDetailState.collectAsStateWithLifecycle()
            val folder by model.folderDetailState.collectAsStateWithLifecycle()
            val listeningHome by model.listeningHomeState.collectAsStateWithLifecycle()
            val stats = MusicStatisticsUiState(weeklyMinutes = listeningHome.weeklyMinutes, recapReadyYear = listeningHome.recapReadyYear)
            val settings by model.settingsState.collectAsStateWithLifecycle()
            val fileBusy by model.playlistFileBusy.collectAsStateWithLifecycle()
            val backupActivity by model.backupActivity.collectAsStateWithLifecycle()
            val lyrics by lyricsModel.presentation.collectAsStateWithLifecycle()
            val resources = LocalResources.current
            var message by rememberSaveable { mutableStateOf<String?>(null) }
            LaunchedEffect(deleteNotice) { deleteNotice?.let { message=it;deleteNotice=null } }
            LaunchedEffect(model) { model.backupOutcomes.collect { message = backupMessage(resources,it) } }
            val failure = externalNavigation.failedNonce
            LaunchedEffect(failure) {
                if (failure != 0L) {
                    message = resources.getString(R.string.ui_open_file_failed)
                    externalNavigation.clearFailure(failure)
                }
            }
            // Position ticks are read only by the timeline/mini-player draw and elapsed
            // labels. Structural playback changes (queue, mode/current/error) recompose browse.
            val playbackValue = model.playbackState.collectAsStateWithLifecycle()
            val playback by remember(playbackValue) {
                derivedStateOf(structuralEqualityPolicy()) { playbackValue.value.copy(positionMs = 0L) }
            }
            val playbackPosition = remember(playbackValue) { { playbackValue.value.positionMs } }
            val songLevels = remember(levels) { { id: Long -> levels.of(id.toString()) } }
            val pagesState = MusicPagesState(collections,playlist,genre,folder,stats,settings,fileBusy,backupActivity)
            val pages = MusicPagesHost(pagesState,model,lyrics,
                showLyrics = lyricsModel::show,
                hideLyrics = lyricsModel::hide,
                allowLyrics = { model.setLyricsOnline(true) },
                retryLyrics = lyricsModel::retry,
                message = message,onMessage = { message = it },dismissMessage = { message = null }, statsFlow = model.statsState, requestDelete = ::requestTrackDeletion)
            ModemadeTheme(SelectedSkin,ThemeMode.valueOf(settings.themeMode.name)) {
                PlatformMusicHaptics {
                    FoldAwareWindow {
                        CompositionLocalProvider(LocalMusicPages provides pages, LocalSongLevels provides songLevels, LocalMusicScan provides model.scanState) {
                            MusicScreen(
                                library = library,
                                searchState = search,
                                playback = playback,
                                playbackPosition = playbackPosition,
                                actions = model,
                                onRequestPermission = { requestAudio.launch(Manifest.permission.READ_MEDIA_AUDIO) },
                                notificationOpenRequest = pendingNotificationOpen,
                                shortcutRequest = pendingShortcut,
                                openPlayerIfPlaying = openPlayerIfPlaying,
                                onShortcutHandled = { action ->
                                    if (pendingShortcut == action) {
                                        pendingShortcut = null
                                        val id = when(action) {
                                            AppShortcuts.ACTION_SHUFFLE_ALL -> AppShortcuts.ID_SHUFFLE_ALL
                                            AppShortcuts.ACTION_OPEN_LIKED -> AppShortcuts.ID_LIKED_SONGS
                                            else -> AppShortcuts.ID_SEARCH
                                        }
                                        AppShortcuts.reportUsed(this@MainActivity,id)
                                    }
                                },
                                externalOpenRequest = externalNavigation.pending,
                                onExternalOpenHandled = { nonce, ok ->
                                    if (externalNavigation.consume(nonce) && !ok) message = resources.getString(R.string.ui_open_file_failed)
                                },
                                onNotificationOpenHandled = { request ->
                                    if (pendingNotificationOpen == request) pendingNotificationOpen = 0L
                                },
                                onAppSettings = {
                                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePlayerIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong(PLAYER_REQUEST, pendingNotificationOpen)
        outState.putString(SHORTCUT_REQUEST,pendingShortcut)
        pendingDeleteId?.let {outState.putLong(DELETE_REQUEST,it)}
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        // Covers permission changes made outside the app as well as the request callback.
        model.refreshPermission()
    }

    override fun onStop() {
        super.onStop()
        // Android backs the app up while it's closed.
        if (!isChangingConfigurations) snapshot.saveSoon()
    }

    private companion object {
        const val FIRST_FRAME_LIMIT_MS = 1_500L
        const val PLAYER_REQUEST = "pending_notification_open"
        const val SHORTCUT_REQUEST = "pending_shortcut"
        const val DELETE_REQUEST = "pending_delete_id"
    }
}

/** Match only the service's navigation action, not arbitrary content or clip-data intents. */
internal fun opensMusicPlayer(action: String?, hasData: Boolean, hasClipData: Boolean): Boolean =
    action == "com.gregmking.modemade.music.OPEN_NOW_PLAYING" && !hasData && !hasClipData
