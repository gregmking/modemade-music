package com.gregmking.modemade.music

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.music.presentation.MusicViewModel
import com.gregmking.modemade.music.ui.MusicScreen
import com.gregmking.modemade.music.ui.ViewModelMusicActions
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model: MusicViewModel by viewModels()
    private var notificationSequence = 0L
    private var pendingNotificationOpen by mutableLongStateOf(0L)

    /** The service's immutable PendingIntent is only navigation, never a play or URI command. */
    private fun handlePlayerIntent(intent: Intent?) {
        if (opensMusicPlayer(intent?.action, intent?.data != null, intent?.clipData != null)) {
            pendingNotificationOpen = ++notificationSequence
        }
    }
    private val requestAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.refreshPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handlePlayerIntent(intent)
        else {
            pendingNotificationOpen = savedInstanceState.getLong(PLAYER_REQUEST)
            notificationSequence = pendingNotificationOpen
        }
        setContent {
            val library by model.libraryState.collectAsStateWithLifecycle()
            val search by model.searchState.collectAsStateWithLifecycle()
            // Position ticks are read only by the timeline/mini-player draw and elapsed
            // labels. Structural playback changes (queue, mode/current/error) recompose browse.
            val playbackValue = model.playbackState.collectAsStateWithLifecycle()
            val playback by remember(playbackValue) {
                derivedStateOf(structuralEqualityPolicy()) { playbackValue.value.copy(positionMs = 0L) }
            }
            val playbackPosition = remember(playbackValue) { { playbackValue.value.positionMs } }
            val actions = remember(model) { ViewModelMusicActions(model) }
            ModemadeTheme(SelectedSkin) {
                MusicScreen(
                    library = library,
                    searchState = search,
                    playback = playback,
                    playbackPosition = playbackPosition,
                    actions = actions,
                    onRequestPermission = { requestAudio.launch(Manifest.permission.READ_MEDIA_AUDIO) },
                    notificationOpenRequest = pendingNotificationOpen,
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePlayerIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong(PLAYER_REQUEST, pendingNotificationOpen)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        // Covers permission changes made outside the app as well as the request callback.
        model.refreshPermission()
    }

    private companion object {
        const val PLAYER_REQUEST = "pending_notification_open"
    }
}

/** Match only the service's navigation action, not arbitrary content or clip-data intents. */
internal fun opensMusicPlayer(action: String?, hasData: Boolean, hasClipData: Boolean): Boolean =
    action == "com.gregmking.modemade.music.OPEN_NOW_PLAYING" && !hasData && !hasClipData
