package com.dos4all

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeDownloadApprovalTest {
    @Test
    fun requiresAnExplicitPositiveResponse() {
        assertTrue(awaitLargeDownloadApproval({ false }, { it(true) }, {}))
        assertFalse(awaitLargeDownloadApproval({ false }, { it(false) }, {}))
        assertFalse(awaitLargeDownloadApproval({ true }, { throw AssertionError("Unexpected dialog") }, {}))
    }

    @Test
    fun cancelsWaitingApprovalAndDismissesPrompt() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            val shown = CountDownLatch(1)
            val cancelled = AtomicBoolean(false)
            val dismissed = AtomicBoolean(false)
            val result = executor.submit<Boolean> {
                awaitLargeDownloadApproval(cancelled::get, { shown.countDown() }, { dismissed.set(true) })
            }
            assertTrue(shown.await(2, TimeUnit.SECONDS))
            cancelled.set(true)
            assertFalse(result.get(2, TimeUnit.SECONDS))
            assertTrue(dismissed.get())
        } finally {
            executor.shutdownNow()
        }
    }
}
