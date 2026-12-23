package com.dos4all

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipFile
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
    fun writesParentDirectoriesBeforeNestedFilesForEmulatorExtraction() {
        val output = ByteArrayOutputStream()
        JsDosBundleWriter.write(
            ByteArrayInputStream(zip("GAME/GAME.EXE" to byteArrayOf(1), "__MACOSX/GAME/._DATA" to byteArrayOf(2))),
            "[autoexec]\nGAME\\GAME.EXE",
            output
        )
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
            while (true) names.add((zip.nextEntry ?: break).name)
        }

        assertEquals(
            listOf("GAME/", "GAME/GAME.EXE", "__MACOSX/", "__MACOSX/GAME/", "__MACOSX/GAME/._DATA",
                ".jsdos/", ".jsdos/dosbox.conf"),
            names
        )
    }

    @Test
    fun repairsOnlyGeneratedArchiveStartupAndKeepsMusicAndSaves() {
        val directory = temporaryFolder.newFolder("installed")
        val saves = temporaryFolder.newFolder("saves")
        val save = File(saves, "spin.sav").apply { writeText("keep-save") }
        val installer = InstalledGameInstaller(directory, MemoryInstalledCatalog())
        val original = installer.install(
            "internet-archive:spin", "SPIN", "Internet Archive",
            zip("SPIN/SPIN.EXE" to byteArrayOf(1), "SPIN/SONG.MOD" to byteArrayOf(2, 3)),
            "[autoexec]\n@echo off\nmount c .\nc:\nSPIN\\SPIN.EXE"
        )
        val repaired = installer.prepareForLaunch(original)
        val entries = readZip(File(directory, repaired.fileName).readBytes())
        assertEquals("[autoexec]\n@echo off\nmount c .\nc:\ncd \\SPIN\nSPIN.EXE",
            entries.getValue(".jsdos/dosbox.conf").toString(Charsets.UTF_8))
        assertEquals(listOf<Byte>(2, 3), entries.getValue("SPIN/SONG.MOD").toList())
        assertEquals("keep-save", save.readText())
        assertEquals(repaired, installer.prepareForLaunch(repaired))

        val custom = "[sblaster]\nsbtype=sb16\n[autoexec]\nSPIN\\SPIN.EXE /music"
        val customized = installer.install(
            "internet-archive:custom", "Custom", "Internet Archive",
            zip("SPIN/SPIN.EXE" to byteArrayOf(1)), custom
        )
        assertEquals(customized, installer.prepareForLaunch(customized))
        assertEquals(custom, readZip(File(directory, customized.fileName).readBytes())
            .getValue(".jsdos/dosbox.conf").toString(Charsets.UTF_8))
    }

    @Test
    fun mountsCueAfterSwitchingToTheMountedCDrive() {
        val directory = temporaryFolder.newFolder("cue-installed")
        val installer = InstalledGameInstaller(directory, MemoryInstalledCatalog())
        val original = installer.install(
            "internet-archive:astrock-test", "Astrock test", "Internet Archive",
            zip(
                "CD/DISC.CUE" to "FILE \"DISC.BIN\" BINARY\nTRACK 01 MODE1/2352\nINDEX 01 00:00:00\n".toByteArray(),
                "CD/DISC.BIN" to byteArrayOf(1, 2, 3),
                "ASTRODOS/ASTRODOS.EXE" to byteArrayOf(4, 5, 6)
            ),
            "[autoexec]\n@echo off\nmount c .\nc:\ncd ASTRODOS\nASTRODOS\nexit"
        )

        val prepared = installer.prepareForLaunch(original)
        val configuration = ZipFile(File(directory, prepared.fileName)).use { archive ->
            archive.getInputStream(archive.getEntry(JsDosBundleWriter.CONFIG_PATH)).reader().readText()
        }
        assertEquals(
            "[autoexec]\n@echo off\nmount c .\nc:\nimgmount d \"CD/DISC.CUE\" -t cdrom\ncd ASTRODOS\nASTRODOS\nexit",
            configuration
        )
        assertEquals(prepared, installer.prepareForLaunch(prepared))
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
    fun cancelledFileInstallAndStagingLeaveNoPublishedBundle() {
        val source = temporaryFolder.newFile("game.zip").apply {
            writeBytes(zip("GAME.EXE" to ByteArray(32 * 1024)))
        }
        val installed = temporaryFolder.newFolder("cancelled-install")
        val sessions = temporaryFolder.newFolder("cancelled-session")
        val catalog = MemoryInstalledCatalog()
        val installer = InstalledGameInstaller(installed, catalog)
        assertThrows(IOException::class.java) {
            installer.install("test:game", "Game", "Test", source, "[autoexec]\nGAME.EXE",
                isCancelled = { true })
        }
        assertTrue(catalog.all().isEmpty())
        assertEquals(0, installed.listFiles()!!.size)
        assertThrows(IOException::class.java) {
            SessionBundleStaging(sessions).stage(source, "[autoexec]\nGAME.EXE", "session-1.jsdos",
                isCancelled = { true })
        }
        assertEquals(0, sessions.listFiles()!!.size)
    }

    @Test
    fun installsAndStagesFileBackedArchivesWithoutChangingSource() {
        val directory = temporaryFolder.newFolder("file-installed")
        val sessions = temporaryFolder.newFolder("file-sessions")
        val source = temporaryFolder.newFile("game.zip")
        val original = zip("GAME.EXE" to byteArrayOf(1, 2, 3))
        source.writeBytes(original)
        val installer = InstalledGameInstaller(directory, MemoryInstalledCatalog())
        val installed = installer.install("game", "Game", "Source", source, "[autoexec]\nGAME.EXE")
        val staged = SessionBundleStaging(sessions).stage(source, "[autoexec]\nGAME.EXE", "session-1.jsdos")
        assertEquals(original.toList(), source.readBytes().toList())
        for (file in listOf(File(directory, installed.fileName), staged)) {
            val entries = readZip(file.readBytes())
            assertEquals(listOf<Byte>(1, 2, 3), entries.getValue("GAME.EXE").toList())
            assertEquals("[autoexec]\nGAME.EXE", entries.getValue(".jsdos/dosbox.conf").toString(Charsets.UTF_8))
        }
    }

    @Test
    fun stagesGameDataAboveTheOld256MiBLimit() {
        val source = temporaryFolder.newFile("large-game.zip")
        val chunk = ByteArray(64 * 1024)
        val chunks = 4097
        ZipOutputStream(source.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("GAME.DAT"))
            repeat(chunks) { zip.write(chunk) }
            zip.closeEntry()
        }
        val staged = SessionBundleStaging(temporaryFolder.newFolder("large-session"))
            .stage(source, "[autoexec]\nGAME.EXE", "session-1.jsdos")
        ZipFile(staged).use { zip ->
            assertEquals(chunks.toLong() * chunk.size, zip.getEntry("GAME.DAT").size)
            assertEquals("[autoexec]\nGAME.EXE",
                zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText())
        }
    }

    @Test
    fun stagesLargeCueReferencedDiscImageOutsideTheJsDosZip() {
        val source = temporaryFolder.newFile("large-cd.zip")
        val chunk = ByteArray(1024 * 1024)
        val imageBytes = 65L * 1024 * 1024
        ZipOutputStream(source.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("GAME/CD/disc.cue"))
            zip.write("FILE \"cd.BIN\" BINARY\nTRACK 01 MODE1/2352\nINDEX 01 00:00:00\n".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("GAME/CD/cd.BIN"))
            repeat((imageBytes / chunk.size).toInt()) { zip.write(chunk) }
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("GAME/START.EXE"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        val sessions = temporaryFolder.newFolder("large-cd-session")
        val staged = SessionBundleStaging(sessions).stage(
            source, "[autoexec]\nimgmount d GAME/CD/disc.cue -t cdrom", "session-1.jsdos")

        ZipFile(staged).use { zip ->
            assertEquals(null, zip.getEntry("GAME/CD/cd.BIN"))
            assertTrue(zip.getEntry("GAME/CD/disc.cue") != null)
            assertEquals(3L, zip.getEntry("GAME/START.EXE").size)
        }
        val sidecarDirectory = File(sessions, "session-1.jsdos.large")
        val sidecar = File(sidecarDirectory, "large-0000.bin")
        val manifest = File(sessions, "session-1.jsdos.large-files.json").readText()
        assertEquals(imageBytes, sidecar.length())
        assertTrue(manifest.contains("GAME/CD/cd.BIN"))
        assertTrue(manifest.contains("large-0000.bin"))
        assertTrue(manifest.contains(imageBytes.toString()))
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

    @Test
    fun artworkBackfillsOldInstallsAndSurvivesRestartUntilExpiredOrRemoved() {
        val directory = temporaryFolder.newFolder("installed")
        val saves = temporaryFolder.newFolder("saves")
        val save = File(saves, "save.dat").apply { writeText("keep") }
        var stored = "[]"
        fun catalog() = InstalledGameLibrary({ stored }, { stored = it })
        val first = InstalledGameInstaller(directory, catalog())
        val game = first.install(
            "internet-archive:old", "Old install", "Internet Archive",
            zip("GAME.EXE" to byteArrayOf(1)), "[autoexec]\nGAME.EXE\n"
        )
        assertEquals(null, first.readArtwork(game, now = 100))
        val artwork = byteArrayOf(1, 2, 3)
        assertTrue(first.saveArtwork(game, artwork, expiresAt = 200, now = 100))

        val restarted = InstalledGameInstaller(directory, catalog())
        assertEquals(artwork.toList(), restarted.readArtwork(game, now = 199)!!.bytes.toList())
        assertEquals(null, restarted.readArtwork(game, now = 200))
        assertTrue(restarted.saveArtwork(game, byteArrayOf(4), expiresAt = 300, now = 200))
        restarted.remove(game.id)

        assertEquals(null, restarted.readArtwork(game, now = 201))
        assertFalse(restarted.saveArtwork(game, artwork, expiresAt = 300, now = 201))
        assertEquals("keep", save.readText())
    }

    @Test
    fun artworkRejectsExpiredAndOversizedDataWithoutDamagingGame() {
        val directory = temporaryFolder.newFolder("installed")
        val installer = InstalledGameInstaller(directory, MemoryInstalledCatalog())
        val game = installer.install(
            "classicdosgames:demo", "Demo", "RGB Classic Games",
            zip("GAME.COM" to byteArrayOf(1)), "[autoexec]\nGAME.COM\n"
        )
        assertThrows(IOException::class.java) {
            installer.saveArtwork(game, byteArrayOf(1), expiresAt = 100, now = 100)
        }
        assertThrows(IOException::class.java) {
            installer.saveArtwork(game, ByteArray(2 * 1024 * 1024 + 1), expiresAt = 200, now = 100)
        }
        assertTrue(installer.isComplete(game))
        assertEquals(null, installer.readArtwork(game, now = 100))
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
