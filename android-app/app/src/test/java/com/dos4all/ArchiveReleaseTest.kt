package com.dos4all

import com.dos4all.providers.ArchiveCompatibility
import com.dos4all.providers.ArchiveRelease
import com.dos4all.providers.ArchiveReleaseResolver
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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

    private fun archive(name: String, vararg entries: Pair<String, String>): java.io.File =
        folder.newFile(name).also { file ->
            ZipOutputStream(file.outputStream()).use { zip ->
                entries.forEach { (path, contents) ->
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(contents.toByteArray())
                    zip.closeEntry()
                }
            }
        }

    @Test fun resolvesPublicCompanionDriveAndRetainsCurrentGameDrive() {
        val source = metadata(start = "D:RUNAGI", extra = ""","dosbox_drive_d":"runtime/engine.zip"""")
        val helper = """{"metadata":{"identifier":"runtime"},"files":[{"name":"engine.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":"42"}]}"""
        val release = (ArchiveReleaseResolver.resolve("textinv", source) { id ->
            assertEquals("runtime", id)
            helper
        } as ArchiveCompatibility.Playable).release
        assertEquals("runtime", release.additionalDrive!!.identifier)
        assertEquals(42L, release.additionalDrive!!.sizeBytes)
        assertTrue(release.dosboxConf.endsWith("mount d DOS4DRV\nc:\nD:\\RUNAGI\n"))
        for (invalid in listOf(
            helper.replace("engine.zip", "other.zip"),
            helper.replace("\"size\":\"42\"", "\"restricted\":\"true\""),
            helper.replace("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "missing"),
            helper.replace("\"identifier\":\"runtime\"", "\"identifier\":\"different\""),
            helper.replace("\"metadata\":", "\"is_dark\":true,\"metadata\":")
        )) assertTrue(ArchiveReleaseResolver.resolve("textinv", source) { invalid } is ArchiveCompatibility.Unavailable)
        for (reference in listOf("../engine.zip", "runtime/../engine.zip", "runtime/engine.iso")) {
            assertTrue(ArchiveReleaseResolver.resolve("textinv",
                metadata(start = "D:RUNAGI", extra = ""","dosbox_drive_d":"$reference"""")) { helper } is ArchiveCompatibility.Unavailable)
        }
    }

    @Test fun combinesSafeDrivesWithoutOverwritingGameFilesOrInventingTheLauncher() {
        val game = archive("game.zip", "GAME.DAT" to "game")
        val helper = archive("helper.zip", "RUNAGI.BAT" to "C:", "DATA.TXT" to "helper")
        val target = folder.newFile("combined.zip")
        ArchiveDriveBundle.combine(game, helper, "D:\\RUNAGI\n", target)
        java.util.zip.ZipFile(target).use {
            assertEquals("game", it.getInputStream(it.getEntry("GAME.DAT")).reader().readText())
            assertEquals("helper", it.getInputStream(it.getEntry("DOS4DRV/DATA.TXT")).reader().readText())
        }
        assertThrows(IOException::class.java) {
            ArchiveDriveBundle.combine(game, helper, "D:\\MISSING\n", target)
        }
        val collision = archive("collision.zip", "dos4drv/unsafe.txt" to "bad")
        assertThrows(IOException::class.java) { ArchiveDriveBundle.combine(collision, helper, "D:\\RUNAGI\n", target) }
        val unsafe = archive("unsafe.zip", "../escape" to "bad")
        assertThrows(IOException::class.java) { ArchiveDriveBundle.combine(game, unsafe, "D:\\RUNAGI\n", target) }
        val duplicate = archive("duplicate.zip", "Runagi.bat" to "one", "RUNAGI.BAT" to "two")
        assertThrows(IOException::class.java) { ArchiveDriveBundle.combine(game, duplicate, "D:\\RUNAGI\n", target) }
    }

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
            metadata(file = """{"name":"large.zip","sha1":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","size":"${512L * 1024 * 1024 + 1}"}"""))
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
        assertEquals(listOf("huge.zip", "one.zip", "two.zip"), result.choices.map { it.fileName })
        assertEquals(1, result.omitted)
        assertEquals(10L, result.choices[1].sizeBytes)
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
