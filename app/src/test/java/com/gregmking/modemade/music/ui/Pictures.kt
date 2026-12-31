package com.gregmking.modemade.music.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import com.gregmking.modemade.music.BuildConfig
import java.io.File
import org.junit.Assert.assertTrue

/**
 * Saves a picture of this for review, as build/music-renders/<skin>/[name].png. Covers load and fade in on the real clock, which the test's
 * own doesn't wait for, so it's taken once it has stopped changing.
 */
internal fun SemanticsNodeInteraction.savePicture(name: String) {
    var picture = captureToImage().asAndroidBitmap()
    var still = false
    repeat(50) {
        if (still) return@repeat
        Thread.sleep(200)
        val next = captureToImage().asAndroidBitmap()
        still = next.sameAs(picture)
        picture = next
    }
    val output = File("build/music-renders/${BuildConfig.FLAVOR}", "$name.png")
    output.parentFile!!.mkdirs()
    output.outputStream().use { assertTrue(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    assertTrue("$name never stood still", still)
}
