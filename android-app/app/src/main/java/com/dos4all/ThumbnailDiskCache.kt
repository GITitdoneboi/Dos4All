package com.dos4all

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal data class CachedThumbnail(val bytes: ByteArray, val expiresAt: Long)

internal class ThumbnailDiskCache(
    private val directory: File,
    private val maxBytes: Long = 128L * 1024 * 1024,
    private val maxEntryBytes: Long = 2L * 1024 * 1024,
    private val maxAgeMs: Long = 7L * 24 * 60 * 60 * 1000,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val cacheFilePattern = Regex("[0-9a-f]{64}\\.img")

    private fun fileFor(url: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(directory, "$hash.img")
    }

    @Synchronized
    fun get(url: String): CachedThumbnail? {
        val file = fileFor(url)
        if (!file.isFile) return null
        val expiresAt = file.lastModified() + maxAgeMs
        if (now() >= expiresAt || file.length() !in 1..maxEntryBytes) {
            Files.deleteIfExists(file.toPath())
            return null
        }
        return CachedThumbnail(file.readBytes(), expiresAt)
    }

    @Synchronized
    fun remove(url: String) {
        Files.deleteIfExists(fileFor(url).toPath())
    }

    @Synchronized
    fun put(url: String, bytes: ByteArray, lifetimeMs: Long = maxAgeMs) {
        if (bytes.isEmpty() || bytes.size.toLong() > maxEntryBytes || bytes.size.toLong() > maxBytes) {
            throw IOException("Thumbnail exceeds cache limits")
        }
        if (lifetimeMs !in 1..maxAgeMs) throw IOException("Invalid thumbnail cache lifetime")
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Could not create thumbnail cache directory")
        }
        val target = fileFor(url)
        val files = directory.listFiles()?.filter { it.isFile && cacheFilePattern.matches(it.name) }
            ?: throw IOException("Could not list thumbnail cache")
        var used = files.filter { it != target }.sumOf { it.length() }
        for (file in files.filter { it != target }.sortedBy { it.lastModified() }) {
            if (used + bytes.size <= maxBytes) break
            val size = file.length()
            Files.deleteIfExists(file.toPath())
            used -= size
        }
        val temp = File.createTempFile("thumbnail-", ".tmp", directory)
        try {
            temp.writeBytes(bytes)
            if (!temp.setLastModified(now() - (maxAgeMs - lifetimeMs))) {
                throw IOException("Could not timestamp cached thumbnail")
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp.toPath())
        }
    }
}
