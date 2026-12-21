package com.dos4all

import java.io.IOException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExoDosFailureLogTest {
    @Test
    fun explicitUnsupportedConfigurationIsClassified() {
        assertTrue(ExoDosFailureLog.isUnsupportedConfiguration(
            IOException("Unsupported eXoDOS configuration: cpu.core=dynamic")
        ))
        assertTrue(ExoDosFailureLog.isUnsupportedConfiguration(
            IOException("Unsupported eXoDOS batch: executable is missing")
        ))
        assertTrue(ExoDosFailureLog.isUnsupportedConfiguration(
            IOException("Unsupported eXoDOS image mount: only a CUE or ISO is supported")
        ))
    }

    @Test
    fun unsupportedMessageInCauseChainIsClassified() {
        val cause = IOException("Unsupported eXoDOS configuration: render.glshader")
        assertTrue(ExoDosFailureLog.isUnsupportedConfiguration(IllegalStateException("Preparation failed", cause)))
    }

    @Test
    fun transientAndNonCompatibilityFailuresAreNotAutoFlagged() {
        assertFalse(ExoDosFailureLog.isUnsupportedConfiguration(IOException("Internet Archive returned HTTP 503")))
        assertFalse(ExoDosFailureLog.isUnsupportedConfiguration(IOException("Connection timed out")))
        assertFalse(ExoDosFailureLog.isUnsupportedConfiguration(IOException("Requested MIDI audio is unavailable.")))
        assertFalse(ExoDosFailureLog.isUnsupportedConfiguration(IOException("The eXoDOS item is restricted or unavailable.")))
    }
}
