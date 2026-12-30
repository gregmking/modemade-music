package com.gregmking.modemade.music

import org.junit.Assert.assertEquals
import org.junit.Test

class VariantSkinTest {
    @Test fun selectedRendererAndWallpaperDefaultMatchBuildFlavor() {
        val material = BuildConfig.FLAVOR == "material"
        assertEquals(if (material) "MaterialSkin" else "NothingSkin", SelectedSkin.javaClass.simpleName)
        assertEquals(material, SelectedSkin.defaultDynamicColor)
    }
}
