package com.dos4all

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

internal class Mt32RomStore(private val directory: File) {
    enum class Kind(val fileName: String, val sessionPath: String) {
        CONTROL("control.rom", ".jsdos/dos4all-mt32-control.rom"),
        PCM("pcm.rom", ".jsdos/dos4all-mt32-pcm.rom")
    }

    data class Pair(val control: File, val pcm: File)

    @Synchronized fun pair(): Pair? {
        val control = File(directory, Kind.CONTROL.fileName)
        val pcm = File(directory, Kind.PCM.fileName)
        return if (control.isFile && pcm.isFile) Pair(control, pcm) else null
    }

    @Synchronized fun has(kind: Kind): Boolean = File(directory, kind.fileName).isFile

    @Synchronized fun remove(kind: Kind) {
        val file = File(directory, kind.fileName)
        if (file.exists() && !file.delete()) throw IOException("Could not remove the selected MT-32 ROM.")
    }

    @Synchronized fun select(kind: Kind, input: InputStream) {
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create MT-32 ROM storage.")
        val target = File(directory, kind.fileName)
        val partial = File(directory, "${kind.fileName}.partial")
        try {
            FileOutputStream(partial).use { output ->
                input.use { source ->
                    val buffer = ByteArray(16384)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) throw IOException("MT-32 ROM exceeds the 4 MiB limit.")
                        output.write(buffer, 0, read)
                    }
                    if (total == 0L) throw IOException("The selected MT-32 ROM is empty.")
                }
                output.fd.sync()
            }
            moveIntoPlace(partial, target)
        } finally {
            partial.delete()
        }
    }

    companion object {
        const val MAX_BYTES = 4L * 1024 * 1024
    }
}

internal object Mt32Configuration {
    fun requests(configuration: String): Boolean {
        var section = ""
        return configuration.lineSequence().any { raw ->
            val line = raw.trim()
            if (line.startsWith("#") || line.startsWith(";")) return@any false
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                false
            } else {
                section == "midi" && '=' in line &&
                    line.substringBefore('=').trim().equals("mididevice", true) &&
                    line.substringAfter('=').trim().lowercase() in setOf("mt32", "mt-32")
            }
        }
    }

    fun apply(configuration: String, selected: Boolean): String {
        if (!requests(configuration)) return configuration
        if (!selected) throw IOException("MT-32 requires a user-supplied matching control and PCM ROM pair. Select both under MIDI.")
        var section = ""
        var midiSections = 0
        var mt32Sections = 0
        val keys = mutableSetOf<String>()
        val output = mutableListOf<String>()
        for (raw in configuration.lines()) {
            val line = raw.trim()
            if (line.startsWith("#") || line.startsWith(";")) {
                output += raw
                continue
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                if (section == "midi" && ++midiSections > 1) throw IOException("Multiple MIDI sections cannot be safely used.")
                if (section == "mt32" && ++mt32Sections > 1) throw IOException("Multiple MT-32 sections cannot be safely used.")
                if (section != "mt32") output += raw
                continue
            }
            if ('=' !in line) {
                if (section == "mt32" && line.isNotEmpty()) throw IOException("Unsupported MT-32 configuration: $line")
                if (section != "mt32") output += raw
                continue
            }
            val key = line.substringBefore('=').trim().lowercase()
            val value = line.substringAfter('=').trim()
            if (section == "midi" && key in setOf("mididevice", "midiconfig", "mt32.romdir") &&
                !keys.add("midi.$key")) throw IOException("Duplicate MIDI settings cannot be safely used.")
            if (section == "mt32" && !keys.add("mt32.$key"))
                throw IOException("Duplicate MT-32 settings cannot be safely used.")
            when {
                section == "midi" && key == "mididevice" -> {
                    if (value.lowercase() !in setOf("mt32", "mt-32")) throw IOException("Conflicting MIDI devices cannot be safely used.")
                    output += "mididevice=mt32"
                }
                section == "midi" && key == "midiconfig" && value.isNotEmpty() ->
                    throw IOException("Unsupported MT-32 MIDI configuration: $value")
                section == "midi" && key == "mt32.romdir" -> output += "# Dos4All uses the selected local MT-32 ROM pair."
                section == "midi" && key.startsWith("mt32.") -> throw IOException("Unsupported MT-32 setting: $key")
                section == "mt32" && key == "romdir" -> output += "# Dos4All uses the selected local MT-32 ROM pair."
                section == "mt32" -> throw IOException("Unsupported MT-32 setting: $key")
                else -> output += raw
            }
        }
        return output.joinToString("\n")
    }
}
