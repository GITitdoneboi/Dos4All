package com.dos4all

import com.dos4all.providers.ArchiveRelease
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest

internal class ArchiveReleaseLoader(
    private val cacheDir: File,
    private val download: (ArchiveRelease, (Long, Long) -> Unit) -> ByteArray = { release, progress ->
        HostedArchiveLoader(cacheDir).load(release.downloadUrl, ::isArchiveUrl, progress)
    }
) {
    fun load(release: ArchiveRelease, onProgress: (Long, Long) -> Unit): ByteArray {
        val directory = File(cacheDir, "internet-archive")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the Internet Archive cache")
        }
        val cache = File(directory, "${release.sha256}.zip")
        if (cache.isFile && cache.length() <= MAX_BYTES) {
            val cached = cache.readBytes()
            if (digest(cached) == release.sha256) return cached
        }
        if (cache.exists() && !cache.delete()) throw IOException("Could not remove the invalid cached archive")
        val bytes = download(release, onProgress)
        if (digest(bytes) != release.sha256) {
            throw IOException("Downloaded archive does not match the verified release")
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
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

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
