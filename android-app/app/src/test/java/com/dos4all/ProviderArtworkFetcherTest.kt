package com.dos4all

import com.dos4all.providers.ThumbnailDownload
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProviderArtworkFetcherTest {
    @Test
    fun routesArchiveScreenshotToArchiveProvider() {
        var requested: String? = null
        val expected = ThumbnailDownload(byteArrayOf(1, 2), 123L)
        val fetcher = ProviderArtworkFetcher(
            archiveScreenshot = { requested = it; expected },
            exoArtwork = { error("eXoDOS provider must not be called") },
            classicThumbnail = { error("Classic provider must not be called") }
        )

        val result = fetcher.fetch("archive-screenshot:game-id")

        assertEquals("game-id", requested)
        assertArrayEquals(expected.bytes, result?.bytes)
        assertEquals(expected.expiresAt, result?.expiresAt)
    }

    @Test
    fun routesExoDosArtworkToExoDosProvider() {
        var requested: String? = null
        val expected = ThumbnailDownload(byteArrayOf(3), 456L)
        val fetcher = ProviderArtworkFetcher(
            archiveScreenshot = { error("Archive provider must not be called") },
            exoArtwork = { requested = it; expected },
            classicThumbnail = { error("Classic provider must not be called") }
        )

        val result = fetcher.fetch("exodos-art:exodos:game-id")

        assertEquals("exodos:game-id", requested)
        assertArrayEquals(expected.bytes, result?.bytes)
    }

    @Test
    fun routesClassicThumbnailToClassicProvider() {
        var requested: String? = null
        val expected = ThumbnailDownload(byteArrayOf(4), null)
        val fetcher = ProviderArtworkFetcher(
            archiveScreenshot = { error("Archive provider must not be called") },
            exoArtwork = { error("eXoDOS provider must not be called") },
            classicThumbnail = { requested = it; expected }
        )

        val result = fetcher.fetch("classic-thumbnail:https://example.test/art.png")

        assertEquals("https://example.test/art.png", requested)
        assertArrayEquals(expected.bytes, result?.bytes)
        assertNull(result?.expiresAt)
    }

    @Test
    fun unknownArtworkKeyDoesNotCallAProvider() {
        val fetcher = ProviderArtworkFetcher(
            archiveScreenshot = { error("Unexpected Archive call") },
            exoArtwork = { error("Unexpected eXoDOS call") },
            classicThumbnail = { error("Unexpected Classic call") }
        )

        assertNull(fetcher.fetch("unknown:artwork"))
    }
}
