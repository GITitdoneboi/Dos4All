package com.dos4all

import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Visible artwork overtakes queued prefetch work; active downloads are not interrupted. */
internal class PriorityArtworkExecutor(threads: Int) : ThreadPoolExecutor(
    threads, threads, 0L, TimeUnit.MILLISECONDS, PriorityBlockingQueue()
) {
    private val sequence = AtomicLong()

    override fun execute(command: Runnable) = execute(command, DEFAULT_PRIORITY)

    fun execute(command: Runnable, priority: Int) {
        super.execute(PrioritizedTask(priority, sequence.getAndIncrement(), command))
    }

    private class PrioritizedTask(
        private val priority: Int,
        private val sequence: Long,
        private val command: Runnable
    ) : Runnable, Comparable<PrioritizedTask> {
        override fun run() = command.run()
        override fun compareTo(other: PrioritizedTask): Int {
            val result = priority.compareTo(other.priority)
            return if (result != 0) result else sequence.compareTo(other.sequence)
        }
    }

    companion object {
        const val VISIBLE_PRIORITY = 0
        const val PREFETCH_PRIORITY = 1_000_000
        const val DEFAULT_PRIORITY = 2_000_000
    }
}

\n