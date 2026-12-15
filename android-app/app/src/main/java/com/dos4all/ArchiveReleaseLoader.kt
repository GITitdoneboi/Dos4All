package com.dos4all

import com.dos4all.providers.ArchiveRelease
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URL
import java.security.MessageDigest

internal class ArchiveReleaseLoader(
    private val cacheDir: File,
    private val hostedLoader: (File) -> HostedArchiveLoader = { HostedArchiveLoader(it) },
    private val download: (ArchiveRelease, (Long, Long) -> Unit) -> ByteArray = { release, progress ->
        HostedArchiveLoader(cacheDir).load(release.downloadUrl, ::isArchiveUrl, progress)
    }
) {
    fun loadToFile(
        release: ArchiveRelease,
        approveLargeDownload: (HostedArchiveLoader.LargeDownloadWarning) -> Boolean,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        if (!release.sha1.matches(Regex("^[0-9a-f]{40}$"))) throw IOException("The Archive checksum is invalid")
        val directory = File(cacheDir, "internet-archive")
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create the Internet Archive cache")
        val cache = File(directory, "${release.sha1}.zip")
        if (cache.isFile && cache.length() in 1..JsdosBundleValidator.MAX_ARCHIVE_BYTES &&
            (release.sizeBytes == null || cache.length() == release.sizeBytes) &&
            digest(cache, isCancelled) == release.sha1
        ) {
            JsdosBundleValidator.validatePlainArchive(cache, isCancelled)
            return cache
        }
        val temporary = hostedLoader(directory).loadToFile(
            release.downloadUrl, ::isArchiveUrl, release.sizeBytes,
            approveLargeDownload = approveLargeDownload, onProgress = onProgress, isCancelled = isCancelled
        )
        try {
            if (digest(temporary, isCancelled) != release.sha1) {
                throw IOException("Downloaded archive does not match the Archive checksum")
            }
            moveIntoPlace(temporary, cache)
            return cache
        } finally {
            java.nio.file.Files.deleteIfExists(temporary.toPath())
        }
    }

    fun load(release: ArchiveRelease, onProgress: (Long, Long) -> Unit): ByteArray {
        val directory = File(cacheDir, "internet-archive")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the Internet Archive cache")
        }
        val cache = File(directory, "${release.sha1}.zip")
        if (cache.isFile && cache.length() <= MAX_BYTES) {
            val cached = cache.readBytes()
            if (digest(cached) == release.sha1) return cached
        }
        if (cache.exists() && !cache.delete()) throw IOException("Could not remove the invalid cached archive")
        val bytes = download(release, onProgress)
        if (digest(bytes) != release.sha1) {
            throw IOException("Downloaded archive does not match the Archive checksum")
        }
        val temporary = File.createTempFile("archive-", ".part", directory)
        try {
            temporary.writeBytes(bytes)
            if (!temporary.renameTo(cache)) throw IOException("Could not store the downloaded archive")
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                throw IOException("Could not remove the temporary archive")
            }
        }
        return bytes
    }

    private fun digest(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun digest(file: File, isCancelled: () -> Boolean): String {
        val hash = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                if (Thread.currentThread().isInterrupted || isCancelled()) {
                    throw InterruptedIOException("The download was cancelled")
                }
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_BYTES = 64L * 1024 * 1024
        internal fun isArchiveUrl(url: URL): Boolean {
            val host = url.host.lowercase()
            return url.protocol == "https" && url.userInfo == null &&
                (url.port == -1 || url.port == 443) &&
                (host == "archive.org" || host.endsWith(".archive.org"))
        }
    }
}
