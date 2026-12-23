package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DosPublisherTagsTest {
    @Test fun buildsDistinctSortedPublisherOptions() {
        assertEquals(listOf("Acclaim", "Electronic Arts", "Sierra On-Line"),
            DosPublisherTags.options(listOf("Sierra On-Line", "Acclaim", "Electronic Arts", "acclaim")))
    }
    @Test fun trimsAndSplitsExplicitPublisherLists() {
        assertEquals(listOf("Acclaim", "Ocean Software", "US Gold"),
            DosPublisherTags.split("Acclaim; Ocean Software | US Gold"))
    }
    @Test fun commasInsidePublisherNamesArePreserved() {
        assertEquals(listOf("Nintendo, Co.", "US Gold"),
            DosPublisherTags.options(listOf("Nintendo, Co.", "US Gold")))
    }

    @Test fun publisherMatchIsCaseInsensitiveAndExact() {
        assertTrue(DosPublisherTags.contains("Sierra On-Line", "sierra on-line"))
        assertTrue(DosPublisherTags.contains("Acclaim; Ocean Software", "Ocean Software"))
        assertFalse(DosPublisherTags.contains("Ocean Software", "Ocean"))
        assertFalse(DosPublisherTags.contains(null, "Acclaim"))
    }
}
