package com.dos4all

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
