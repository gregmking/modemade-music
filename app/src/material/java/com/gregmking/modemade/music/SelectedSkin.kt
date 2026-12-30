package com.gregmking.modemade.music

import android.content.Context
import com.gregmking.modemade.design.api.UiSkin
import com.gregmking.modemade.design.material.MaterialSkin
import com.gregmking.modemade.design.material.MaterialNotices

/** Compile-time renderer selection; no runtime skin switching or duplicate state. */
internal val SelectedSkin: UiSkin = MaterialSkin

/** This skin is built from the wallpaper's colors, so Settings can turn them off. */
internal const val OFFERS_WALLPAPER_COLORS = true

/** Only the shipped skin's exact redistributed notices. */
internal fun selectedSkinNotices(context: Context): String = listOf(
    MaterialNotices.googleSansFlexLicense(context),
    MaterialNotices.materialSymbolsLicense(context),
    MaterialNotices.materialKolorLicense(context),
    context.resources.openRawResource(R.raw.license_music_reorderable_apache_2_0)
        .bufferedReader(Charsets.UTF_8).use { it.readText() },
    context.resources.openRawResource(R.raw.license_music_media3_apache_2_0)
        .bufferedReader(Charsets.UTF_8).use { it.readText() },
).joinToString("\n\n")
