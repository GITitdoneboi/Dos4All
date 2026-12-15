package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalGameLibraryTest {
    @Test
    fun localTabCombinesImportedAndInstalledGamesAcrossFilters() {
        val imported = LocalGame("local-id", "Zebra", "local.jsdos")
        val installed = InstalledGame("internet-archive:game", "Alpha", "Internet Archive", "game.jsdos", 12)
        val state = LibraryActivityState(
            favoriteIds = setOf(imported.id, installed.id),
            recentIds = listOf(installed.id, imported.id)
        )
        fun select(filter: LibraryFilter, query: String = "", alphabetical: Boolean = false) =
            selectLibraryItems(listOf(imported), listOf(installed), state, filter, query, alphabetical)
                .map { it.id }

        assertEquals(listOf(imported.id, installed.id), select(LibraryFilter.ALL))
        assertEquals(listOf(installed.id, imported.id), select(LibraryFilter.ALL, alphabetical = true))
        assertEquals(listOf(installed.id), select(LibraryFilter.ALL, "ALP"))
        assertEquals(listOf(imported.id, installed.id), select(LibraryFilter.FAVORITES))
        assertEquals(listOf(installed.id, imported.id), select(LibraryFilter.RECENT))
        assertEquals(emptyList<String>(), select(LibraryFilter.ALL, "no match"))
    }

    @Test
    fun addDeduplicatesByIdAndRemovePersists() {
        var stored = "[]"
        fun newLibrary() = LocalGameLibrary(
            loadSerialized = { stored },
            saveSerialized = { stored = it }
        )
        val firstLibrary = newLibrary()
        val original = LocalGame("same-id", "Original", "original.jsdos")
        val replacement = LocalGame("same-id", "Replacement", "replacement.jsdos")

        firstLibrary.add(original)
        firstLibrary.add(replacement)

        assertEquals(listOf(replacement), newLibrary().all())
        newLibrary().remove("same-id")
        assertEquals(emptyList<LocalGame>(), newLibrary().all())
        assertNull(newLibrary().find("same-id"))
    }
}
