package com.gregmking.modemade.music

import android.content.Context
import com.gregmking.modemade.design.api.UiSkin
import com.gregmking.modemade.design.nothing.NothingSkin
import com.gregmking.modemade.design.nothing.NothingNotices

/** Compile-time renderer selection; no runtime skin switching or duplicate state. */
internal val SelectedSkin: UiSkin = NothingSkin

/** Monochrome by design: wallpaper colors would reach little more than a switch, so Settings doesn't offer them. */
internal const val OFFERS_WALLPAPER_COLORS = false

/** Only the shipped skin's exact redistributed notices. */
internal fun selectedSkinNotices(context: Context): String = listOf(
    NothingNotices.geistLicense(context),
    NothingNotices.geistLegacyLicense(context),
    NothingNotices.lucideLicense(context),
    context.resources.openRawResource(R.raw.license_music_materialkolor_mit)
        .bufferedReader(Charsets.UTF_8).use { it.readText() },
    context.resources.openRawResource(R.raw.license_music_reorderable_apache_2_0)
        .bufferedReader(Charsets.UTF_8).use { it.readText() },
    context.resources.openRawResource(R.raw.license_music_media3_apache_2_0)
        .bufferedReader(Charsets.UTF_8).use { it.readText() },
).joinToString("\n\n")
