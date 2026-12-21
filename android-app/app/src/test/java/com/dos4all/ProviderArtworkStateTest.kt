package com.dos4all

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderArtworkStateTest {
    @Test
    fun exposesClearLoadingWorkingPartialAndFailureLabels() {
        assertEquals("Artwork: Loading…", ProviderArtworkState.LOADING.label)
        assertEquals("Artwork: Working", ProviderArtworkState.WORKING.label)
        assertEquals("Artwork: Partly working", ProviderArtworkState.PARTLY_WORKING.label)
        assertEquals("Artwork: Not working", ProviderArtworkState.NOT_WORKING.label)
    }
}
