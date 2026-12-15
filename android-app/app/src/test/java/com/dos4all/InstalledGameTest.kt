package com.dos4all

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InstalledGameTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun wrapsArchiveIntoJsdosAndKeepsStartupConfiguration() {
        val output = ByteArrayOutputStream()
        JsDosBundleWriter.write(
            ByteArrayInputStream(zip("GAME.EXE" to byteArrayOf(0x4D, 0x5A), ".jsdos/dosbox.conf" to "old".toByteArray())),
            "[autoexec]\nGAME.EXE\n",
            output
        )

        val entries = readZip(output.toByteArray())
        assertEquals(byteArrayOf(0x4D, 0x5A).toList(), entries.getValue("GAME.EXE").toList())
        assertEquals("[autoexec]\nGAME.EXE", entries.getValue(".jsdos/dosbox.conf").toString(Charsets.UTF_8))
    }

    @Test
    fun rejectsUnsafeArchivePathsAndLeavesNoPartialInstall() {
        val directory = temporaryFolder.newFolder("installed")
        val catalog = MemoryInstalledCatalog()
        val installer = InstalledGameInstaller(directory, catalog)

        assertThrows(IOException::class.java) {
            installer.install(
                "internet-archive:unsafe",
                "Unsafe",
                "Internet Archive",
                zip("../outside.txt" to "no".toByteArray()),
                "[autoexec]\n"
            )
        }

        assertTrue(catalog.all().isEmpty())
        assertEquals(0, directory.listFiles()?.size)
        assertFalse(File(directory.parentFile, "outside.txt").exists())
    }

    @Test
    fun installIsRestartableAndRemovalKeepsSeparateSaves() {
        val directory = temporaryFolder.newFolder("installed")
        val saves = temporaryFolder.newFolder("saves")
        File(saves, "internet-archive:demo").writeText("dos-save")
        var stored = "[]"
        val catalog = InstalledGameLibrary(loadSerialized = { stored }, saveSerialized = { stored = it })
        val installer = InstalledGameInstaller(directory, catalog)
        val first = installer.install(
            "internet-archive:demo",
            "Demo",
            "Internet Archive",
            zip("GAME.EXE" to "v1".toByteArray()),
            "[autoexec]\nGAME.EXE\n"
        )
        val replacement = installer.install(
            "internet-archive:demo",
            "Demo revised",
            "Internet Archive",
            zip("GAME.EXE" to "v2".toByteArray()),
            "[autoexec]\nGAME.EXE\n"
        )

        assertEquals(first.fileName, replacement.fileName)
        assertEquals(listOf(replacement), InstalledGameLibrary({ stored }, { stored = it }).all())
        assertEquals("v2", readZip(File(directory, replacement.fileName).readBytes()).getValue("GAME.EXE").toString(Charsets.UTF_8))
        assertTrue(installer.isComplete(replacement))

        installer.remove(replacement.id)

        assertTrue(InstalledGameLibrary({ stored }, { stored = it }).all().isEmpty())
        assertFalse(File(directory, replacement.fileName).exists())
        assertEquals("dos-save", File(saves, "internet-archive:demo").readText())
    }

    @Test
    fun failedIndexWriteDoesNotPublishANewInstall() {
        val directory = temporaryFolder.newFolder("installed")
        val catalog = object : InstalledGameCatalog {
            override fun all() = emptyList<InstalledGame>()
            override fun find(id: String) = null
            override fun add(game: InstalledGame) = throw IOException("index failed")
            override fun remove(id: String) = Unit
        }
        val installer = InstalledGameInstaller(directory, catalog)

        assertThrows(IOException::class.java) {
            installer.install(
                "classicdosgames:demo",
                "Demo",
                "RGB Classic Games",
                zip("GAME.COM" to byteArrayOf(0xCD.toByte(), 0x20)),
                "[autoexec]\nGAME.COM\n"
            )
        }

        assertEquals(0, directory.listFiles()?.count { it.isFile && !it.name.endsWith(".partial") })
    }

    @Test
    fun missingBundleIsIncompleteAndSessionStagingReplacesOlderFiles() {
        val installed = temporaryFolder.newFolder("installed")
        val sessions = temporaryFolder.newFolder("sessions")
        val catalog = MemoryInstalledCatalog()
        val installer = InstalledGameInstaller(installed, catalog)
        val game = InstalledGame("internet-archive:gone", "Gone", "Internet Archive", "missing.jsdos", 10)
        catalog.add(game)
        assertFalse(installer.isComplete(game))

        val staging = SessionBundleStaging(sessions)
        staging.stage(zip("A.EXE" to "a".toByteArray()), "[autoexec]\nA.EXE\n", "session-1.jsdos")
        staging.stage(zip("B.EXE" to "b".toByteArray()), "[autoexec]\nB.EXE\n", "session-2.jsdos")

        assertEquals(listOf("session-2.jsdos"), sessions.list()?.toList())
    }

    private class MemoryInstalledCatalog : InstalledGameCatalog {
        private val games = linkedMapOf<String, InstalledGame>()
        override fun all() = games.values.toList()
        override fun find(id: String) = games[id]
        override fun add(game: InstalledGame) {
            games[game.id] = game
        }
        override fun remove(id: String) {
            games.remove(id)
        }
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        return entries
    }
}
