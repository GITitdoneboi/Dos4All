package com.dos4all

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal class HostedArchiveLoader(
    private val cacheDir: File,
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    }
) {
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
        private const val MAX_BYTES = 64 * 1024 * 1024
    }
}
