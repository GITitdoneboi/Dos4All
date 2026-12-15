package com.dos4all

import com.dos4all.providers.ArchiveCompatibility
import com.dos4all.providers.ArchiveRelease
import com.dos4all.providers.ArchiveReleaseResolver
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class ArchiveReleaseTest {
    @Rule @JvmField val folder = TemporaryFolder()
    private fun metadata(
        identifier: String = "textinv",
        emulator: String = "dosbox",
        start: String = "textinv",
        file: String = """{"name":"textinv.zip","sha1":"db23e788dc0a1f25936c37482f5d4d9fdd18375c"}""",
        extra: String = ""
    ) = """{"metadata":{"identifier":"$identifier","mediatype":"software","emulator":"$emulator",
          "emulator_ext":"zip","emulator_start":"$start"$extra},"files":[$file]}"""

    @Test
    fun acceptsExactVerifiedReleaseWithSourceAndSafeStartup() {
        val result = ArchiveReleaseResolver.resolve("textinv", metadata())
            as ArchiveCompatibility.Playable
        assertEquals("https://archive.org/download/textinv/textinv.zip", result.release.downloadUrl)
        assertTrue(result.release.rightsEvidence.contains("takumar-x/textinvaders"))
        assertTrue(result.release.dosboxConf.endsWith("textinv\n"))
    }

    @Test
    fun rejectsMissingRestrictedChangedAndUnverifiedReleases() {
        val cases = listOf(
            metadata(file = ""),
            metadata(file = """{"name":"textinv.zip","private":"true"}"""),
            metadata(file = """{"name":"textinv.zip","sha1":"wrong"}"""),
            metadata(identifier = "other"),
            metadata(emulator = "scummvm"),
            metadata(start = "other"),
            metadata(extra = ""","dosbox_drive_d":"external.zip""""),
            """{"is_dark":true}""",
            """{"nodownload":1}""",
            metadata(extra = ""","access-restricted-item":"true""""),
            metadata(file = """{"name":"textinv.zip","sha1":"db23e788dc0a1f25936c37482f5d4d9fdd18375c","restricted":"1"}"""),
            "{}"
        )
        cases.forEach { payload ->
            assertTrue(payload, ArchiveReleaseResolver.resolve("textinv", payload) is ArchiveCompatibility.Unavailable)
        }
        val unknown = ArchiveReleaseResolver.resolve("unverified", metadata(identifier = "unverified"))
        assertTrue((unknown as ArchiveCompatibility.Unavailable).reason.contains("not been independently verified"))
        assertThrows(IOException::class.java) { ArchiveReleaseResolver.resolve("textinv", "{") }
    }

    @Test
    fun followsOnlySecureArchiveRedirects() {
        assertTrue(ArchiveReleaseLoader.isArchiveUrl(URL("https://dn710303.ca.archive.org/file")))
        assertTrue(ArchiveReleaseLoader.isArchiveUrl(URL("https://archive.org/file")))
        assertFalse(ArchiveReleaseLoader.isArchiveUrl(URL("http://archive.org/file")))
        assertFalse(ArchiveReleaseLoader.isArchiveUrl(URL("https://archive.org.example.test/file")))
        assertFalse(ArchiveReleaseLoader.isArchiveUrl(URL("https://archive.org:444/file")))
        assertFalse(ArchiveReleaseLoader.isArchiveUrl(URL("https://user@archive.org/file")))
    }

    @Test
    fun cacheReuseAndCorruptionAreBoundToVerifiedDigest() {
        val bytes = "verified".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val release = ArchiveRelease("item", "game.zip", digest, "game", "verified")
        val root = folder.newFolder()
        var requests = 0
        val loader = ArchiveReleaseLoader(root) { _, _ -> requests++; bytes }
        loader.load(release) { _, _ -> }
        loader.load(release) { _, _ -> }
        assertEquals(1, requests)
        val cache = root.resolve("internet-archive").resolve("$digest.zip")
        cache.writeText("modified")
        loader.load(release) { _, _ -> }
        assertEquals(2, requests)
        cache.delete()
        assertThrows(IOException::class.java) {
            ArchiveReleaseLoader(root) { _, _ -> "unexpected".toByteArray() }.load(release) { _, _ -> }
        }
        assertFalse(cache.exists())
    }
}
