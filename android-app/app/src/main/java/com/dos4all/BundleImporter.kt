package com.dos4all

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.security.MessageDigest

internal class BundleImporter(
    private val bundleDirectory: File,
    private val library: LocalGameCatalog
) {
    fun import(
        input: InputStream,
        displayName: String,
        warningBytes: Long = HostedArchiveLoader.WARNING_BYTES,
        approveLargeImport: (HostedArchiveLoader.LargeDownloadWarning) -> Boolean = { false }
    ): LocalGame {
        require(warningBytes >= 0)
        if (!bundleDirectory.exists() && !bundleDirectory.mkdirs()) {
            throw IOException("Could not create the local bundle directory")
        }
        val temporary = File.createTempFile("import-", ".part", bundleDirectory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            var approved = false
            input.use { source ->
                temporary.outputStream().buffered().use { target ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (!approved && read > warningBytes - total) {
                            if (!approveLargeImport(HostedArchiveLoader.LargeDownloadWarning(null, total))) {
                                throw InterruptedIOException("The large import was declined")
                            }
                            approved = true
                        }
                        digest.update(buffer, 0, read)
                        target.write(buffer, 0, read)
                        total += read
                    }
                }
            }
            JsdosBundleValidator.validate(temporary)
            val id = digest.digest().joinToString("") { "%02x".format(it) }
            val fileName = "$id.jsdos"
            val target = File(bundleDirectory, fileName)
            val existing = library.find(id)
            if (existing != null && target.isFile) {
                temporary.delete()
                return existing
            }
            if (target.exists()) {
                temporary.delete()
            } else if (!temporary.renameTo(target)) {
                throw IOException("Could not store the imported bundle")
            }
            val title = displayName
                .substringAfterLast('/')
                .substringBeforeLast('.', missingDelimiterValue = displayName)
                .filterNot { it.isISOControl() }
                .trim()
                .ifBlank { "Untitled DOS game" }
            return LocalGame(id, title, fileName).also(library::add)
        } catch (e: Exception) {
            temporary.delete()
            throw e
        }
    }
}
