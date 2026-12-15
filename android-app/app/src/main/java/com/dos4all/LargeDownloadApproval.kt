package com.dos4all

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal fun awaitLargeDownloadApproval(
    isCancelled: () -> Boolean,
    show: ((Boolean) -> Unit) -> Unit,
    dismiss: () -> Unit
): Boolean {
    val result = AtomicInteger(0)
    val finished = CountDownLatch(1)
    fun resolve(approved: Boolean) {
        if (result.compareAndSet(0, if (approved) 1 else 2)) finished.countDown()
    }
    if (isCancelled()) return false
    show(::resolve)
    try {
        while (!finished.await(200, TimeUnit.MILLISECONDS)) {
            if (isCancelled()) {
                resolve(false)
                dismiss()
                return false
            }
        }
    } catch (_: InterruptedException) {
        resolve(false)
        dismiss()
        Thread.currentThread().interrupt()
        return false
    }
    return result.get() == 1 && !isCancelled()
}
