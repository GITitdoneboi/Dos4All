package com.dos4all

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal class BundleImporter(
    private val bundleDirectory: File,
    private val library: LocalGameCatalog
) {
    fun import(input: InputStream, displayName: String): LocalGame {
        if (!bundleDirectory.exists() && !bundleDirectory.mkdirs()) {
            throw IOException("Could not create the local bundle directory")
        }
        val temporary = File.createTempFile("import-", ".part", bundleDirectory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            input.use { source ->
                temporary.outputStream().buffered().use { target ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > JsdosBundleValidator.MAX_ARCHIVE_BYTES) {
                            throw IOException("The bundle exceeds the 512 MiB import limit")
                        }
                        digest.update(buffer, 0, read)
                        target.write(buffer, 0, read)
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
