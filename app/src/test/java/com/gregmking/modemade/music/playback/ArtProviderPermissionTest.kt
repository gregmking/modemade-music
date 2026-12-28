package com.gregmking.modemade.music.playback

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ArtProviderPermissionTest {
    @Test fun previouslyAuthorizedSameCallerCannotReadAfterRevoke() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadow = shadowOf(app)
        shadow.grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        authorizeArtworkRead(app, app.packageName, app.applicationInfo.uid)
        shadow.revokePermissions(Manifest.permission.READ_MEDIA_AUDIO)
        assertThrows(SecurityException::class.java) { authorizeArtworkRead(app, app.packageName, app.applicationInfo.uid) }
    }
}
