package com.dos4all

internal fun rightEdgeTarget(index: Int, count: Int, columns: Int): Int? {
    if (index !in 0 until count || columns < 1) return null
    if (index == count - 1) return index
    return if ((index + 1) % columns == 0) index + 1 else null
}
