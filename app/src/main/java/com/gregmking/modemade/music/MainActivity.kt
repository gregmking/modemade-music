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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.modemade.design.api.ModemadeTheme
import com.gregmking.modemade.music.presentation.MusicViewModel
import com.gregmking.modemade.music.ui.MusicScreen
import com.gregmking.modemade.music.ui.ViewModelMusicActions
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model: MusicViewModel by viewModels()
    private val requestAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.refreshPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val library by model.libraryState.collectAsStateWithLifecycle()
            val playback by model.playbackState.collectAsStateWithLifecycle()
            val actions = remember(model) { ViewModelMusicActions(model) }
            ModemadeTheme(SelectedSkin) {
                MusicScreen(
                    library = library,
                    playback = playback,
                    actions = actions,
                    onRequestPermission = { requestAudio.launch(Manifest.permission.READ_MEDIA_AUDIO) },
                    onAppSettings = {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Covers permission changes made outside the app as well as the request callback.
        model.refreshPermission()
    }
}
