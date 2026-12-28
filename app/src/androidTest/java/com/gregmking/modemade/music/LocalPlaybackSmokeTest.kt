@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

// MediaStore insertion and silent WAV fixture adapted from Refrain v1.9.3 (MIT, Greg King).
package com.gregmking.modemade.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentValues
import android.content.Intent
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.gregmking.modemade.music.playback.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * A real Android emulator smoke, separate from host/Robolectric tests. Installs only debug
 * variants on disposable Gradle-managed devices, writes a generated silent WAV to MediaStore,
 * follows the actual permission/folder/library UI, and verifies Media3 playback/seek via an
 * app-owned controller. No production fixture, personal audio, or network is involved.
 */
@RunWith(AndroidJUnit4::class)
class LocalPlaybackSmokeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun localTrackThroughLibraryAndSession() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.READ_MEDIA_AUDIO)
        val title = "ModemadeSmokeTrack-${UUID.randomUUID().toString().take(8)}"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/ModemadeSmoke/")
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$title.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.ARTIST, "Modemade Smoke")
            put(MediaStore.Audio.Media.ALBUM, "Local Smoke")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: fail("Could not insert generated MediaStore fixture")
        var future: ListenableFuture<MediaController>? = null
        var controller: MediaController? = null
        try {
            resolver.openOutputStream(uri)?.use { it.write(silentWav(30)) } ?: fail("Could not write generated WAV")
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null) == 1)
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: fail("Could not find Music launcher")
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            await("folder setup or library", 60_000) {
                device.hasObject(By.text("Continue")) || device.hasObject(By.text("Songs"))
            }
            if (device.hasObject(By.text("Continue"))) {
                await("discovered folders", 30_000) { device.hasObject(By.checkable(true)) }
                repeat(20) {
                    if (device.hasObject(By.checkable(true).checked(false))) tap(By.checkable(true).checked(false))
                }
                tap(By.text("Continue").enabled(true), 30_000)
            }
            await("library indexed", 90_000) { device.hasObject(By.text("Songs")) }
            tap(By.text("Songs"))
            tap(By.textContains(title), 60_000)
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val connectionFuture = onMain { MediaController.Builder(context, token).buildAsync() }
            future = connectionFuture
            val connected = connectionFuture.get(20, TimeUnit.SECONDS)
            controller = connected
            await("real session selected and plays generated track", 20_000) {
                onMain { connected.isPlaying && connected.currentMediaItem?.mediaMetadata?.title?.toString()?.contains(title) == true }
            }
            val start = onMain { connected.currentPosition }
            await("actual player position advances", 5_000) {
                onMain { connected.currentPosition >= start + 500 }
            }
            onMain { connected.pause() }
            await("pause command reaches session", 5_000) { onMain { !connected.isPlaying } }
            onMain { connected.seekTo(3_000) }
            await("seek updates actual paused media position", 5_000) {
                onMain { !connected.isPlaying && abs(connected.currentPosition - 3_000L) < 1_000L }
            }
        } finally {
            controller?.let { c -> runCatching { onMain { c.pause(); c.stop() } } }
            future?.let { f -> runCatching { onMain { MediaController.releaseFuture(f) } } }
            device.pressHome()
            resolver.delete(uri, null, null)
        }
    }

    private fun tap(selector: BySelector, timeout: Long = 10_000L) {
        repeat(3) {
            val element = device.wait(Until.findObject(selector), timeout) ?: fail("Control not found: $selector")
            try { element.click(); return } catch (_: StaleObjectException) { /* re-find after redraw */ }
        }
        fail("Could not tap $selector")
    }

    private fun await(label: String, timeout: Long, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeout
        do {
            if (condition()) return
            SystemClock.sleep(100)
        } while (SystemClock.elapsedRealtime() < end)
        fail("Timed out waiting for $label")
    }

    private fun <T> onMain(action: () -> T): T {
        val result = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { result.set(runCatching(action)) }
        return result.get().getOrThrow()
    }

    private fun fail(reason: String): Nothing {
        val hierarchy = ByteArrayOutputStream()
        runCatching { device.dumpWindowHierarchy(hierarchy) }
        throw AssertionError("$reason. On emulator:\n${hierarchy.toString().take(20_000)}")
    }

    /** PCM mono, 16-bit, 44.1 kHz. Generated digital silence is not a recording of music. */
    private fun silentWav(seconds: Int): ByteArray {
        val rate = 44_100
        val length = rate * seconds * 2
        return ByteBuffer.allocate(44 + length).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + length); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(length)
        }.array()
    }
}
