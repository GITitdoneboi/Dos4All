package com.dos4all

import com.dos4all.providers.InternetArchiveProvider
import com.dos4all.providers.RightsStatus
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class InternetArchiveProviderTest {
    @Test
    fun searchMapsMetadataAndKeepsRightsUnverified() {
        val response = """
            {"response":{"numFound":12,"docs":[
              {"identifier":"game-1992","title":"Game","year":1992,
               "creator":["Studio","Author"],"description":" DOS adventure ",
               "mediatype":"software","emulator":"dosbox","rights":"Freeware","licenseurl":"https://example.test/rights"},
              {"identifier":"game-1992","title":"Duplicate","mediatype":"software"},
              {"identifier":"bad/id","title":"Unsafe","mediatype":"software"},
              {"identifier":"music","title":"Not a game","mediatype":"audio"}
            ]}}
        """.trimIndent()
        var requestedUrl: URL? = null
        val provider = InternetArchiveProvider { url ->
            requestedUrl = url
            FakeConnection(url, 200, response)
        }

        val page = provider.search("  Game \"X\"  ", page = 2, pageSize = 10, year = 1992)

        assertEquals("Game \"X\"", page.query)
        assertEquals(2, page.page)
        assertEquals(1992, page.yearFilter)
        assertEquals(12, page.totalResults)
        assertEquals(1, page.entries.size)
        val entry = page.entries.single()
        assertEquals("Internet Archive", provider.displayName)
        assertEquals("game-1992", entry.id)
        assertEquals("Studio, Author", entry.creator)
        assertEquals("1992", entry.year)
        assertEquals("DOS adventure", entry.description)
        assertEquals("Freeware", entry.rightsLabel)
        assertEquals("https://example.test/rights", entry.licenseUrl)
        assertEquals("https://archive.org/details/game-1992", entry.sourceUrl)
        assertEquals(RightsStatus.UNKNOWN, entry.rightsStatus)
        assertTrue(entry.hostedDosPlayer)

        val params = requestedUrl!!.query.split("&").associate {
            val parts = it.split("=", limit = 2)
            URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()) to
                URLDecoder.decode(parts[1], StandardCharsets.UTF_8.name())
        }
        assertEquals("10", params["rows"])
        assertEquals("2", params["page"])
        assertEquals("json", params["output"])
        assertTrue(params.containsKey("fl[]"))
        assertEquals(
            "(collection:softwarelibrary_msdos_games OR collection:emulation) AND mediatype:software " +
                "AND title:\"Game \\\"X\\\"\" AND year:1992",
            params["q"]
        )
    }

    @Test
    fun browsesHostedDosGamesUsingProviderEmulatorMetadata() {
        var requestedUrl: URL? = null
        val response = """
            {"response":{"numFound":2,"docs":[
              {"identifier":"hosted","title":"Hosted","mediatype":"software","emulator":"dosbox"},
              {"identifier":"other","title":"Other","mediatype":"software"}
            ]}}
        """.trimIndent()
        val provider = InternetArchiveProvider { url ->
            requestedUrl = url
            FakeConnection(url, 200, response)
        }

        val page = provider.browseHosted(page = 2, pageSize = 10)

        assertEquals(2, page.page)
        assertTrue(page.entries[0].hostedDosPlayer)
        assertFalse(page.entries[1].hostedDosPlayer)
        assertEquals("https://archive.org/details/hosted", page.entries[0].sourceUrl)
        val decodedQuery = URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
        assertTrue(decodedQuery.contains("q=(collection:softwarelibrary_msdos_games OR collection:emulation) AND mediatype:software AND emulator:dosbox"))
        assertTrue(decodedQuery.contains("fl[]=emulator"))
    }

    @Test
    fun providerAdvertisesVerifiedReleaseAcquisitionButNotOfflineLaunch() {
        val provider = InternetArchiveProvider { error("Search must not run") }

        assertTrue(provider.capabilities.search)
        assertTrue(provider.capabilities.metadata)
        assertFalse(provider.capabilities.artwork)
        assertTrue(provider.capabilities.externalPlay)
        assertTrue(provider.capabilities.cleanPlayerLaunch)
        assertTrue(provider.capabilities.bundleAcquisition)
        assertFalse(provider.capabilities.offlineLaunch)
        assertTrue(provider.capabilities.bundleCache)
        assertTrue(provider.capabilities.verifiedReleaseRights)
    }

    @Test
    fun rejectsInvalidInputsAndReportsHttpFailures() {
        val provider = InternetArchiveProvider { url -> FakeConnection(url, 503, "") }

        assertThrows(IllegalArgumentException::class.java) {
            provider.search("  ", page = 1, pageSize = 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            provider.search("game", page = 1, pageSize = 51)
        }
        assertThrows(IllegalArgumentException::class.java) {
            provider.search("game", page = 1, pageSize = 10, year = 10_000)
        }
        val error = assertThrows(IOException::class.java) {
            provider.search("game", page = 1, pageSize = 10)
        }
        assertTrue(error.message.orEmpty().contains("HTTP 503"))
        assertThrows(IllegalArgumentException::class.java) { provider.inspect("../other") }
        val metadataError = assertThrows(IOException::class.java) { provider.inspect("game") }
        assertTrue(metadataError.message.orEmpty().contains("HTTP 503"))
    }

    private class FakeConnection(
        url: URL,
        private val status: Int,
        private val body: String
    ) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode(): Int = status
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray(StandardCharsets.UTF_8))
    }
}
