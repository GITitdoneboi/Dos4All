package com.dos4all

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProviderInstallCoordinatorTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun installsProviderPackageAndDeletesTemporarySource() {
        val root = temporaryFolder.newFolder("install")
        val source = zipFile(root, "download.zip")
        val catalog = MemoryCatalog()
        val coordinator = ProviderInstallCoordinator(
            InstalledGameInstaller(File(root, "installed"), catalog)
        )
        val progress = mutableListOf<Pair<Long, Long>>()
        var approvals = 0
        var packageReady = 0

        val installed = coordinator.install(
            id = "provider:game",
            title = "Provider Game",
            sourceLabel = "Test Provider",
            load = { onProgress, _, approve ->
                onProgress(10, 20)
                assertTrue(approve(HostedArchiveLoader.LargeDownloadWarning(20, 20)))
                ProviderInstallPackage(source, "[autoexec]\nGAME.COM", deleteAfterUse = true)
            },
            isCancelled = { false },
            onProgress = { loaded, total -> progress += loaded to total },
            approveLargeDownload = {
                approvals++
                true
            },
            onPackageReady = { packageReady++ }
        )

        assertNotNull(installed)
        assertEquals("provider:game", installed!!.id)
        assertEquals(listOf(10L to 20L), progress)
        assertEquals(1, approvals)
        assertEquals(1, packageReady)
        assertFalse(source.exists())
        assertTrue(File(File(root, "installed"), installed.fileName).isFile)
        assertEquals(listOf(installed), catalog.all())
    }

    @Test
    fun cancellationAfterAcquisitionSkipsInstallAndStillDeletesTemporarySource() {
        val root = temporaryFolder.newFolder("cancel")
        val source = zipFile(root, "temporary.zip")
        val catalog = MemoryCatalog()
        val coordinator = ProviderInstallCoordinator(
            InstalledGameInstaller(File(root, "installed"), catalog)
        )
        var packageReady = 0

        val result = coordinator.install(
            id = "provider:cancelled",
            title = "Cancelled Game",
            sourceLabel = "Test Provider",
            load = { _, _, _ ->
                ProviderInstallPackage(source, "[autoexec]\nGAME.COM", deleteAfterUse = true)
            },
            isCancelled = { true },
            onProgress = { _, _ -> },
            approveLargeDownload = { true },
            onPackageReady = { packageReady++ }
        )

        assertNull(result)
        assertEquals(0, packageReady)
        assertFalse(source.exists())
        assertTrue(catalog.all().isEmpty())
        assertFalse(File(root, "installed").exists())
    }

    @Test
    fun cachedProviderSourceIsRetainedWhenDeleteAfterUseIsFalse() {
        val root = temporaryFolder.newFolder("cached")
        val source = zipFile(root, "cached.zip")
        val coordinator = ProviderInstallCoordinator(
            InstalledGameInstaller(File(root, "installed"), MemoryCatalog())
        )

        val installed = coordinator.install(
            id = "provider:cached",
            title = "Cached Game",
            sourceLabel = "Test Provider",
            load = { _, _, _ ->
                ProviderInstallPackage(source, "[autoexec]\nGAME.COM")
            },
            isCancelled = { false },
            onProgress = { _, _ -> },
            approveLargeDownload = { true },
            onPackageReady = {}
        )

        assertNotNull(installed)
        assertTrue(source.isFile)
    }

    @Test
    fun installFailureStillDeletesTemporaryProviderSource() {
        val root = temporaryFolder.newFolder("failure")
        val source = File(root, "invalid.zip").apply { writeText("not a zip") }
        val coordinator = ProviderInstallCoordinator(
            InstalledGameInstaller(File(root, "installed"), MemoryCatalog())
        )

        try {
            coordinator.install(
                id = "provider:invalid",
                title = "Invalid Game",
                sourceLabel = "Test Provider",
                load = { _, _, _ ->
                    ProviderInstallPackage(source, "[autoexec]\nGAME.COM", deleteAfterUse = true)
                },
                isCancelled = { false },
                onProgress = { _, _ -> },
                approveLargeDownload = { true },
                onPackageReady = {}
            )
            throw AssertionError("Expected an invalid provider package to fail installation")
        } catch (_: IOException) {
            // Expected: cleanup is still required when installation fails.
        }

        assertFalse(source.exists())
    }

    private fun zipFile(directory: File, name: String): File =
        File(directory, name).apply {
            ZipOutputStream(outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry(".jsdos/dosbox.conf"))
                zip.write("[autoexec]\n".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("GAME.COM"))
                zip.write(byteArrayOf(0xCD.toByte(), 0x20))
                zip.closeEntry()
            }
        }

    private class MemoryCatalog : InstalledGameCatalog {
        private val games = mutableListOf<InstalledGame>()
        override fun all(): List<InstalledGame> = games.toList()
        override fun find(id: String): InstalledGame? = games.firstOrNull { it.id == id }
        override fun add(game: InstalledGame) {
            games.removeAll { it.id == game.id }
            games += game
        }
        override fun remove(id: String) {
            games.removeAll { it.id == id }
        }
    }
}
