package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogOrderTest {
    @Test
    fun retroidPortraitWidthUsesThreeColumns() {
        assertEquals(3, catalogColumnCount(468))
        assertEquals(2, catalogColumnCount(360))
        assertEquals(4, catalogColumnCount(600))
    }

    @Test
    fun classicAndArchivePreloadFirstHundredAndLaterArtworkNearViewport() {
        assertTrue((0 until 100).all { shouldLoadCatalogArtwork(it, false) })
        assertFalse(shouldLoadCatalogArtwork(100, false))
        assertTrue(shouldLoadCatalogArtwork(100, true))
        assertFalse(shouldLoadCatalogArtwork(199, false))
    }

    @Test
    fun exodosArtworkLoadsOnlyNearTheViewport() {
        assertFalse(shouldLoadExoArtwork(false))
        assertTrue(shouldLoadExoArtwork(true))
    }
    @Test
    fun randomOrderIsStableAndPagesCoverEveryEntryOnce() {
        val entries = (1..251).map { "Game $it" }
        fun ordered(seed: Long) = orderCatalog(entries, CatalogOrder.RANDOM, seed, { it }, { it })
        val first = ordered(42)
        assertEquals(first, ordered(42))
        assertNotEquals(first, ordered(43))
        val pages = first.chunked(100).flatten()
        assertEquals(entries.toSet(), pages.toSet())
        assertEquals(entries.size, pages.size)
    }

    @Test
    fun titleOrderUsesIdentityForEqualTitles() {
        val entries = listOf("b" to "same", "a" to "same", "c" to "Other")
        val sorted = orderCatalog(entries, CatalogOrder.TITLE, 0, { it.second }, { it.first })
        assertEquals(listOf("c", "a", "b"), sorted.map { it.first })
    }
}
