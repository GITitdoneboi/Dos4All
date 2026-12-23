package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DosGenreTagsTest {
    @Test fun splitsCombinedGenresIntoIndividualTags() {
        assertEquals(
            listOf("Action", "Puzzle"),
            DosGenreTags.split("Action/Puzzle")
        )
    }

    @Test fun buildsUniqueSortedOptionsAcrossCombinedGenres() {
        assertEquals(
            listOf("Action", "Puzzle", "Shooter"),
            DosGenreTags.options(listOf("Action/Puzzle", "Action/Shooter", "puzzle"))
        )
    }

    @Test fun selectingGenreMatchesAnyCombinedTag() {
        assertTrue(DosGenreTags.contains("Action/Puzzle", "Action"))
        assertTrue(DosGenreTags.contains("Action/Shooter", "Action"))
        assertTrue(DosGenreTags.contains("Action/Puzzle", "Puzzle"))
        assertFalse(DosGenreTags.contains("Action/Shooter", "Puzzle"))
        assertTrue(DosGenreTags.contains("action/puzzle", "ACTION"))
    }

    @Test fun supportsOtherMetadataSeparatorsAndIgnoresEmptyTokens() {
        assertEquals(
            listOf("Action", "Puzzle", "Shooter"),
            DosGenreTags.split("Action, Puzzle; Shooter|")
        )
        assertFalse(DosGenreTags.contains(null, "Action"))
    }
}
