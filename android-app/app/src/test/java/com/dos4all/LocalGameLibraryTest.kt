package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalGameLibraryTest {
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
