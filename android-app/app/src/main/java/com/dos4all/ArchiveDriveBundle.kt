package com.dos4all

import com.dos4all.providers.ArchiveRelease
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal object ArchiveDriveBundle {
    fun prepare(
        release: ArchiveRelease,
        cache: File,
        approve: (HostedArchiveLoader.LargeDownloadWarning) -> Boolean,
        progress: (Long, Long) -> Unit,
        cancelled: () -> Boolean
    ): File {
        val loader = ArchiveReleaseLoader(cache)
        val game = loader.loadToFile(release, approve, progress, cancelled)
        val drive = release.additionalDrive ?: return game
        val companion = loader.loadToFile(
            ArchiveRelease(drive.identifier, drive.fileName, drive.sha1, "", release.sourceUrl, drive.sizeBytes),
            approve, progress, cancelled
        )
        val target = File.createTempFile("archive-drives-", ".zip", cache)
        try {
            combine(game, companion, release.dosboxConf, target, cancelled)
            return target
        } catch (error: Exception) {
            java.nio.file.Files.deleteIfExists(target.toPath())
            throw error
        }
    }

    fun combine(game: File, companion: File, configuration: String, target: File, cancelled: () -> Boolean = { false }) {
        JsdosBundleValidator.validatePlainArchive(game, cancelled)
        JsdosBundleValidator.validatePlainArchive(companion, cancelled)
        val files = mutableSetOf<String>()
        val directories = mutableSetOf<String>()
        var count = 0
        var total = 0L
        ZipOutputStream(target.outputStream().buffered()).use { output ->
            fun addArchive(source: File, prefix: String) {
                ZipFile(source).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        if (cancelled() || Thread.currentThread().isInterrupted) throw InterruptedIOException("Drive preparation cancelled")
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val path = prefix + entry.name
                        val lower = path.lowercase()
                        if (prefix.isEmpty() && (lower == "dos4drv" || lower.startsWith("dos4drv/"))) {
                            throw IOException("The game archive conflicts with the additional drive directory.")
                        }
                        if (++count > 100_000 || entry.size < 0 ||
                            entry.size > JsdosBundleValidator.MAX_EXPANDED_BYTES - total) {
                            throw IOException("The combined DOS drives exceed the archive safety limits.")
                        }
                        val parts = lower.split('/')
                        val parents = (1 until parts.size).map { parts.take(it).joinToString("/") }
                        if (lower in directories || parents.any { it in files } || !files.add(lower)) {
                            throw IOException("The combined DOS drives contain conflicting paths.")
                        }
                        directories.addAll(parents)
                        output.putNextEntry(ZipEntry(path))
                        zip.getInputStream(entry).use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var copied = 0L
                            while (true) {
                                if (cancelled() || Thread.currentThread().isInterrupted) throw InterruptedIOException("Drive preparation cancelled")
                                val read = input.read(buffer)
                                if (read < 0) break
                                copied += read
                                total += read
                                if (copied > entry.size || total > JsdosBundleValidator.MAX_EXPANDED_BYTES) {
                                    throw IOException("The combined DOS drives exceed the archive safety limits.")
                                }
                                output.write(buffer, 0, read)
                            }
                            if (copied != entry.size) throw IOException("The additional drive contains an invalid entry size.")
                        }
                        output.closeEntry()
                    }
                }
            }
            addArchive(game, "")
            addArchive(companion, "DOS4DRV/")
        }
        val command = configuration.lineSequence().firstOrNull { it.startsWith("D:\\", true) }
        if (command != null) {
            val name = command.substringBefore(' ').substringAfter('\\').lowercase()
            val candidates = if ('.' in name) listOf(name) else listOf("$name.com", "$name.exe", "$name.bat")
            if (candidates.none { "dos4drv/$it" in files }) {
                throw IOException("The additional DOS drive is missing its configured startup program.")
            }
        }
        JsdosBundleValidator.validatePlainArchive(target, cancelled)
    }
}
