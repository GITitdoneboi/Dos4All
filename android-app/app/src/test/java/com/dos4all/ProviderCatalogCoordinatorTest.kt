package com.dos4all

import java.util.ArrayDeque
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCatalogCoordinatorTest {
    private class QueueExecutor : Executor {
        private val tasks = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            tasks.addLast(command)
        }

        fun runNext() {
            tasks.removeFirst().run()
        }

        fun runAll() {
            while (tasks.isNotEmpty()) runNext()
        }
    }

    @Test
    fun onlyLatestRequestPublishesItsResult() {
        val worker = QueueExecutor()
        val callbacks = QueueExecutor()
        val gate = ProviderRequestGate()
        val coordinator = ProviderCatalogCoordinator(worker, callbacks)
        val received = mutableListOf<String>()

        coordinator.submit(gate, { "older" }, { received += it }) { throw it }
        coordinator.submit(gate, { "newer" }, { received += it }) { throw it }

        worker.runAll()
        callbacks.runAll()

        assertEquals(listOf("newer"), received)
    }

    @Test
    fun invalidatedRequestDoesNotPublishSuccessOrFailure() {
        val worker = QueueExecutor()
        val callbacks = QueueExecutor()
        val gate = ProviderRequestGate()
        val coordinator = ProviderCatalogCoordinator(worker, callbacks)
        val received = mutableListOf<String>()

        coordinator.submit<String>(
            gate,
            load = { throw IllegalStateException("late failure") },
            onSuccess = { value -> received.add(value); Unit },
            onFailure = { error -> received.add(error.message.orEmpty()); Unit }
        )
        gate.invalidate()

        worker.runAll()
        callbacks.runAll()

        assertTrue(received.isEmpty())
    }

    @Test
    fun staleProgressIsSuppressedAfterAReplacementRequest() {
        val worker = QueueExecutor()
        val callbacks = QueueExecutor()
        val gate = ProviderRequestGate()
        val coordinator = ProviderCatalogCoordinator(worker, callbacks)
        val progress = mutableListOf<Int>()
        val results = mutableListOf<String>()

        coordinator.submitWithProgress(
            gate,
            load = { report ->
                report(10)
                "old"
            },
            onProgress = { progress.add(it); Unit },
            onSuccess = { results.add(it); Unit },
            onFailure = { throw it }
        )
        worker.runNext()
        coordinator.submit(gate, { "new" }, { results.add(it); Unit }) { throw it }
        worker.runAll()
        callbacks.runAll()

        assertTrue(progress.isEmpty())
        assertEquals(listOf("new"), results)
    }

    @Test
    fun currentProgressAndResultAreDeliveredOnCallbackExecutor() {
        val worker = QueueExecutor()
        val callbacks = QueueExecutor()
        val gate = ProviderRequestGate()
        val coordinator = ProviderCatalogCoordinator(worker, callbacks)
        val received = mutableListOf<String>()

        coordinator.submitWithProgress(
            gate,
            load = { report ->
                report(25)
                "loaded"
            },
            onProgress = { received.add("progress:$it"); Unit },
            onSuccess = { received.add("result:$it"); Unit },
            onFailure = { throw it }
        )

        worker.runAll()
        assertTrue(received.isEmpty())
        callbacks.runAll()

        assertEquals(listOf("progress:25", "result:loaded"), received)
    }

    @Test
    fun closeSuppressesQueuedCallbacks() {
        val worker = QueueExecutor()
        val callbacks = QueueExecutor()
        val gate = ProviderRequestGate()
        val coordinator = ProviderCatalogCoordinator(worker, callbacks)
        var delivered = false

        coordinator.submit(gate, { "loaded" }, { delivered = true; Unit }) { throw it }
        worker.runAll()
        coordinator.close()
        callbacks.runAll()

        assertFalse(delivered)
    }

    @Test
    fun rejectedWorkerSubmissionInvalidatesItsGeneration() {
        val gate = ProviderRequestGate()
        val rejection = Executor { throw IllegalStateException("executor stopped") }
        val coordinator = ProviderCatalogCoordinator(rejection, Executor { it.run() })

        try {
            coordinator.submit(gate, { "unreachable" }, {}, { throw it })
        } catch (_: IllegalStateException) {
            // Expected: a stopped worker must not leave its generation current.
        }

        assertFalse(gate.isCurrent(1))
    }
}
