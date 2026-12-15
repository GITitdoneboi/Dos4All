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
    fun randomBrowseIsStableAndVisitsEveryResultOnce() {
        var total = 1251
        val provider = InternetArchiveProvider { url ->
            val query = URLDecoder.decode(url.query, StandardCharsets.UTF_8.name())
            val sourcePage = Regex("(?:^|&)page=(\\d+)").find(query)!!.groupValues[1].toInt()
            val first = (sourcePage - 1) * 100
            val docs = (first until minOf(first + 100, total)).joinToString(",") {
                """{"identifier":"game$it","title":"Game $it","mediatype":"software"}"""
            }
            FakeConnection(url, 200, """{"response":{"numFound":$total,"docs":[$docs]}}""")
        }
        fun browse(seed: Long): List<String> = (1..13).flatMap { page ->
            provider.browseCollection(null, "", page, 100, null,
                com.dos4all.providers.ArchiveSort.RANDOM, randomSeed = seed,
                randomTotal = if (page == 1) null else 1251).entries.map { it.id }
        }
        val first = browse(42)
        assertEquals(first, browse(42))
        assertEquals(1251, first.size)
        assertEquals((0 until 1251).map { "game$it" }.toSet(), first.toSet())
        assertTrue(first != browse(43))
        assertEquals(51, provider.browseCollection(null, "", 13, 100, null,
            com.dos4all.providers.ArchiveSort.RANDOM, randomSeed = 42, randomTotal = 1251).entries.size)
        total = 1252
        assertThrows(IOException::class.java) {
            provider.browseCollection(null, "", 2, 100, null,
                com.dos4all.providers.ArchiveSort.RANDOM, randomSeed = 42, randomTotal = 1251)
        }
    }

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
        assertTrue(params["q"]!!.startsWith("mediatype:software AND title:\"Game \\\"X\\\"\" AND year:1992 AND NOT ("))
        assertTrue(params["q"]!!.contains("access-restricted-item:true"))
        val query = URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
        assertTrue(query.contains("sort[]=downloads desc&sort[]=identifier asc"))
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
        assertTrue(decodedQuery.contains("q=mediatype:software AND emulator:dosbox"))
        assertTrue(decodedQuery.contains("sort[]=downloads desc"))
        assertTrue(decodedQuery.contains("fl[]=emulator"))
    }

    @Test
    fun providerAdvertisesVerifiedReleaseAcquisitionButNotOfflineLaunch() {
        val provider = InternetArchiveProvider { error("Search must not run") }

        assertTrue(provider.capabilities.search)
        assertTrue(provider.capabilities.metadata)
        assertTrue(provider.capabilities.artwork)
        assertTrue(provider.capabilities.externalPlay)
        assertTrue(provider.capabilities.cleanPlayerLaunch)
        assertTrue(provider.capabilities.bundleAcquisition)
        assertFalse(provider.capabilities.offlineLaunch)
        assertTrue(provider.capabilities.bundleCache)
        assertFalse(provider.capabilities.verifiedReleaseRights)
    }

    @Test
    fun rejectsInvalidInputsAndReportsHttpFailures() {
        val provider = InternetArchiveProvider { url -> FakeConnection(url, 503, "") }

        assertThrows(IllegalArgumentException::class.java) {
            provider.search("  ", page = 1, pageSize = 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            provider.search("game", page = 1, pageSize = 101)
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

    @Test
    fun collectionBrowseScopesSearchAndPreservesPageAndYear() {
        var requestedUrl: URL? = null
        val provider = InternetArchiveProvider { url ->
            requestedUrl = url
            FakeConnection(url, 200, """{"response":{"numFound":0,"docs":[]}}""")
        }
        assertEquals("softwarelibrary_msdos_games", provider.collectionIdentifier(
            "https://archive.org/details/softwarelibrary_msdos_games"
        ))
        assertEquals("textfiles", provider.collectionIdentifier(" textfiles "))
        for (invalid in listOf("../other", "..", "https://evil.test/details/games",
            "https://archive.org/details/games/extra", "https://archive.org/details/games?q=1")) {
            assertThrows(IllegalArgumentException::class.java) { provider.collectionIdentifier(invalid) }
        }
        provider.browseCollection("textfiles", "sierra", 3, 10, 1991)
        val decoded = URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
        assertTrue(decoded.contains("q=collection:textfiles AND mediatype:software AND title:\"sierra\" AND year:1991"))
        assertTrue(decoded.contains("sort[]=downloads desc"))
        assertEquals(null, provider.collectionScope(" all collections "))
        provider.browseCollection(null, "", 1, 10, null, com.dos4all.providers.ArchiveSort.TITLE)
        assertTrue(URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
            .contains("q=mediatype:software"))
        assertTrue(URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
            .contains("sort[]=titleSorter asc"))
        provider.browseCollection(null, "", 1, 100, 1985,
            com.dos4all.providers.ArchiveSort.TITLE, 1995)
        assertTrue(URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
            .contains("year:[1985 TO 1995]"))
        assertThrows(IllegalArgumentException::class.java) {
            provider.browseCollection(null, "", 1, 100, 1995,
                com.dos4all.providers.ArchiveSort.TITLE, 1985)
        }
        assertTrue(decoded.contains("page=3"))
        provider.browseCollection("softwarelibrary_msdos_games", "", 1, 10, null)
        assertTrue(URLDecoder.decode(requestedUrl!!.query, StandardCharsets.UTF_8.name())
            .contains("q=collection:softwarelibrary_msdos_games AND mediatype:software"))
        assertThrows(IllegalArgumentException::class.java) {
            provider.browseCollection("games OR mediatype:audio", "", 1, 10, null)
        }
    }

    @Test
    fun restrictedItemsAreFilteredBeforePaginationForEveryScope() {
        val requests = mutableListOf<URL>()
        val provider = InternetArchiveProvider { url ->
            requests += url
            FakeConnection(url, 200, """{"response":{"numFound":201,"docs":[
                {"identifier":"unknown-rights","title":"Game","mediatype":"software"}
            ]}}""")
        }
        assertEquals("softwarelibrary_msdos_games", InternetArchiveProvider.DEFAULT_COLLECTION)
        val first = provider.browseCollection(InternetArchiveProvider.DEFAULT_COLLECTION, "", 1, 100, null)
        val second = provider.browseCollection("another_collection", "game", 2, 100, 1991)
        val all = provider.browseCollection(provider.collectionScope(""), "", 3, 100, null)
        assertEquals(201, first.totalResults)
        assertEquals("unknown-rights", first.entries.single().id)
        assertEquals(2, second.page)
        assertEquals(3, all.page)
        requests.forEachIndexed { index, url ->
            val query = URLDecoder.decode(url.query, StandardCharsets.UTF_8.name())
            assertTrue(query.contains("page=${index + 1}"))
            assertTrue(query.contains("rows=100"))
            assertTrue(query.contains("AND NOT (access-restricted-item:true OR access-restricted-item:1"))
            assertTrue(query.contains("nodownload:true"))
            assertTrue(query.contains("is_dark:true"))
            assertTrue(query.contains("is_restricted:true"))
            assertTrue(query.contains("fl[]=access-restricted-item"))
        }
        assertTrue(URLDecoder.decode(requests[0].query, StandardCharsets.UTF_8.name())
            .contains("collection:softwarelibrary_msdos_games"))
        assertTrue(URLDecoder.decode(requests[1].query, StandardCharsets.UTF_8.name())
            .contains("collection:another_collection"))
    }

    @Test
    fun rejectsRestrictedSearchResultsIfArchiveReturnsThemDespiteFilter() {
        for ((key, value) in listOf(
            "access-restricted-item" to "\"true\"",
            "nodownload" to "1",
            "is_dark" to "true",
            "is_restricted" to "[\"false\",\"1\"]"
        )) {
            val provider = InternetArchiveProvider { url ->
                FakeConnection(url, 200, """{"response":{"numFound":1,"docs":[
                    {"identifier":"restricted","mediatype":"software","$key":$value}
                ]}}""")
            }
            val error = assertThrows(IOException::class.java) {
                provider.browseCollection(null, "", 1, 100, null)
            }
            assertTrue(error.message.orEmpty().contains("restricted item"))
        }
    }

    @Test
    fun screenshotSelectionUsesPublicScreenshotMetadataAndRejectsUnsafeRedirects() {
        val metadata = """{"files":[
            {"name":"screenshot1.png","private":"true"},
            {"name":"__ia_thumb.jpg"},
            {"name":"screenshot2_thumb.jpg"}
        ]}"""
        val requested = mutableListOf<String>()
        val provider = InternetArchiveProvider { url ->
            requested.add(url.toString())
            if (url.path.startsWith("/metadata/")) FakeConnection(url, 200, metadata)
            else FakeConnection(url, 200, "image bytes")
        }
        val image = provider.fetchScreenshot("game")!!
        assertEquals("image bytes", image.bytes.toString(StandardCharsets.UTF_8))
        assertTrue(image.expiresAt!! > System.currentTimeMillis())
        assertTrue(requested.last().endsWith("/game/screenshot2_thumb.jpg"))
        assertEquals(null, InternetArchiveProvider { url ->
            FakeConnection(url, 200, """{"files":[{"name":"__ia_thumb.jpg"}]}""")
        }.fetchScreenshot("game"))
        var restrictedRequests = 0
        val restricted = InternetArchiveProvider { url ->
            restrictedRequests++
            FakeConnection(url, 200, """{"is_restricted":"true","files":[{"name":"screenshot.jpg"}]}""")
        }
        assertEquals(null, restricted.fetchScreenshot("game"))
        assertEquals(1, restrictedRequests)
        val blocked = InternetArchiveProvider { url ->
            if (url.path.startsWith("/metadata/")) FakeConnection(url, 200, metadata)
            else object : HttpURLConnection(url) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy() = false
                override fun getResponseCode() = 302
                override fun getHeaderField(name: String?) = "https://example.test/image.jpg"
            }
        }
        assertThrows(IOException::class.java) { blocked.fetchScreenshot("game") }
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
