package com.dos4all

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL

internal class HostedArchiveLoader(
    private val cacheDir: File,
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    }
) {
    data class LargeDownloadWarning(val expectedBytes: Long?, val downloadedBytes: Long)

    /**
     * Downloads to a caller-owned temporary file, which the caller must delete or move.
     * Callbacks run on the download thread; throwing from either callback cancels the transfer.
     */
    fun loadToFile(
        url: String,
        allowedRedirect: ((URL) -> Boolean)? = null,
        expectedBytes: Long? = null,
        warningBytes: Long = WARNING_BYTES,
        maxBytes: Long = JsdosBundleValidator.MAX_ARCHIVE_BYTES,
        approveLargeDownload: (LargeDownloadWarning) -> Boolean,
        onProgress: (loaded: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): File {
        require(warningBytes >= 0 && maxBytes > warningBytes && maxBytes <= JsdosBundleValidator.MAX_ARCHIVE_BYTES)
        if (expectedBytes != null && expectedBytes <= 0) throw IOException("The expected archive size is invalid")
        if (expectedBytes != null && expectedBytes > maxBytes) throw IOException("The online archive exceeds the 512 MiB safety limit")
        var current = URL(url)
        if (allowedRedirect != null && !allowedRedirect(current)) throw IOException("Provider URL is not allowed")
        var redirects = 0
        var approved = false
        fun checkCancelled() {
            if (Thread.currentThread().isInterrupted || isCancelled()) {
                throw InterruptedIOException("The download was cancelled")
            }
        }
        fun approve(size: Long?, downloaded: Long) {
            if (!approved) {
                checkCancelled()
                if (!approveLargeDownload(LargeDownloadWarning(size, downloaded))) {
                    throw InterruptedIOException("The large download was declined")
                }
                checkCancelled()
                approved = true
            }
        }
        if (expectedBytes != null && expectedBytes > warningBytes) approve(expectedBytes, 0)
        while (true) {
            checkCancelled()
            val connection = connectionFactory(current).apply {
                connectTimeout = 10_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
            }
            try {
                val status = connection.responseCode
                if (status in 300..399 && allowedRedirect != null) {
                    if (++redirects > 5) throw IOException("Too many provider redirects")
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Provider redirect has no destination")
                    val destination = URL(current, location)
                    if (!allowedRedirect(destination)) throw IOException("Provider redirect is not allowed")
                    current = destination
                    continue
                }
                if (status !in 200..299) throw IOException("Provider returned HTTP $status")
                val declared = connection.contentLengthLong.takeIf { it >= 0 }
                if (declared != null && declared > maxBytes) throw IOException("The online archive exceeds the 512 MiB safety limit")
                if (declared != null && declared > warningBytes) approve(declared, 0)
                val temporary = File.createTempFile("hosted-download-", ".part", cacheDir)
                try {
                    val total = declared ?: expectedBytes ?: -1
                    var loaded = 0L
                    onProgress(0, total)
                    connection.inputStream.use { input ->
                        FileOutputStream(temporary).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                checkCancelled()
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                if (count > maxBytes - loaded) throw IOException("The online archive exceeds the 512 MiB safety limit")
                                if (loaded + count > warningBytes) approve(declared ?: expectedBytes, loaded)
                                output.write(buffer, 0, count)
                                loaded += count
                                onProgress(loaded, if (total >= 0 && loaded > total) -1 else total)
                            }
                            output.fd.sync()
                        }
                    }
                    checkCancelled()
                    if (declared != null && loaded != declared) throw IOException("The downloaded archive size does not match Content-Length")
                    if (expectedBytes != null && loaded != expectedBytes) throw IOException("The downloaded archive size does not match provider metadata")
                    JsdosBundleValidator.validatePlainArchive(temporary, isCancelled)
                    checkCancelled()
                    return temporary
                } catch (error: Throwable) {
                    try {
                        java.nio.file.Files.deleteIfExists(temporary.toPath())
                    } catch (cleanup: IOException) {
                        error.addSuppressed(cleanup)
                    }
                    throw error
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    fun load(
        url: String,
        allowedRedirect: ((URL) -> Boolean)? = null,
        onProgress: (loaded: Long, total: Long) -> Unit = { _, _ -> }
    ): ByteArray {
        var current = URL(url)
        var redirects = 0
        while (true) {
            val connection = connectionFactory(current).apply {
                connectTimeout = 10_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
            }
            try {
                val status = connection.responseCode
                if (status in 300..399 && allowedRedirect != null) {
                    if (++redirects > 5) throw IOException("Too many provider redirects")
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Provider redirect has no destination")
                    val destination = URL(current, location)
                    if (!allowedRedirect(destination)) throw IOException("Provider redirect is not allowed")
                    current = destination
                    continue
                }
                if (status !in 200..299) {
                    throw IOException("Provider returned HTTP $status")
                }
                if (connection.contentLengthLong > MAX_BYTES) {
                    throw IOException("The online archive exceeds the 64 MiB limit")
                }
                val total = connection.contentLengthLong
                val output = ByteArrayOutputStream()
                onProgress(0, total)
                connection.inputStream.use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > MAX_BYTES - output.size()) {
                            throw IOException("The online archive exceeds the 64 MiB limit")
                        }
                        output.write(buffer, 0, count)
                        onProgress(output.size().toLong(), total)
                    }
                }
                val bytes = output.toByteArray()
                val temporary = File.createTempFile("hosted-validation-", ".zip", cacheDir)
                try {
                    temporary.writeBytes(bytes)
                    JsdosBundleValidator.validatePlainArchive(temporary)
                } finally {
                    if (!temporary.delete()) {
                        throw IOException("Could not remove the temporary online archive")
                    }
                }
                return bytes
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        const val WARNING_BYTES = 64L * 1024 * 1024
        private const val MAX_BYTES = 64 * 1024 * 1024
    }
}
