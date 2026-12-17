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

    @Test
    fun historyKeepsTenDistinctTitlesNewestFirstAcrossRestartsAndFavoriteChanges() {
        var stored = "{}"
        val store = LibraryActivityStateStore({ stored }, { stored = it })
        repeat(30) { store.recordLaunch("provider:game-$it", "Game $it") }
        store.recordLaunch("provider:game-25", "Updated Game 25")
        store.toggleFavorite("provider:game-25")
        val restored = LibraryActivityStateStore({ stored }, { stored = it })
        val history = restored.history()
        assertEquals(10, history.size)
        assertEquals(RecentGame("provider:game-25", "Updated Game 25"), history.first())
        assertEquals(listOf(25, 29, 28, 27, 26, 24, 23, 22, 21, 20),
            history.map { it.id.substringAfterLast('-').toInt() })
        assertFalse(restored.snapshot().recentTitles.containsKey("provider:game-0"))
        restored.recordLaunch("provider:game-25")
        assertEquals(history, restored.history())
    }

    @Test
    fun historyReadsLegacyIdsWithoutTitlesAndHandlesAnEmptyLibrary() {
        var stored = "{}"
        val store = LibraryActivityStateStore({ stored }, { stored = it })
        assertTrue(store.history().isEmpty())
        stored = """{"favorites":[],"recents":["legacy-local"]}"""
        assertEquals(listOf(RecentGame("legacy-local", "legacy-local")), store.history())
        store.recordLaunch("legacy-local", "Restored title")
        assertEquals(listOf(RecentGame("legacy-local", "Restored title")), store.history())
    }
}
