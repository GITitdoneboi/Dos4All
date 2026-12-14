package com.whereq.dosbox

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimeControlDefaultsTest {
    @Test
    fun parsesPackagedPointAndCustomDpadDefaults() {
        val defaults = RuntimeControlDefaults.parse("POINT", "WASD")

        assertEquals(GameModeView.Profile.POINT, defaults.gameMode)
        assertEquals(GameModeView.Dpad.WASD, defaults.dpad)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownGameMode() {
        RuntimeControlDefaults.parse("RELATIVE_MOUSE", "ARROWS")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownDpad() {
        RuntimeControlDefaults.parse("HYBRID", "TRACKBALL")
    }
}
