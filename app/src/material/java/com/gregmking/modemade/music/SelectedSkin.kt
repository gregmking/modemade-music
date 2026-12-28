package com.gregmking.modemade.music

import android.content.Context
import com.gregmking.modemade.design.api.UiSkin
import com.gregmking.modemade.design.material.MaterialSkin
import com.gregmking.modemade.design.material.MaterialNotices

/** Compile-time renderer selection; no runtime skin switching or duplicate state. */
internal val SelectedSkin: UiSkin = MaterialSkin

/** Only the shipped skin's exact redistributed notices. */
internal fun selectedSkinNotices(context: Context): String = listOf(
    MaterialNotices.googleSansFlexLicense(context),
    MaterialNotices.materialSymbolsLicense(context),
    MaterialNotices.materialKolorLicense(context),
).joinToString("\n\n")
