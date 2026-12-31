package com.gregmking.modemade.music

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.gregmking.modemade.music.library.LibraryBackupAgent
import com.gregmking.modemade.music.library.LibrarySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class ManifestTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun recapGrantIsNonexportedAndOnlyCoversDedicatedCacheDirectory() {
        val authority = "${context.packageName}.share"
        val provider = context.packageManager.resolveContentProvider(authority, 0)
        assertNotNull(provider)
        assertFalse(provider!!.exported)
        assertTrue(provider.grantUriPermissions)
        // FileProvider compares paths with "/", which Windows doesn't use; CI covers the rest.
        assumeTrue(File.separatorChar == '/')
        val recap = File(context.cacheDir, "recap/test-recap.png")
        val outside = File(context.cacheDir, "unrelated-private-file")
        recap.parentFile?.mkdirs()
        try {
            recap.writeText("synthetic recap fixture")
            outside.writeText("not shareable")
            assertEquals(authority, FileProvider.getUriForFile(context, authority, recap).authority)
            assertTrue(runCatching { FileProvider.getUriForFile(context, authority, outside) }.exceptionOrNull() is IllegalArgumentException)
        } finally {
            recap.delete()
            outside.delete()
        }
    }

    @Test fun systemBackupIncludesOnlyPortableSettingsAndTheLibraryCopy() {
        assertTrue(context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0)
        val includes = mutableListOf<Pair<String?, String?>>()
        context.resources.getXml(R.xml.data_extraction_rules).use { xml ->
            while (xml.eventType != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType == XmlPullParser.START_TAG && xml.name == "include") {
                    includes += xml.getAttributeValue(null, "domain") to xml.getAttributeValue(null, "path")
                }
                xml.next()
            }
        }
        assertEquals(listOf(
            "file" to "datastore/settings.preferences_pb",
            "file" to LibrarySnapshot.PATH,
            "file" to "datastore/settings.preferences_pb",
            "file" to LibrarySnapshot.PATH,
        ), includes)
        // Without fullBackupOnly, an app with an agent of its own is asked for key-value data instead of files.
        assertEquals(LibraryBackupAgent::class.java.name, context.applicationInfo.backupAgentName)
        assertTrue(context.applicationInfo.flags and ApplicationInfo.FLAG_FULL_BACKUP_ONLY != 0)
    }

    @Test fun artAndWidgetActionSurfacesHaveIntendedVisibility() {
        val art = context.packageManager.resolveContentProvider("${context.packageName}.art", 0)
        assertNotNull(art)
        assertTrue(art!!.exported)
        assertFalse(art.grantUriPermissions)
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_RECEIVERS or PackageManager.GET_PERMISSIONS)
        val action = info.receivers?.singleOrNull { it.name.endsWith(".MusicWidgetActionReceiver") }
        assertNotNull(action)
        assertFalse(action!!.exported)
        val declared = info.receivers.orEmpty().filter { it.name.endsWith("Widget") }
        assertEquals(setOf("MusicWidget", "JumpBackWidget"), declared.map { it.name.substringAfterLast('.') }.toSet())
        val permissions = info.requestedPermissions.orEmpty().toSet()
        assertTrue(Manifest.permission.READ_MEDIA_AUDIO in permissions)
        assertTrue(Manifest.permission.INTERNET in permissions)
        assertFalse(Manifest.permission.READ_EXTERNAL_STORAGE in permissions)
        assertFalse(Manifest.permission.MANAGE_EXTERNAL_STORAGE in permissions)
    }
}
