package com.gregmking.modemade.music

import org.junit.Assert.assertEquals
import org.junit.Test

class VariantSkinTest {
    @Test fun selectedRendererAndWallpaperDefaultMatchBuildFlavor() {
        val material = BuildConfig.FLAVOR == "material"
        assertEquals(if (material) "MaterialSkin" else "NothingSkin", SelectedSkin.javaClass.simpleName)
        assertEquals(material, SelectedSkin.defaultDynamicColor)
    }

    /** Someone who turned it on before it was removed, or restored a Pixel backup, isn't stuck with it. */
    @Test fun onlyMaterialFollowsASavedWallpaperChoice() {
        val material = BuildConfig.FLAVOR == "material"
        assertEquals(material, usesWallpaperColors(null))
        assertEquals(material, usesWallpaperColors(true))
        assertEquals(false, usesWallpaperColors(false))
    }
}
