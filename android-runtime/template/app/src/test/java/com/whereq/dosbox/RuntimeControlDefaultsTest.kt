package com.whereq.dosbox

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimeControlDefaultsTest {
    @Test
    fun parsesPackagedPointAndCustomDpadDefaults() {
        val defaults = RuntimeControlDefaults.parse("POINT", "WASD", 1.5)

        assertEquals(GameModeView.Profile.POINT, defaults.gameMode)
        assertEquals(GameModeView.Dpad.WASD, defaults.dpad)
        assertEquals(1.5f, defaults.mouseSensitivity)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownGameMode() {
        RuntimeControlDefaults.parse("RELATIVE_MOUSE", "ARROWS", 1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownDpad() {
        RuntimeControlDefaults.parse("HYBRID", "TRACKBALL", 1.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfRangeMouseSensitivity() {
        RuntimeControlDefaults.parse("POINT", "ARROWS", 9.0)
    }
}
