package com.gregmking.modemade.music

import org.junit.Assert.assertEquals
import org.junit.Test

class VariantSkinTest {
    @Test fun selectedRendererAndWallpaperDefaultMatchBuildFlavor() {
        val skins = mapOf("material" to "MaterialSkin", "nothing" to "NothingSkin", "oneui" to "OneUiSkin")
        assertEquals(skins.getValue(BuildConfig.FLAVOR), SelectedSkin.javaClass.simpleName)
        assertEquals(BuildConfig.FLAVOR == "material", SelectedSkin.defaultDynamicColor)
    }
}
