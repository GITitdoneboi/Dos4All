package com.dos4all

import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThumbnailDiskCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun persistsByUrlAndExpiresWithoutTouchingOtherFiles() {
        val directory = folder.newFolder("thumbnails")
        val saves = folder.newFile("game-save").apply { writeText("save") }
        var time = 10_000L
        val cache = ThumbnailDiskCache(directory, maxAgeMs = 1_000, now = { time })
        cache.put("https://example.test/a", byteArrayOf(1, 2, 3))

        assertArrayEquals(
            byteArrayOf(1, 2, 3),
            ThumbnailDiskCache(directory, maxAgeMs = 1_000, now = { time })
                .get("https://example.test/a")?.bytes
        )
        assertNull(cache.get("https://example.test/b"))
        time += 1_000
        assertNull(cache.get("https://example.test/a"))
        assertEquals("save", saves.readText())
    }

    @Test
    fun respectsShorterProviderLifetimeAcrossInstances() {
        val directory = folder.newFolder("thumbnails")
        var time = 10_000L
        val cache = ThumbnailDiskCache(directory, maxAgeMs = 1_000, now = { time })
        cache.put("a", byteArrayOf(7), lifetimeMs = 200)
        time += 199
        assertArrayEquals(byteArrayOf(7), cache.get("a")?.bytes)
        time += 1
        assertNull(ThumbnailDiskCache(directory, maxAgeMs = 1_000, now = { time }).get("a"))
    }

    @Test
    fun evictsOldestAndRejectsOversizedEntries() {
        val directory = folder.newFolder("thumbnails")
        var time = 10_000L
        val cache = ThumbnailDiskCache(directory, maxBytes = 5, maxEntryBytes = 4, now = { time })
        cache.put("a", byteArrayOf(1, 2, 3))
        time += 10
        cache.put("b", byteArrayOf(4, 5, 6))
        assertNull(cache.get("a"))
        assertArrayEquals(byteArrayOf(4, 5, 6), cache.get("b")?.bytes)
        assertThrows(IOException::class.java) { cache.put("c", ByteArray(5)) }
        assertArrayEquals(byteArrayOf(4, 5, 6), cache.get("b")?.bytes)
    }

    @Test
    fun defaultCacheAcceptsLargeArtworkUpToTwoMiB() {
        val directory = folder.newFolder("large-thumbnails")
        val cache = ThumbnailDiskCache(directory)
        val image = ByteArray(1_500_000) { (it % 251).toByte() }

        cache.put("large-artwork", image)

        assertArrayEquals(image, cache.get("large-artwork")?.bytes)
        assertThrows(IOException::class.java) {
            cache.put("oversized-artwork", ByteArray(2 * 1024 * 1024 + 1))
        }
    }
    @Test
    fun ignoresUnrelatedFilesAndRemovesInvalidEntries() {
        val directory = folder.newFolder("thumbnails")
        val other = File(directory, "unrelated").apply { writeText("keep") }
        val cache = ThumbnailDiskCache(directory, maxBytes = 3, maxEntryBytes = 3)
        cache.put("a", byteArrayOf(1, 2, 3))
        val entry = directory.listFiles()!!.single { it.name.endsWith(".img") }
        entry.writeBytes(ByteArray(0))
        assertNull(cache.get("a"))
        assertEquals("keep", other.readText())
        cache.put("b", byteArrayOf(4, 5, 6))
        cache.remove("b")
        assertNull(cache.get("b"))
    }
}
