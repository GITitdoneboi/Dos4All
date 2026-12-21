package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GameCompatibilityTest {
    @Test
    fun missingOrUnknownStoredValueDefaultsToUntested() {
        assertEquals(GameCompatibility.UNTESTED, GameCompatibility.fromStorage(null))
        assertEquals(GameCompatibility.UNTESTED, GameCompatibility.fromStorage("unknown"))
    }

    @Test
    fun eachManualResultRoundTripsThroughItsStoredValue() {
        listOf(
            GameCompatibility.WORKING,
            GameCompatibility.PARTLY_WORKING,
            GameCompatibility.NOT_WORKING
        ).forEach { status ->
            assertEquals(status, GameCompatibility.fromStorage(status.storageValue))
        }
        assertEquals(GameCompatibility.UNTESTED, GameCompatibility.fromStorage(null))
    }

    @Test
    fun preferenceKeyUsesStableGameIdentityRatherThanDisplayTitle() {
        assertEquals(
            "game-compatibility:exodos:abc123",
            gameCompatibilityPreferenceKey("exodos:abc123")
        )
        assertNotEquals(
            gameCompatibilityPreferenceKey("exodos:game-a"),
            gameCompatibilityPreferenceKey("exodos:game-b")
        )
    }
}
