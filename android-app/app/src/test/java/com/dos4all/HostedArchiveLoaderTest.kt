package com.dos4all

import com.dos4all.providers.ArchiveRelease
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HostedArchiveLoaderTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun unknownLengthRequiresApprovalOnlyAfterActual512MiBBoundary() {
        val directory = temporaryFolder.newFolder()
        val threshold = 512L * 1024 * 1024
        val stream = object : InputStream() {
            private var remaining = threshold + 1
            override fun read(): Int {
                if (remaining == 0L) return -1
                remaining--
                return 0
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (remaining == 0L) return -1
                val count = minOf(length.toLong(), remaining).toInt()
                remaining -= count
                return count
            }
        }
        var warning: HostedArchiveLoader.LargeDownloadWarning? = null
        assertThrows(InterruptedIOException::class.java) {
            HostedArchiveLoader(directory) { FakeConnection(ByteArray(0), length = -1, stream = stream) }
                .loadToFile("https://example.test/game.zip", approveLargeDownload = {
                    warning = it
                    false
                })
        }
        val observed = requireNotNull(warning)
        assertEquals(threshold, observed.downloadedBytes)
        assertEquals(null, observed.expectedBytes)
        assertEquals(0, directory.listFiles()!!.size)

        var warned = false
        assertThrows(IOException::class.java) {
            HostedArchiveLoader(directory) { FakeConnection(ByteArray(0), length = threshold) }
                .loadToFile("https://example.test/game.zip", approveLargeDownload = {
                    warned = true
                    true
                })
        }
        assertFalse(warned)
    }

    @Test
    fun acceptsValidPlainArchiveAndCleansUp() {
        val directory = temporaryFolder.newFolder()
        val bytes = zip("GAME.COM")
        val connection = FakeConnection(bytes)
        val result = HostedArchiveLoader(directory) { connection }.load("https://example.test/game.zip")

        assertArrayEquals(bytes, result)
        assertEquals(0, directory.listFiles()!!.size)
        assertTrue(connection.disconnected)
    }

    @Test
    fun rejectsUnsafeAndEmptyArchivesAndCleansUp() {
        val directory = temporaryFolder.newFolder()
        for (bytes in listOf(zip("../escape"), zip(null), "invalid".toByteArray())) {
            val connection = FakeConnection(bytes)
            assertThrows(IOException::class.java) {
                HostedArchiveLoader(directory) { connection }.load("https://example.test/game.zip")
            }
            assertTrue(connection.disconnected)
            assertEquals(0, directory.listFiles()!!.size)
        }
    }

    @Test
    fun rejectsHttpErrorsAndOversizedDeclaredOrStreamedContent() {
        val directory = temporaryFolder.newFolder()
        val error = FakeConnection(ByteArray(0), status = 403)
        val declared = FakeConnection(ByteArray(0), length = 64L * 1024 * 1024 + 1)
        val streamed = FakeConnection(
            ByteArray(0),
            length = -1,
            stream = object : InputStream() {
                private var remaining = 64 * 1024 * 1024 + 1
                override fun read(): Int = if (remaining-- > 0) 0 else -1
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (remaining == 0) return -1
                    val count = minOf(length, remaining)
                    remaining -= count
                    return count
                }
            }
        )
        for (connection in listOf(error, declared, streamed)) {
            assertThrows(IOException::class.java) {
                HostedArchiveLoader(directory) { connection }.load("https://example.test/game.zip")
            }
            assertTrue(connection.disconnected)
            assertEquals(0, directory.listFiles()!!.size)
        }
    }

    @Test
    fun followsAllowedRedirectButRejectsUntrustedDestination() {
        val directory = temporaryFolder.newFolder()
        val bytes = zip("GAME.COM")
        val redirect = FakeConnection(bytes, status = 302, location = "https://node.archive.org/game.zip")
        val success = FakeConnection(bytes)
        val seen = mutableListOf<String>()
        val loader = HostedArchiveLoader(directory) { url ->
            seen += url.toString()
            if (seen.size == 1) redirect else success
        }
        assertArrayEquals(bytes, loader.load("https://archive.org/game.zip", ArchiveReleaseLoader::isArchiveUrl))
        assertEquals(2, seen.size)
        assertTrue(redirect.disconnected)
        val blocked = FakeConnection(bytes, status = 302, location = "https://evil.test/game.zip")
        assertThrows(IOException::class.java) {
            HostedArchiveLoader(directory) { blocked }
                .load("https://archive.org/game.zip", ArchiveReleaseLoader::isArchiveUrl)
        }
        assertTrue(blocked.disconnected)
    }

    @Test
    fun streamingRequiresApprovalForKnownAndUnknownLargeTransfers() {
        val directory = temporaryFolder.newFolder()
        val bytes = zip("GAME.COM")
        for (length in listOf(bytes.size.toLong(), -1L)) {
            val warnings = mutableListOf<HostedArchiveLoader.LargeDownloadWarning>()
            val progress = mutableListOf<Long>()
            val file = HostedArchiveLoader(directory) { FakeConnection(bytes, length = length) }.loadToFile(
                "https://example.test/game.zip",
                warningBytes = 1,
                approveLargeDownload = { warnings += it; true },
                onProgress = { loaded, _ -> progress += loaded }
            )
            assertArrayEquals(bytes, file.readBytes())
            assertEquals(1, warnings.size)
            assertEquals(if (length == -1L) null else length, warnings.single().expectedBytes)
            assertEquals(bytes.size.toLong(), progress.last())
            assertTrue(file.delete())
        }
    }

    @Test
    fun streamingCleansUpOnDeclineCancellationFailureAndMisleadingLength() {
        val directory = temporaryFolder.newFolder()
        val bytes = zip("GAME.COM")
        val connections = listOf(
            FakeConnection(bytes, length = -1),
            FakeConnection(bytes, length = bytes.size.toLong() - 1),
            FakeConnection(bytes, length = -1, stream = object : InputStream() {
                override fun read(): Int = throw IOException("interrupted transfer")
            })
        )
        assertThrows(InterruptedIOException::class.java) {
            HostedArchiveLoader(directory) { connections[0] }.loadToFile(
                "https://example.test/game.zip", warningBytes = 1,
                approveLargeDownload = { false }
            )
        }
        assertThrows(IOException::class.java) {
            HostedArchiveLoader(directory) { connections[1] }.loadToFile(
                "https://example.test/game.zip", warningBytes = 1,
                approveLargeDownload = { true }
            )
        }
        assertThrows(IOException::class.java) {
            HostedArchiveLoader(directory) { connections[2] }.loadToFile(
                "https://example.test/game.zip", warningBytes = 1,
                approveLargeDownload = { true }
            )
        }
        assertThrows(InterruptedIOException::class.java) {
            HostedArchiveLoader(directory) { FakeConnection(bytes) }.loadToFile(
                "https://example.test/game.zip", approveLargeDownload = { true }, isCancelled = { true }
            )
        }
        assertTrue(connections.all { it.disconnected })
        assertEquals(0, directory.listFiles()!!.size)
    }

    @Test
    fun streamingWarnsWhenActualDataExceedsMisleadingLengthAndCancelsMidTransfer() {
        val directory = temporaryFolder.newFolder()
        val bytes = zip("GAME.COM")
        var warnings = 0
        assertThrows(IOException::class.java) {
            HostedArchiveLoader(directory) { FakeConnection(bytes, length = 1) }.loadToFile(
                "https://example.test/game.zip", warningBytes = 2,
                approveLargeDownload = { warnings++; true }
            )
        }
        assertEquals(1, warnings)
        var cancelled = false
        assertThrows(InterruptedIOException::class.java) {
            HostedArchiveLoader(directory) { FakeConnection(bytes, length = -1) }.loadToFile(
                "https://example.test/game.zip", approveLargeDownload = { true },
                onProgress = { loaded, _ -> if (loaded > 0) cancelled = true },
                isCancelled = { cancelled }
            )
        }
        assertEquals(0, directory.listFiles()!!.size)
    }

    @Test
    fun knownOversizeCanBeDeclinedBeforeOpeningConnection() {
        val directory = temporaryFolder.newFolder()
        var connected = false
        assertThrows(InterruptedIOException::class.java) {
            HostedArchiveLoader(directory) { connected = true; FakeConnection(ByteArray(0)) }.loadToFile(
                "https://example.test/game.zip", expectedBytes = 5, warningBytes = 4,
                approveLargeDownload = { false }
            )
        }
        assertTrue(!connected)
        assertEquals(0, directory.listFiles()!!.size)
    }

    @Test
    fun streamingStillEnforcesArchiveSafety() {
        val directory = temporaryFolder.newFolder()
        assertThrows(IOException::class.java) {
            HostedArchiveLoader(directory) { FakeConnection(zip("../escape")) }.loadToFile(
                "https://example.test/game.zip", approveLargeDownload = { true }
            )
        }
        assertEquals(0, directory.listFiles()!!.size)
    }

    @Test
    fun approvedArchiveAbove512MiBDownloadsAndValidatesWithoutAnUpperFileSizeGate() {
        val source = temporaryFolder.newFile("large-source.zip")
        val prefix = 512L * 1024 * 1024 + 1
        RandomAccessFile(source, "rw").use { file ->
            file.seek(prefix)
            file.write(zip("GAME.COM"))
        }
        val directory = temporaryFolder.newFolder()
        var approvals = 0
        val connection = FakeConnection(ByteArray(0), length = source.length(), stream = source.inputStream())
        val result = HostedArchiveLoader(directory) { connection }.loadToFile(
            "https://example.test/large.zip", expectedBytes = source.length(),
            approveLargeDownload = {
                approvals++
                assertEquals(source.length(), it.expectedBytes)
                assertEquals(0L, it.downloadedBytes)
                true
            }
        )
        assertEquals(1, approvals)
        assertEquals(source.length(), result.length())
        JsdosBundleValidator.validatePlainArchive(result)
        assertTrue(connection.disconnected)
        assertTrue(result.delete())
    }

    @Test
    fun streamingCachePublishesOnlyVerifiedArchives() {
        val directory = temporaryFolder.newFolder()
        val bytes = zip("GAME.COM")
        val hash = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }
        val release = ArchiveRelease("item", "game.zip", hash, "run", "https://archive.org/details/item", bytes.size.toLong())
        var requests = 0
        val loader = ArchiveReleaseLoader(directory, hostedLoader = { cache ->
            HostedArchiveLoader(cache) { requests++; FakeConnection(bytes) }
        })
        val file = loader.loadToFile(release, { true })
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(file, loader.loadToFile(release, { throw AssertionError("Unexpected approval") }))
        assertEquals(1, requests)
        val badRelease = release.copy(sha1 = "a".repeat(40))
        assertThrows(IOException::class.java) { loader.loadToFile(badRelease, { true }) }
        assertEquals(listOf(file.name), file.parentFile!!.list()!!.toList())
        assertThrows(IOException::class.java) { loader.loadToFile(release.copy(sizeBytes = bytes.size.toLong() + 1), { true }) }
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(listOf(file.name), file.parentFile!!.list()!!.toList())
    }

    private fun zip(entry: String?): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            if (entry != null) {
                zip.putNextEntry(ZipEntry(entry))
                zip.write(byteArrayOf(1))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private class FakeConnection(
        bytes: ByteArray,
        private val status: Int = 200,
        private val length: Long = bytes.size.toLong(),
        private val stream: InputStream = ByteArrayInputStream(bytes),
        private val location: String? = null
    ) : HttpURLConnection(URL("https://example.test/game.zip")) {
        var disconnected = false
        override fun getResponseCode(): Int = status
        override fun getContentLengthLong(): Long = length
        override fun getInputStream(): InputStream = stream
        override fun getHeaderField(name: String): String? = if (name == "Location") location else null
        override fun disconnect() { disconnected = true }
        override fun usingProxy(): Boolean = false
        override fun connect() = Unit
    }
}
