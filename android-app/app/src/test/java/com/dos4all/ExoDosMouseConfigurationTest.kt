package com.dos4all

import com.dos4all.providers.ExoDosMouseConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExoDosMouseConfigurationTest {
    @Test
    fun snoodDefaultsToAbsoluteTouchMouseWhenSdlSectionIsMissing() {
        val result = ExoDosMouseConfiguration.apply("Snood (1999)", "[autoexec]\n@echo off\nmount c .\nc:\nrun\n")
        assertTrue(result.contains("[sdl]\nautolock=false"))
        assertTrue(result.contains("[autoexec]"))
    }

    @Test
    fun snoodOverridesEnabledAutolockAndPreservesOtherSdlSettings() {
        val result = ExoDosMouseConfiguration.apply("Snood", "[sdl]\nautolock=true\nfullresolution=desktop\n[autoexec]\nrun\n")
        assertTrue(result.contains("[sdl]\nautolock=false\nfullresolution=desktop"))
        assertEquals(1, Regex("(?im)^autolock=false$").findAll(result).count())
        assertTrue(!Regex("(?im)^autolock=true$").containsMatchIn(result))
    }

    @Test
    fun leavesRelativeMouseGamesAndUnrelatedConfigsUnchanged() {
        val config = "[sdl]\nautolock=true\n[autoexec]\nrun\n"
        assertEquals(config, ExoDosMouseConfiguration.apply("Doom", config))
    }
}
