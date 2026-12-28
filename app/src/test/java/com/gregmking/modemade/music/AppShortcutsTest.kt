// Adapted from Refrain (MIT), v1.9.3 711d7d3b56832b8f6f97a116242ef65b163a1960.
package com.gregmking.modemade.music

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class AppShortcutsTest {
    @Test fun `a shortcut reuses the open app`() {
        val intent = AppShortcuts.intent(ApplicationProvider.getApplicationContext<Context>(), AppShortcuts.ACTION_OPEN_LIKED)
        assertEquals(AppShortcuts.ACTION_OPEN_LIKED, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        // Clear top without single top would close the open app and start it over.
        val reuse = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(reuse, intent.flags and reuse)
    }
}
