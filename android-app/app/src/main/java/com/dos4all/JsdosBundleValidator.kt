package com.dos4all

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.zip.ZipFile

internal object JsdosBundleValidator {
    const val MAX_ARCHIVE_BYTES = 512L * 1024L * 1024L
    private const val MAX_EXPANDED_BYTES = 2L * 1024L * 1024L * 1024L
    private const val MAX_ENTRIES = 100_000
    private const val REQUIRED_CONFIG = ".jsdos/dosbox.conf"
    private val WINDOWS_DRIVE_PATH = Regex("^[A-Za-z]:")

    @Throws(IOException::class)
    fun validate(file: File) = validateArchive(file, requireConfig = true)

    @Throws(IOException::class)
    fun validatePlainArchive(file: File, isCancelled: () -> Boolean = { false }) =
        validateArchive(file, requireConfig = false, isCancelled = isCancelled)

    private fun validateArchive(file: File, requireConfig: Boolean, isCancelled: () -> Boolean = { false }) {
        fun checkCancelled() {
            if (Thread.currentThread().isInterrupted || isCancelled()) {
                throw InterruptedIOException("Archive validation was cancelled")
            }
        }
        checkCancelled()
        if (!file.isFile || file.length() == 0L) {
            throw IOException("The selected file is empty or unavailable")
        }
        if (file.length() > MAX_ARCHIVE_BYTES) {
            throw IOException("The bundle exceeds the 512 MiB import limit")
        }

        var entryCount = 0
        var declaredExpandedBytes = 0L
        var streamedExpandedBytes = 0L
        var hasConfig = false
        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    checkCancelled()
                    val entry = entries.nextElement()
                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        throw IOException("The bundle contains too many files")
                    }
                    validateEntryPath(entry.name)
                    if (!entry.isDirectory) {
                        if (entry.size < 0L ||
                            entry.size > MAX_EXPANDED_BYTES - declaredExpandedBytes
                        ) {
                            throw IOException("The bundle has an invalid or excessive expanded size")
                        }
                        declaredExpandedBytes += entry.size
                        var entryBytes = 0L
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                checkCancelled()
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read > MAX_EXPANDED_BYTES - streamedExpandedBytes) {
                                    throw IOException("The bundle has an excessive expanded size")
                                }
                                streamedExpandedBytes += read
                                entryBytes += read
                            }
                        }
                        if (entryBytes != entry.size) {
                            throw IOException("The bundle contains an entry with an invalid size")
                        }
                    }
                    if (!entry.isDirectory && entry.name == REQUIRED_CONFIG) {
                        hasConfig = true
                    }
                }
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("The selected file is not a valid ZIP bundle", e)
        }
        if (entryCount == 0) {
            throw IOException("The bundle contains no files")
        }
        if (requireConfig && !hasConfig) {
            throw IOException("This ZIP is not a complete js-dos bundle: missing $REQUIRED_CONFIG")
        }
    }

    private fun validateEntryPath(name: String) {
        if (name.isBlank() || name.startsWith("/") || name.startsWith("\\") ||
            name.contains('\\') || name.contains('\u0000') ||
            WINDOWS_DRIVE_PATH.containsMatchIn(name)
        ) {
            throw IOException("The bundle contains an unsafe path")
        }
        val normalized = if (name.endsWith("/")) name.dropLast(1) else name
        if (normalized.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            throw IOException("The bundle contains an unsafe path")
        }
    }
}
