package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridNavigationTest {
    @Test
    fun rightEdgeMovesToNextRowAndLastItemStaysPut() {
        assertNull(rightEdgeTarget(0, 7, 3))
        assertEquals(3, rightEdgeTarget(2, 7, 3))
        assertEquals(6, rightEdgeTarget(5, 7, 3))
        assertEquals(6, rightEdgeTarget(6, 7, 3))
        assertEquals(3, rightEdgeTarget(3, 4, 2))
        assertEquals(1, rightEdgeTarget(0, 2, 1))
    }

    @Test
    fun invalidOrEmptyGridHasNoTarget() {
        assertNull(rightEdgeTarget(-1, 2, 2))
        assertNull(rightEdgeTarget(0, 0, 2))
        assertNull(rightEdgeTarget(2, 2, 2))
        assertNull(rightEdgeTarget(0, 2, 0))
    }
}
