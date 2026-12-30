package com.gregmking.modemade.music

import android.app.Application
import com.gregmking.modemade.music.di.ApplicationScope
import com.gregmking.modemade.music.library.LibraryRepository
import com.gregmking.modemade.music.library.UserDataRepository
import com.gregmking.modemade.music.playback.widget.JumpBackWidget
import com.gregmking.modemade.music.playback.widget.MusicWidget
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class MusicApplication : Application() {
    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var userData: UserDataRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope
    override fun onCreate() {
        super.onCreate()
        library.start()
        AppShortcuts.publish(this)
        MusicWidget.refreshPreview(this)
        keepWidgets()
    }

    /** The player's service keeps the song on its widget; what widgets take from the library is kept here. */
    private fun keepWidgets() {
        scope.launch(Dispatchers.IO) {
            combine(JumpBackWidget.albums(library, userData), library.hasPermission) { albums, _ -> albums }
                .collect { JumpBackWidget.updateAll(this@MusicApplication, it) }
        }
        scope.launch {
            // Shuffle all is only offered once there are songs. The widget asks for itself the first time.
            combine(library.songs.map { it.isNotEmpty() }, library.hasPermission, ::Pair).distinctUntilChanged().drop(1)
                .collect { MusicWidget.refresh(this@MusicApplication) }
        }
    }
}
