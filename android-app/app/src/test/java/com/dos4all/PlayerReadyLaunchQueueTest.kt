package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerReadyLaunchQueueTest {
    @Test
    fun pendingTargetDispatchesOnceWhenPlayerBecomesReady() {
        val queue = PlayerReadyLaunchQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.submit("provider-game", playerReady = false, dispatched::add)
        assertTrue(dispatched.isEmpty())

        queue.dispatchPending(dispatched::add)
        queue.dispatchPending(dispatched::add)

        assertEquals(listOf("provider-game"), dispatched)
    }

    @Test
    fun readyPlayerDispatchesImmediately() {
        val queue = PlayerReadyLaunchQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.submit("provider-game", playerReady = true, dispatched::add)

        assertEquals(listOf("provider-game"), dispatched)
    }

    @Test
    fun newerPendingTargetReplacesOlderTarget() {
        val queue = PlayerReadyLaunchQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.submit("older-game", playerReady = false, dispatched::add)
        queue.submit("newer-game", playerReady = false, dispatched::add)
        queue.dispatchPending(dispatched::add)

        assertEquals(listOf("newer-game"), dispatched)
    }

    @Test
    fun clearPreventsPendingTargetFromDispatching() {
        val queue = PlayerReadyLaunchQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.submit("provider-game", playerReady = false, dispatched::add)
        queue.clear()
        queue.dispatchPending(dispatched::add)

        assertTrue(dispatched.isEmpty())
    }

    @Test
    fun readySubmissionReplacesAndDispatchesInsteadOfRetainingOldPendingTarget() {
        val queue = PlayerReadyLaunchQueue<String>()
        val dispatched = mutableListOf<String>()

        queue.submit("older-game", playerReady = false, dispatched::add)
        queue.submit("newer-game", playerReady = true, dispatched::add)
        queue.dispatchPending(dispatched::add)

        assertEquals(listOf("newer-game"), dispatched)
    }
}
