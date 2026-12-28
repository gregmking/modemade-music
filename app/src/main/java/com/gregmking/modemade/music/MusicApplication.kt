package com.gregmking.modemade.music

import android.app.Application
import com.gregmking.modemade.music.library.LibraryRepository
import com.gregmking.modemade.music.playback.widget.MusicWidget
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MusicApplication : Application() {
    @Inject lateinit var library: LibraryRepository
    override fun onCreate() {
        super.onCreate()
        library.start()
        AppShortcuts.publish(this)
        MusicWidget.refreshPreview(this)
    }
}
