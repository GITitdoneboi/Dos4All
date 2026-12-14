package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryActivityStateStoreTest {
    @Test
    fun favoritesAndRecentLaunchesPersistAcrossStoreInstances() {
        var stored = "{}"
        fun newStore() = LibraryActivityStateStore(
            loadSerialized = { stored },
            saveSerialized = { stored = it }
        )
        val firstStore = newStore()

        assertTrue(firstStore.toggleFavorite("game-a"))
        firstStore.recordLaunch("game-a")
        firstStore.recordLaunch("game-b")
        firstStore.recordLaunch("game-a")

        val restored = newStore().snapshot()
        assertEquals(setOf("game-a"), restored.favoriteIds)
        assertEquals(listOf("game-a", "game-b"), restored.recentIds)
    }

    @Test
    fun removingFavoriteDoesNotRemoveRecentHistory() {
        var stored = "{}"
        val store = LibraryActivityStateStore({ stored }, { stored = it })

        store.toggleFavorite("game-a")
        store.recordLaunch("game-a")
        assertFalse(store.toggleFavorite("game-a"))

        assertEquals(emptySet<String>(), store.snapshot().favoriteIds)
        assertEquals(listOf("game-a"), store.snapshot().recentIds)
    }

    @Test
    fun rejectsBlankGameIdsAndLimitsRecentHistory() {
        var stored = "{}"
        val store = LibraryActivityStateStore({ stored }, { stored = it })

        assertThrows(IllegalArgumentException::class.java) {
            store.recordLaunch(" ")
        }
        repeat(30) { store.recordLaunch("game-$it") }

        val recents = store.snapshot().recentIds
        assertEquals(25, recents.size)
        assertEquals("game-29", recents.first())
        assertEquals("game-5", recents.last())
    }
}
