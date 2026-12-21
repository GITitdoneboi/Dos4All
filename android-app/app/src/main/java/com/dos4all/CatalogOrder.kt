package com.dos4all

import java.util.Random

internal enum class CatalogOrder { RANDOM, TITLE }

internal fun catalogColumnCount(screenWidthDp: Int): Int =
    ((screenWidthDp - 48).coerceAtLeast(1) / 128).coerceIn(2, 4)

internal fun shouldLoadCatalogArtwork(index: Int, nearViewport: Boolean): Boolean =
    index < 100 || nearViewport

internal fun shouldLoadExoArtwork(nearViewport: Boolean): Boolean = nearViewport

internal fun <T> orderCatalog(
    items: List<T>,
    order: CatalogOrder,
    seed: Long,
    title: (T) -> String,
    id: (T) -> String
): List<T> {
    val ordered = items.sortedWith(compareBy<T>({ title(it).lowercase() }, { id(it) }))
    return if (order == CatalogOrder.RANDOM) {
        ordered.toMutableList().apply { java.util.Collections.shuffle(this, Random(seed)) }
    } else ordered
}
