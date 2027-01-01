package com.gregmking.modemade.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VariantIdentityTest {
    @Test
    fun applicationIdMatchesSkinAndBuildType() {
        assertTrue(BuildConfig.FLAVOR in setOf("material", "nothing", "oneui"))
        val base = "com.gregmking.modemade.music"
        val expectedId = if (BuildConfig.DEBUG) "$base.${BuildConfig.FLAVOR}.debug" else base
        assertEquals(expectedId, BuildConfig.APPLICATION_ID)
    }
}
