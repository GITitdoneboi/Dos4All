package com.dos4all

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRequestGateTest {
    @Test
    fun newerRequestMakesOlderCompletionStale() {
        val gate = ProviderRequestGate()
        val older = gate.start()
        val newer = gate.start()

        assertFalse(gate.isCurrent(older))
        assertTrue(gate.isCurrent(newer))
    }

    @Test
    fun invalidationCancelsCurrentRequest() {
        val gate = ProviderRequestGate()
        val token = gate.start()

        gate.invalidate()

        assertFalse(gate.isCurrent(token))
    }

    @Test
    fun independentProviderStreamsDoNotInvalidateEachOther() {
        val archive = ProviderRequestGate()
        val exodos = ProviderRequestGate()
        val archiveToken = archive.start()
        val exodosToken = exodos.start()

        archive.start()

        assertFalse(archive.isCurrent(archiveToken))
        assertTrue(exodos.isCurrent(exodosToken))
    }

    @Test
    fun tokensIncreaseAcrossInvalidationAndRestart() {
        val gate = ProviderRequestGate()
        val first = gate.start()
        val invalidated = gate.invalidate()
        val second = gate.start()

        assertTrue(invalidated > first)
        assertTrue(second > invalidated)
        assertTrue(gate.isCurrent(second))
    }
}
