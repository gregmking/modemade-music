package com.gregmking.modemade.music.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.R
import com.gregmking.modemade.music.ui.parity.backupCountMessage
import com.gregmking.modemade.music.ui.parity.librarySummaryMessage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[36],application=Application::class,qualifiers="en-rUS")
class CountMessagesTest {
    private val resources get()=ApplicationProvider.getApplicationContext<Application>().resources

    @Test fun independentLibraryCountsInflectSeparately() {
        assertEquals("1 song · 2 albums · 0 artists · 1:00",librarySummaryMessage(resources,1,2,0,"1:00"))
        assertEquals("0 songs · 1 album · 1 artist · 0:00",librarySummaryMessage(resources,0,1,1,"0:00"))
    }
    @Test fun backupAndRestoreUseIndependentCounts() {
        assertEquals("Backed up 1 like, 2 playlists and 0 listens",backupCountMessage(resources,R.string.ui_parity_backup_done,1,2,0))
        assertEquals("Restored 0 likes, 1 playlist and 1 listen",backupCountMessage(resources,R.string.ui_parity_restore_done,0,1,1))
    }
    @Test fun importUsesTotalTracksForQuantity() {
        assertEquals("Imported 1 of 1 track from List",resources.getQuantityString(R.plurals.ui_parity_imported,1,1,1,"List"))
        assertEquals("Imported 1 of 2 tracks from List",resources.getQuantityString(R.plurals.ui_parity_imported,2,1,2,"List"))
        assertEquals("Imported 0 of 0 tracks from List",resources.getQuantityString(R.plurals.ui_parity_imported,0,0,0,"List"))
    }
}
