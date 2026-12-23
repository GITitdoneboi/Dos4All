package com.dos4all.providers

import com.dos4all.JsdosBundleValidator
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.ZipFile

internal data class ExoDosDisc(
    val path: String,
    val files: Set<String>,
    val directories: Set<String>,
    val batches: Map<String, String>
) {
    companion object {
        private const val MAX_CD_IMAGE_BYTES = 1024L * 1024L * 1024L

        fun inspect(zip: ZipFile, requested: String): ExoDosDisc {
            fun unsupported(reason: String): Nothing =
                throw IOException("Unsupported eXoDOS image mount: $reason")
            val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
            fun member(path: String) = entries.singleOrNull { it.name.equals(path, true) }
                ?: unsupported("image member '$path' is missing or ambiguous")
            val source = member(requested)
            var image = source
            var stride = 2048
            var offset = 0
            if (source.name.endsWith(".cue", true)) {
                if (source.size !in 1..65536) unsupported("CUE exceeds the size limit")
                val text = zip.getInputStream(source).use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > 65536 - output.size()) unsupported("CUE exceeds the size limit")
                        output.write(buffer, 0, count)
                    }
                    val bytes = output.toByteArray()
                    if (bytes.size.toLong() != source.size) unsupported("CUE size mismatch")
                    bytes.toString(Charsets.ISO_8859_1)
                }
                data class CueTrack(val number: Int, val mode: String, var index01: String? = null)
                val filePattern = Regex("""^FILE\s+"([A-Za-z0-9_+$~ .-]{1,251}\.(?:img|bin|iso))"\s+BINARY$""", RegexOption.IGNORE_CASE)
                val trackPattern = Regex("""^TRACK\s+(\d{1,2})\s+([A-Za-z0-9/]+)$""", RegexOption.IGNORE_CASE)
                val indexPattern = Regex("""^INDEX\s+0?1\s+(\d{2}:\d{2}:\d{2})$""", RegexOption.IGNORE_CASE)
                var imageName: String? = null
                val tracks = mutableListOf<CueTrack>()
                var currentTrack: CueTrack? = null
                for (rawLine in text.lineSequence()) {
                    val line = rawLine.trim()
                    if (line.isEmpty()) continue
                    val fileMatch = filePattern.matchEntire(line)
                    val trackMatch = trackPattern.matchEntire(line)
                    val indexMatch = indexPattern.matchEntire(line)
                    when {
                        line.startsWith("FILE ", true) -> {
                            if (fileMatch == null || imageName != null) unsupported("unsupported or multiple CUE files")
                            imageName = fileMatch.groupValues[1]
                        }
                        line.startsWith("TRACK ", true) -> {
                            if (trackMatch == null) unsupported("invalid CUE track declaration")
                            val track = CueTrack(trackMatch.groupValues[1].toInt(), trackMatch.groupValues[2].uppercase())
                            if (track.number != tracks.size + 1) unsupported("non-sequential CUE tracks")
                            tracks += track
                            currentTrack = track
                        }
                        indexMatch != null -> {
                            if (currentTrack == null || currentTrack.index01 != null) {
                                unsupported("invalid CUE track index")
                            }
                            currentTrack.index01 = indexMatch.groupValues[1]
                        }
                        line.startsWith("INDEX ", true) || line.startsWith("REM ", true) ||
                            line.startsWith("TITLE ", true) || line.startsWith("PERFORMER ", true) ||
                            line.startsWith("SONGWRITER ", true) || line.startsWith("CATALOG ", true) ||
                            line.startsWith("ISRC ", true) || line.startsWith("FLAGS ", true) ||
                            line.startsWith("PREGAP ", true) || line.startsWith("POSTGAP ", true) ||
                            line.startsWith("CDTEXTFILE ", true) -> Unit
                        else -> unsupported("unsupported CUE command")
                    }
                }
                val referencedImage = imageName ?: unsupported("CUE has no image file")
                if (tracks.isEmpty() || tracks.first().number != 1 ||
                    tracks.first().mode !in setOf("MODE1/2048", "MODE1/2352") ||
                    tracks.first().index01 != "00:00:00" ||
                    tracks.drop(1).any { it.mode != "AUDIO" || it.index01 == null }) {
                    unsupported("CUE must start with a MODE1 data track followed by supported audio tracks")
                }
                image = member(listOf(source.name.substringBeforeLast('/', ""), referencedImage)
                    .filter(String::isNotEmpty).joinToString("/"))
                stride = if (tracks.first().mode == "MODE1/2352") 2352 else 2048
                offset = if (stride == 2352) 16 else 0
            } else if (!source.name.endsWith(".iso", true)) {
                unsupported("expected a CUE or ISO image")
            }
            if (image.size !in 1L..MAX_CD_IMAGE_BYTES) unsupported("CD image exceeds the CD-image size limit")
            val temporary = File.createTempFile("dos4all-disc-", ".img")
            try {
                zip.getInputStream(image).use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > image.size) unsupported("image size mismatch")
                            output.write(buffer, 0, count)
                        }
                        if (total != image.size) unsupported("image size mismatch")
                    }
                }
                val files = linkedSetOf<String>()
                val directories = linkedSetOf("")
                val batches = linkedMapOf<String, String>()
                RandomAccessFile(temporary, "r").use { input ->
                    var inspectedBytes = 0L
                    fun number(data: ByteArray, at: Int): Long =
                        (0..3).fold(0L) { value, index ->
                            value or ((data[at + index].toLong() and 255) shl (index * 8))
                        }
                    fun read(extent: Long, size: Long): ByteArray {
                        if (extent < 0 || size !in 1..1048576) unsupported("invalid image directory or batch size")
                        inspectedBytes += size
                        if (inspectedBytes > 16 * 1024 * 1024) unsupported("image inspection exceeds the size limit")
                        val result = ByteArray(size.toInt())
                        var copied = 0
                        while (copied < result.size) {
                            val position = (extent + copied / 2048) * stride + offset
                            val count = minOf(2048, result.size - copied)
                            if (position > input.length() - count) unsupported("image extent is outside the image")
                            input.seek(position)
                            input.readFully(result, copied, count)
                            copied += count
                        }
                        return result
                    }
                    val descriptor = read(16, 2048)
                    if (descriptor[0] != 1.toByte() ||
                        descriptor.copyOfRange(1, 7).toString(Charsets.US_ASCII) != "CD001\u0001") {
                        unsupported("missing ISO9660 primary volume descriptor")
                    }
                    val visited = mutableSetOf<Long>()
                    var records = 0
                    fun directory(extent: Long, size: Long, path: String, depth: Int) {
                        if (depth > 16 || !visited.add(extent)) unsupported("cyclic or excessively nested image directories")
                        val data = read(extent, size)
                        var at = 0
                        while (at < data.size) {
                            val length = data[at].toInt() and 255
                            if (length == 0) {
                                at = (at / 2048 + 1) * 2048
                                continue
                            }
                            if (length < 34 || at + length > data.size || ++records > 10000) {
                                unsupported("invalid or excessive image directory records")
                            }
                            if (at % 2048 + length > 2048) unsupported("directory record crosses a sector")
                            val nameLength = data[at + 32].toInt() and 255
                            if (nameLength == 0 || nameLength > length - 33) unsupported("invalid image filename")
                            val name = data.copyOfRange(at + 33, at + 33 + nameLength)
                            val block = number(data, at + 2)
                            val bytes = number(data, at + 10)
                            val flags = data[at + 25].toInt() and 255
                            at += length
                            if (nameLength == 1 && name[0] in setOf(0.toByte(), 1.toByte())) continue
                            if (flags and 128 != 0) unsupported("multi-extent files are unsupported")
                            if (bytes > 0 && (block + (bytes - 1) / 2048) * stride + offset +
                                (bytes - 1) % 2048 + 1 > input.length()) unsupported("file extent is outside the image")
                            val filename = name.toString(Charsets.US_ASCII).substringBefore(';').trimEnd('.').lowercase()
                            if (filename.isEmpty() || filename in setOf(".", "..") ||
                                filename.any { it.code < 32 || it in "/\\:" }) unsupported("unsafe image filename")
                            val full = listOf(path, filename).filter(String::isNotEmpty).joinToString("/")
                            if (flags and 2 != 0) {
                                if (!directories.add(full)) unsupported("duplicate image directory")
                                directory(block, bytes, full, depth + 1)
                            } else {
                                if (!files.add(full)) unsupported("duplicate image filename")
                                if (full.endsWith(".bat")) {
                                    if (bytes !in 1..65536) unsupported("batch exceeds the size limit")
                                    batches[full] = read(block, bytes).toString(Charsets.ISO_8859_1)
                                }
                            }
                        }
                    }
                    directory(number(descriptor, 158), number(descriptor, 166), "", 0)
                }
                return ExoDosDisc(source.name, files, directories, batches)
            } finally {
                if (!temporary.delete()) throw IOException("Could not remove temporary eXoDOS disc inspection file.")
            }
        }
    }
}
