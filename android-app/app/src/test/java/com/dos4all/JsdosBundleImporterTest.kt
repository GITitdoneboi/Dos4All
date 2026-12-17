package com.dos4all

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JsdosBundleImporterTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun importsCompleteBundleAndDeduplicatesByContent() {
        val directory = temporaryFolder.newFolder("bundles")
        val catalog = MemoryCatalog()
        val importer = BundleImporter(directory, catalog)
        val bundle = createZip(
            ".jsdos/dosbox.conf" to "[autoexec]\n".toByteArray(),
            "GAME.COM" to byteArrayOf(0xCD.toByte(), 0x20)
        )

        val imported = importer.import(ByteArrayInputStream(bundle), "Test Game.jsdos")
        val duplicate = importer.import(ByteArrayInputStream(bundle), "Different Name.zip")

        assertEquals("Test Game", imported.title)
        assertEquals(imported, duplicate)
        assertEquals(listOf(imported), catalog.all())
        assertTrue(File(directory, imported.fileName).isFile)
        assertEquals(1, directory.listFiles()?.size)
    }

    @Test
    fun rejectsZipSlipPathsAndRemovesTemporaryImport() {
        val directory = temporaryFolder.newFolder("unsafe")
        val importer = BundleImporter(directory, MemoryCatalog())
        val bundle = createZip(
            ".jsdos/dosbox.conf" to ByteArray(0),
            "../outside.txt" to "unsafe".toByteArray()
        )

        assertThrows(IOException::class.java) {
            importer.import(ByteArrayInputStream(bundle), "unsafe.jsdos")
        }

        assertFalse(File(directory, "outside.txt").exists())
        assertEquals(0, directory.listFiles()?.size)
    }

    @Test
    fun reportsNonJsdosZipAsIncompatible() {
        val file = temporaryFolder.newFile("not-jsdos.zip")
        Files.write(file.toPath(), createZip("README.txt" to "not a bundle".toByteArray()))

        val error = assertThrows(IOException::class.java) {
            JsdosBundleValidator.validate(file)
        }

        assertTrue(error.message.orEmpty().contains(".jsdos/dosbox.conf"))
    }

    @Test
    fun oversizedImportRequiresApprovalAndDeclineLeavesNoPartialOrLibraryEntry() {
        val directory = temporaryFolder.newFolder("approval")
        val catalog = MemoryCatalog()
        val importer = BundleImporter(directory, catalog)
        val bundle = createZip(
            ".jsdos/dosbox.conf" to "[autoexec]\n".toByteArray(),
            "GAME.COM" to byteArrayOf(0xCD.toByte(), 0x20)
        )
        var warnings = 0
        assertThrows(InterruptedIOException::class.java) {
            importer.import(ByteArrayInputStream(bundle), "large.jsdos", warningBytes = 1) {
                warnings++
                false
            }
        }
        assertEquals(1, warnings)
        assertTrue(catalog.all().isEmpty())
        assertEquals(0, directory.listFiles()!!.size)
        val imported = importer.import(ByteArrayInputStream(bundle), "large.jsdos", warningBytes = 1) {
            warnings++
            true
        }
        assertEquals(2, warnings)
        assertEquals(listOf(imported), catalog.all())
        assertEquals(1, directory.listFiles()!!.size)
    }

    private fun createZip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private class MemoryCatalog : LocalGameCatalog {
        private val games = mutableListOf<LocalGame>()

        override fun all(): List<LocalGame> = games.toList()

        override fun find(id: String): LocalGame? = games.firstOrNull { it.id == id }

        override fun add(game: LocalGame) {
            games.removeAll { it.id == game.id }
            games += game
        }

        override fun remove(id: String) {
            games.removeAll { it.id == id }
        }
    }
}
