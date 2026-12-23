package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GameCompatibilityTest {
    @Test
    fun missingOrUnrecognizedStoredValueDefaultsToUnknown() {
        assertEquals(GameCompatibility.UNKNOWN, GameCompatibility.fromStorage(null))
        assertEquals(GameCompatibility.UNKNOWN, GameCompatibility.fromStorage("unknown"))
        assertEquals(GameCompatibility.UNKNOWN, GameCompatibility.fromStorage("partly-working"))
    }

    @Test
    fun supportedManualResultsRoundTripThroughTheirStoredValue() {
        listOf(GameCompatibility.WORKING, GameCompatibility.NOT_WORKING).forEach { status ->
            assertEquals(status, GameCompatibility.fromStorage(status.storageValue))
        }
        assertEquals(GameCompatibility.UNKNOWN, GameCompatibility.fromStorage(null))
    }

    @Test
    fun onlyThreeStatusesAreSelectable() {
        assertEquals(
            listOf("Unknown", "Working", "Not working"),
            GameCompatibility.entries.map { it.label }
        )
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
