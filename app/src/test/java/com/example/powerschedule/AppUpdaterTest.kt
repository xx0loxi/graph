package com.example.powerschedule

import com.example.powerschedule.data.AppUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {

    @Test
    fun normalizeVersion_stripsPrefixAndSuffix() {
        assertEquals("1.2.3", AppUpdater.normalizeVersion("v1.2.3"))
        assertEquals("1.2", AppUpdater.normalizeVersion("V1.2-beta"))
        assertEquals("2.0.0", AppUpdater.normalizeVersion(" 2.0.0+build5 "))
    }

    @Test
    fun isNewerVersion_comparesSemanticVersions() {
        assertTrue(AppUpdater.isNewerVersion("v1.1", "1.0"))
        assertTrue(AppUpdater.isNewerVersion("1.0.1", "1.0"))
        assertTrue(AppUpdater.isNewerVersion("2.0", "1.9.9"))
        assertFalse(AppUpdater.isNewerVersion("1.0", "1.0"))
        assertFalse(AppUpdater.isNewerVersion("1.0.0", "1.0"))
        assertFalse(AppUpdater.isNewerVersion("0.9", "1.0"))
        assertFalse(AppUpdater.isNewerVersion("invalid", "1.0"))
    }
}
