package com.dos4all

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

private sealed interface ProviderCatalogOutcome<out T> {
    data class Success<T>(val value: T) : ProviderCatalogOutcome<T>
    data class Failure(val error: Exception) : ProviderCatalogOutcome<Nothing>
}

/**
 * Runs synchronous provider catalogue operations off the UI thread and returns
 * their results on the supplied callback executor.
 *
 * Each request captures a generation from its provider-specific [ProviderRequestGate].
 * Starting a newer request or invalidating the gate suppresses stale progress,
 * success and failure callbacks. The owner supplies and shuts down the executors.
 */
internal class ProviderCatalogCoordinator(
    private val workerExecutor: Executor,
    private val callbackExecutor: Executor
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    fun <T> submit(
        gate: ProviderRequestGate,
        load: () -> T,
        onSuccess: (T) -> Unit,
        onFailure: (Exception) -> Unit
    ): Int = submitWithProgress<T, Unit>(
        gate = gate,
        load = { _ -> load() },
        onProgress = {},
        onSuccess = onSuccess,
        onFailure = onFailure
    )

    fun <T, P> submitWithProgress(
        gate: ProviderRequestGate,
        load: (reportProgress: (P) -> Unit) -> T,
        onProgress: (P) -> Unit,
        onSuccess: (T) -> Unit,
        onFailure: (Exception) -> Unit
    ): Int {
        check(!closed.get()) { "Provider catalogue coordinator is closed." }
        val generation = gate.start()
        try {
            workerExecutor.execute {
                if (!isCurrent(gate, generation)) return@execute

                val reportProgress: (P) -> Unit = { progress ->
                    dispatchIfCurrent(gate, generation) { onProgress(progress) }
                }
                val outcome = try {
                    ProviderCatalogOutcome.Success(load(reportProgress))
                } catch (error: Exception) {
                    ProviderCatalogOutcome.Failure(error)
                }

                dispatchIfCurrent(gate, generation) {
                    when (outcome) {
                        is ProviderCatalogOutcome.Success -> onSuccess(outcome.value)
                        is ProviderCatalogOutcome.Failure -> onFailure(outcome.error)
                    }
                }
            }
        } catch (error: RuntimeException) {
            gate.invalidate()
            throw error
        }
        return generation
    }

    private fun isCurrent(gate: ProviderRequestGate, generation: Int): Boolean =
        !closed.get() && gate.isCurrent(generation)

    private fun dispatchIfCurrent(
        gate: ProviderRequestGate,
        generation: Int,
        callback: () -> Unit
    ) {
        callbackExecutor.execute {
            if (isCurrent(gate, generation)) callback()
        }
    }

    override fun close() {
        closed.set(true)
    }
}
