package com.gregmking.modemade.music.library.scan

import android.graphics.Bitmap
import androidx.core.graphics.scale
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score

/** Backend color extraction, independent of any particular UI skin. */
internal object ArtworkSeed {
    fun seed(bitmap: Bitmap): Int? {
        val small = bitmap.scale(112, 112)
        val pixels = IntArray(small.width * small.height)
        try { small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height) }
        finally { if (small !== bitmap) small.recycle() }
        return Score.score(QuantizerCelebi.quantize(pixels, 128), 1, 0, true).firstOrNull()?.takeIf { it != 0 }
    }
}
