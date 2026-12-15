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
        extension: String = "zip",
        file: String = """{"name":"textinv.zip","sha1":"db23e788dc0a1f25936c37482f5d4d9fdd18375c"}""",
        extra: String = ""
    ) = """{"metadata":{"identifier":"$identifier","mediatype":"software","emulator":"$emulator",
          "emulator_ext":"$extension","emulator_start":"$start"$extra},"files":[$file]}"""

    @Test
    fun acceptsPublicDosboxZipUsingItsOwnChecksumAndStartup() {
        val result = ArchiveReleaseResolver.resolve("textinv", metadata())
            as ArchiveCompatibility.Playable
        assertEquals("https://archive.org/download/textinv/textinv.zip", result.release.downloadUrl)
        assertEquals("db23e788dc0a1f25936c37482f5d4d9fdd18375c", result.release.sha1)
        assertEquals("https://archive.org/details/textinv", result.release.sourceUrl)
        assertTrue(result.release.dosboxConf.endsWith("textinv\n"))
        val nested = ArchiveReleaseResolver.resolve(
            "sample",
            metadata(
                identifier = "sample",
                start = "C:\\\\GAME\\\\RUN.EXE -demo",
                file = """{"name":"Sample.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":"100"}"""
            )
        ) as ArchiveCompatibility.Playable
        assertTrue(nested.release.dosboxConf.endsWith("cd \\GAME\nRUN.EXE -demo\n"))
        val otherTitle = ArchiveReleaseResolver.resolve(
            "unverified",
            metadata(identifier = "unverified", start = "GAME.EXE", file = """{"name":"game.zip","sha1":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"}""")
        )
        assertTrue(otherTitle is ArchiveCompatibility.Playable)
    }

    @Test
    fun startsNestedGamesInTheirOwnDirectorySoRelativeMusicAndDataAreFound() {
        for ((start, expected) in listOf(
            "SPIN/SPIN.EXE" to "cd \\SPIN\nSPIN.EXE\n",
            "GAMES/SPIN/SPIN.EXE -demo 22000" to "cd \\GAMES\\SPIN\nSPIN.EXE -demo 22000\n",
            "SPIN.EXE -demo 22000" to "c:\nSPIN.EXE -demo 22000\n"
        )) {
            val result = ArchiveReleaseResolver.resolve("textinv", metadata(start = start))
                as ArchiveCompatibility.Playable
            assertTrue(result.release.dosboxConf, result.release.dosboxConf.endsWith(expected))
        }
    }

    @Test
    fun rejectsRestrictedUnsupportedAndAmbiguousArchivesWithoutARightsGate() {
        val cases = listOf(
            metadata(file = ""),
            metadata(file = """{"name":"textinv.zip","private":"true","sha1":"db23e788dc0a1f25936c37482f5d4d9fdd18375c"}"""),
            metadata(file = """{"name":"textinv.zip"}"""),
            metadata(identifier = "other"),
            metadata(emulator = "scummvm"),
            metadata(start = "_emulator.zip"),
            metadata(start = "D:\\\\runapp SETUP.exe"),
            metadata(extra = ""","dosbox_drive_d":"external.zip""""),
            metadata(extension = "iso"),
            """{"is_dark":true}""",
            """{"nodownload":1}""",
            metadata(extra = ""","access-restricted-item":"true""""),
            metadata(file = """{"name":"textinv.zip","sha1":"db23e788dc0a1f25936c37482f5d4d9fdd18375c","restricted":"1"}"""),
            metadata(file = """{"name":"textinv.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":"${512L * 1024 * 1024 + 1}"}"""),
            "{}"
        )
        cases.forEach { payload ->
            val result = ArchiveReleaseResolver.resolve("textinv", payload)
            assertTrue(payload, result is ArchiveCompatibility.Unavailable)
            assertFalse(
                payload,
                (result as ArchiveCompatibility.Unavailable).reason.contains("independently verified")
            )
        }
        val drive = ArchiveReleaseResolver.resolve("textinv", metadata(start = "D:\\\\GAME.EXE"))
        assertTrue((drive as ArchiveCompatibility.Unavailable).reason.contains("additional DOS drive"))
        val indexed = ArchiveReleaseResolver.resolve(
            "textinv",
            metadata(extra = ""","noindex":"true"""")
        )
        assertTrue(indexed is ArchiveCompatibility.Playable)
        val large = ArchiveReleaseResolver.resolve("textinv",
            metadata(file = """{"name":"large.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":"${64L * 1024 * 1024 + 1}"}"""))
        assertTrue(large is ArchiveCompatibility.Playable)
        assertThrows(IOException::class.java) { ArchiveReleaseResolver.resolve("textinv", "{") }
    }

    @Test
    fun multipleUsableZipsAreChoicesWhileUnusableZipsStayExcluded() {
        val result = ArchiveReleaseResolver.resolve(
            "textinv",
            metadata(file = """
                {"name":"two.zip","sha1":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","size":"20"},
                {"name":"one.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":"10"},
                {"name":"secret.zip","private":"true","sha1":"cccccccccccccccccccccccccccccccccccccccc"},
                {"name":"huge.zip","sha1":"dddddddddddddddddddddddddddddddddddddddd","size":"${512L * 1024 * 1024 + 1}"}
            """.trimIndent())
        ) as ArchiveCompatibility.ChooseZip
        assertEquals(listOf("one.zip", "two.zip"), result.choices.map { it.fileName })
        assertEquals(2, result.omitted)
        assertEquals(10L, result.choices[0].sizeBytes)
        val onlyValid = ArchiveReleaseResolver.resolve(
            "textinv",
            metadata(file = """
                {"name":"play.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
                {"name":"broken.zip"}
            """.trimIndent())
        )
        assertTrue(onlyValid is ArchiveCompatibility.Playable)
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
        val digest = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
        val release = ArchiveRelease("item", "game.zip", digest, "game", "https://archive.org/details/item")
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
