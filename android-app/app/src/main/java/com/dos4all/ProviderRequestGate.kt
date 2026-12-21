package com.dos4all

import java.util.concurrent.atomic.AtomicInteger

/**
 * Generation gate for one provider request stream.
 *
 * Call [start] for each new request and [invalidate] when the stream is cancelled or
 * its owning screen/activity is leaving. A completion may update UI only while
 * [isCurrent] returns true for its captured token.
 *
 * Keep one gate per independently refreshed provider surface (e.g. Archive paging,
 * eXoDOS index and RGB Classic Games catalogue).
 */
internal class ProviderRequestGate {
    private val generation = AtomicInteger(0)

    fun start(): Int = generation.incrementAndGet()

    fun invalidate(): Int = generation.incrementAndGet()

    fun isCurrent(token: Int): Boolean = generation.get() == token
}
