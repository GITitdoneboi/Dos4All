package com.dos4all

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipFile

internal data class LargeBundleFile(val path: String, val fileName: String, val size: Long)

internal object JsDosBundleWriter {
    const val CONFIG_PATH = ".jsdos/dosbox.conf"
    private const val MAX_UNCOMPRESSED_BYTES = JsdosBundleValidator.MAX_EXPANDED_BYTES

    fun write(source: InputStream, dosboxConf: String, output: OutputStream, bank: SoundFontStore.Bank? = null, stripSelectedBank: Boolean = false, maxUncompressedBytes: Long = MAX_UNCOMPRESSED_BYTES, preserveConfiguration: Boolean = false, isCancelled: () -> Boolean = { false }, mt32: Mt32RomStore.Pair? = null) {
        val configuration = if (preserveConfiguration) dosboxConf else dosboxConf.trim()
        if (configuration.isBlank() || configuration.indexOf('\u0000') >= 0) {
            throw IOException("The startup configuration is missing or invalid.")
        }
        val destination = ZipOutputStream(output)
        var copiedFiles = 0
        var copiedBytes = 0L
        val seen = HashSet<String>()
        val directories = HashSet<String>()
        fun writeParents(name: String) {
            var parent = ""
            for (part in name.split('/').dropLast(1)) {
                parent += "$part/"
                if (directories.add(parent)) {
                    destination.putNextEntry(ZipEntry(parent).apply { time = 0 })
                    destination.closeEntry()
                }
            }
        }
        ZipInputStream(source).use { zip ->
            while (true) {
                checkCancelled(isCancelled)
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = normalizedPath(entry.name)
                if (name == CONFIG_PATH) continue
                if ((bank != null || stripSelectedBank) && name.equals(SoundFontStore.SESSION_PATH, true)) continue
                if ((mt32 != null || stripSelectedBank) && Mt32RomStore.Kind.entries.any { name.equals(it.sessionPath, true) }) continue
                if (!seen.add(name)) {
                    throw IOException("The archive contains a duplicate file.")
                }
                writeParents(name)
                destination.putNextEntry(ZipEntry(name).apply { time = 0 })
                copiedBytes += copyLimited(zip, destination, maxUncompressedBytes - copiedBytes, isCancelled,
                    "The uncompressed game data exceeds the ${maxUncompressedBytes / (1024 * 1024)} MiB safety limit.")
                destination.closeEntry()
                copiedFiles++
                zip.closeEntry()
            }
        }
        if (copiedFiles == 0) {
            throw IOException("The archive has no game files.")
        }
        writeParents(CONFIG_PATH)
        destination.putNextEntry(ZipEntry(CONFIG_PATH).apply { time = 0 })
        val bytes = configuration.toByteArray(Charsets.UTF_8)
        destination.write(bytes)
        destination.closeEntry()
        if (bank != null) {
            writeParents(SoundFontStore.SESSION_PATH)
            destination.putNextEntry(ZipEntry(SoundFontStore.SESSION_PATH).apply { time = 0 })
            bank.open().use { copyLimited(it, destination, SoundFontStore.MAX_BYTES, isCancelled) }
            destination.closeEntry()
        }
        if (mt32 != null) {
            for ((kind, file) in listOf(Mt32RomStore.Kind.CONTROL to mt32.control, Mt32RomStore.Kind.PCM to mt32.pcm)) {
                writeParents(kind.sessionPath)
                destination.putNextEntry(ZipEntry(kind.sessionPath).apply { time = 0 })
                file.inputStream().use { copyLimited(it, destination, Mt32RomStore.MAX_BYTES, isCancelled) }
                destination.closeEntry()
            }
        }
        checkCancelled(isCancelled)
        destination.finish()
    }

    fun write(source: ZipFile, dosboxConf: String, output: OutputStream, largeFilesDirectory: File,
              bank: SoundFontStore.Bank? = null, stripSelectedBank: Boolean = false,
              maxUncompressedBytes: Long = MAX_UNCOMPRESSED_BYTES, preserveConfiguration: Boolean = false,
              isCancelled: () -> Boolean = { false }, mt32: Mt32RomStore.Pair? = null): List<LargeBundleFile> {
        val configuration = if (preserveConfiguration) dosboxConf else dosboxConf.trim()
        if (configuration.isBlank() || configuration.indexOf('\u0000') >= 0) {
            throw IOException("The startup configuration is missing or invalid.")
        }
        val cueImages = source.entries().asSequence()
            .filter { !it.isDirectory && it.name.endsWith(".cue", true) && it.size in 1L..65536L }
            .flatMap { cue ->
                val text = source.getInputStream(cue).bufferedReader(Charsets.ISO_8859_1).use { it.readText() }
                val parent = cue.name.substringBeforeLast('/', "")
                Regex("""(?im)^\s*FILE\s+"([^"]+)"\s+BINARY\s*$""")
                    .findAll(text)
                    .mapNotNull { match ->
                        runCatching { normalizedPath(listOf(parent, match.groupValues[1]).filter(String::isNotEmpty).joinToString("/")) }
                            .getOrNull()?.lowercase()
                    }
            }.toSet()

        if (!largeFilesDirectory.exists() && !largeFilesDirectory.mkdirs()) {
            throw IOException("Could not create file-backed bundle storage.")
        }
        val destination = ZipOutputStream(output)
        var copiedFiles = 0
        var copiedBytes = 0L
        val seen = HashSet<String>()
        val directories = HashSet<String>()
        val largeFiles = mutableListOf<LargeBundleFile>()
        fun writeParents(name: String) {
            var parent = ""
            for (part in name.split('/').dropLast(1)) {
                parent += "$part/"
                if (directories.add(parent)) {
                    destination.putNextEntry(ZipEntry(parent).apply { time = 0 })
                    destination.closeEntry()
                }
            }
        }

        source.entries().asSequence().forEach { entry ->
            checkCancelled(isCancelled)
            if (entry.isDirectory) return@forEach
            val name = normalizedPath(entry.name)
            if (name == CONFIG_PATH) return@forEach
            if ((bank != null || stripSelectedBank) && name.equals(SoundFontStore.SESSION_PATH, true)) return@forEach
            if ((mt32 != null || stripSelectedBank) && Mt32RomStore.Kind.entries.any { name.equals(it.sessionPath, true) }) return@forEach
            if (!seen.add(name)) throw IOException("The archive contains a duplicate file.")

            val extension = name.substringAfterLast('.', "").lowercase()
            val fileBacked = entry.size >= LARGE_FILE_THRESHOLD_BYTES &&
                (extension == "iso" || extension == "chd" || name.lowercase() in cueImages)
            if (fileBacked) {
                if (entry.size > maxUncompressedBytes - copiedBytes) {
                    throw IOException("The uncompressed game data exceeds the ${maxUncompressedBytes / (1024 * 1024)} MiB safety limit.")
                }
                val sidecarName = "large-${largeFiles.size.toString().padStart(4, '0')}.bin"
                val sidecar = File(largeFilesDirectory, sidecarName)
                FileOutputStream(sidecar).use { sidecarOutput ->
                    val copied = source.getInputStream(entry).use { input ->
                        copyLimited(input, sidecarOutput, maxUncompressedBytes - copiedBytes, isCancelled,
                            "The uncompressed game data exceeds the ${maxUncompressedBytes / (1024 * 1024)} MiB safety limit.")
                    }
                    if (copied != entry.size) throw IOException("A large game file was truncated while staging.")
                    sidecarOutput.fd.sync()
                    copiedBytes += copied
                    largeFiles += LargeBundleFile(name, sidecarName, copied)
                }
            } else {
                writeParents(name)
                destination.putNextEntry(ZipEntry(name).apply { time = 0 })
                copiedBytes += source.getInputStream(entry).use { input ->
                    copyLimited(input, destination, maxUncompressedBytes - copiedBytes, isCancelled,
                        "The uncompressed game data exceeds the ${maxUncompressedBytes / (1024 * 1024)} MiB safety limit.")
                }
                destination.closeEntry()
            }
            copiedFiles++
        }

        if (copiedFiles == 0) throw IOException("The archive has no game files.")
        writeParents(CONFIG_PATH)
        destination.putNextEntry(ZipEntry(CONFIG_PATH).apply { time = 0 })
        destination.write(configuration.toByteArray(Charsets.UTF_8))
        destination.closeEntry()
        if (bank != null) {
            writeParents(SoundFontStore.SESSION_PATH)
            destination.putNextEntry(ZipEntry(SoundFontStore.SESSION_PATH).apply { time = 0 })
            bank.open().use { copyLimited(it, destination, SoundFontStore.MAX_BYTES, isCancelled) }
            destination.closeEntry()
        }
        if (mt32 != null) {
            for ((kind, file) in listOf(Mt32RomStore.Kind.CONTROL to mt32.control, Mt32RomStore.Kind.PCM to mt32.pcm)) {
                writeParents(kind.sessionPath)
                destination.putNextEntry(ZipEntry(kind.sessionPath).apply { time = 0 })
                file.inputStream().use { copyLimited(it, destination, Mt32RomStore.MAX_BYTES, isCancelled) }
                destination.closeEntry()
            }
        }
        checkCancelled(isCancelled)
        destination.finish()
        return largeFiles
    }

    private const val LARGE_FILE_THRESHOLD_BYTES = 64L * 1024 * 1024

    private fun normalizedPath(raw: String): String {
        val cleaned = raw.replace('\\', '/').trim().trimStart('/')
        if (cleaned.isEmpty() || cleaned.indexOf('\u0000') >= 0) {
            throw IOException("The archive contains an invalid path.")
        }
        val parts = cleaned.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) {
            throw IOException("The archive contains an unsafe path.")
        }
        return parts.joinToString("/")
    }

    private fun copyLimited(source: InputStream, destination: OutputStream, remaining: Long,
                            isCancelled: () -> Boolean, message: String = "The installed bundle exceeds the size limit."): Long {
        if (remaining <= 0) throw IOException(message)
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        while (true) {
            checkCancelled(isCancelled)
            val read = source.read(buffer)
            if (read < 0) return copied
            if (copied + read > remaining) {
                throw IOException(message)
            }
            destination.write(buffer, 0, read)
            copied += read
        }
    }

    private fun checkCancelled(isCancelled: () -> Boolean) {
        if (Thread.currentThread().isInterrupted || isCancelled()) {
            throw InterruptedIOException("The operation was cancelled.")
        }
    }
}
