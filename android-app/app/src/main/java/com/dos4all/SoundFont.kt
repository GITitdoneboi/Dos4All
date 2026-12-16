package com.dos4all

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal class SoundFontStore(private val directory: File, private val builtIn: Bank? = null) {
    companion object {
        const val MAX_BYTES = 128L * 1024 * 1024
        const val SESSION_PATH = ".jsdos/dos4all-selected.sf2"
        const val DEFAULT_ID = "dos4all:default-soundfont"
    }

    internal class Bank(val name: String, private val openStream: () -> InputStream) {
        fun open(): InputStream = openStream()
    }

    private fun file(id: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$hash.sf2data")
    }

    @Synchronized fun get(id: String): Bank? {
        val file = file(id)
        if (!file.isFile) return null
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                Bank(input.readUTF()) { DataInputStream(file.inputStream().buffered()).apply { readUTF() } }
            }
        } catch (e: IOException) {
            throw IOException("The selected SoundFont is unreadable. Remove it and select it again.", e)
        }

    }

    fun forConfiguration(id: String, configuration: String): Bank? =
        if (SoundFontConfiguration.requestsMidiBank(configuration)) get(id) ?: get(DEFAULT_ID) ?: builtIn else null

    @Synchronized fun remove(id: String) {
        val file = file(id)
        if (file.exists() && !file.delete()) throw IOException("Could not remove the selected SoundFont.")
    }

    @Synchronized fun select(id: String, name: String, input: InputStream) {
        if (!directory.exists() && !directory.mkdirs()) throw IOException("Could not create SoundFont storage.")
        val target = file(id)
        val partial = File(directory, "${target.name}.partial")
        try {
            FileOutputStream(partial).use { output ->
                val data = DataOutputStream(output)
                data.writeUTF(name.take(512).ifBlank { "Selected SoundFont" })
                val buffer = ByteArray(16384)
                var total = 0L
                input.use {
                    while (true) {
                        val read = it.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) throw IOException("SoundFont exceeds the 128 MiB limit.")
                        data.write(buffer, 0, read)
                    }
                }
                data.flush()
                output.fd.sync()
            }
            validate(partial)
            try {
                Files.move(partial.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            partial.delete()
        }
    }

    private fun validate(file: File) {
        RandomAccessFile(file, "r").use { input ->
            input.readUTF()
            val start = input.filePointer
            fun fourcc(): String {
                val bytes = ByteArray(4)
                input.readFully(bytes)
                return bytes.toString(Charsets.ISO_8859_1)
            }
            fun uint(): Long = Integer.toUnsignedLong(Integer.reverseBytes(input.readInt()))
            try {
                if (input.length() - start !in 12..MAX_BYTES || fourcc() != "RIFF") throw IOException()
                val size = uint()
                if (size != input.length() - start - 8 || fourcc() != "sfbk") throw IOException()
                val lists = mutableSetOf<String>()
                while (input.filePointer < input.length()) {
                    if (input.length() - input.filePointer < 8) throw IOException()
                    val kind = fourcc()
                    val length = uint()
                    val end = input.filePointer + length + (length and 1)
                    if (end > input.length()) throw IOException()
                    if (kind == "LIST") {
                        if (length < 4) throw IOException()
                        lists.add(fourcc())
                    }
                    input.seek(end)
                }
                if (!lists.containsAll(setOf("INFO", "sdta", "pdta"))) throw IOException()
            } catch (e: IOException) {
                throw IOException("Select a valid, complete RIFF sfbk SoundFont (maximum 128 MiB).", e)
            }
        }
    }
}

internal object SoundFontConfiguration {
    const val ADLIB_FALLBACK_NOTICE = "# Dos4All: user-approved AdLib fallback; MIDI disabled (not MT-32 emulation)"

    fun requestsMidiBank(configuration: String): Boolean {
        if (configuration.startsWith(ADLIB_FALLBACK_NOTICE)) return false
        var section = ""
        var device: String? = null
        var mpu: String? = null
        var bank = false
        configuration.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("#") || line.startsWith(";")) return@forEach
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
            } else if ('=' in line) {
                val key = line.substringBefore('=').trim().lowercase()
                val value = line.substringAfter('=').trim().lowercase()
                if (section == "midi" && key == "mididevice") device = value
                if (section == "midi" && key == "mpu401") mpu = value
                if ((section == "fluid" && key == "soundfont") ||
                    (section == "midi" && key in setOf("fluid.soundfont", "midiconfig"))) {
                    if (value.endsWith(".sf2")) bank = true
                }
            }
        }
        if (device !in setOf(null, "default", "auto", "fluidsynth")) return false
        if (mpu == "none") return false
        return bank || mpu in setOf(null, "uart", "intelligent")
    }

    fun apply(configuration: String, selected: Boolean, embeddedBank: Boolean = false): String {
        val lines = configuration.lines()
        var section = ""
        var midiSections = 0
        val midiKeys = mutableSetOf<String>()
        var sourceSection = ""
        var requestedBank: String? = null
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("#") || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                sourceSection = line.substring(1, line.length - 1).trim().lowercase()
            } else {
                val key = line.substringBefore('=', "").trim().lowercase()
                val value = line.substringAfter('=', "").trim()
                if ((sourceSection == "fluid" && key == "soundfont") ||
                    (sourceSection == "midi" && key == "fluid.soundfont") ||
                    (sourceSection == "midi" && key == "midiconfig" && value.endsWith(".sf2", true))) {
                    requestedBank = value
                }
            }
        }
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("#") || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                if (section == "midi") midiSections++
                if (section == "mt32") throw IOException("MT-32 requires an MT-32 emulator and ROMs; a SoundFont is not a substitute.")
                continue
            }
            val key = line.substringBefore('=', "").trim().lowercase()
            val value = line.substringAfter('=', "").trim()
            if (selected && key.isNotEmpty() &&
                ((section == "fluid" && key != "soundfont") ||
                    (section == "midi" && key.startsWith("fluid.") && key != "fluid.soundfont"))) {
                throw IOException("SoundFont setting '$section.$key' is unsupported; choosing a bank cannot apply it.")
            }
            if (selected && section == "midi" && key in setOf("mididevice", "midiconfig", "fluid.soundfont")) {
                if (!midiKeys.add(key)) throw IOException("Duplicate MIDI settings cannot be safely overridden.")
                if (key == "mididevice" && value.lowercase() !in setOf("default", "auto", "fluidsynth", "mt32", "mt-32")) {
                    throw IOException("MIDI device '$value' is unsupported; choosing a SoundFont cannot safely override it.")
                }
                if (key == "midiconfig" && value.isNotEmpty() && !value.endsWith(".sf2", true)) {
                    throw IOException("MIDI configuration '$value' is unsupported; choosing a SoundFont cannot safely override it.")
                }
                if (key == "fluid.soundfont" && !value.endsWith(".sf2", true)) {
                    throw IOException("SoundFont configuration '$value' is unsupported.")
                }
            }
            if ((section == "midi" && key == "mididevice" &&
                    (value.contains("mt32", true) || value.contains("mt-32", true))) ||
                (section == "midi" && key == "mt32.romdir")) {
                throw IOException("MT-32 requires an MT-32 emulator and ROMs; a SoundFont is not a substitute.")
            }
            val requiresBank = (section == "midi" && key == "mididevice" && value.equals("fluidsynth", true)) ||
                (section == "fluid" && key == "soundfont" && value.isNotBlank()) ||
                (section == "midi" && key == "fluid.soundfont" && value.isNotBlank()) ||
                (section == "midi" && key == "midiconfig" &&
                    (value.contains("soundcanvas", true) || value.endsWith(".sf2", true)))
            if (requiresBank && !selected && !embeddedBank) {
                throw IOException("This game requests SoundFont '${requestedBank ?: value}'. Choose a local SF2 using MIDI on the library screen or this game's SoundFont settings, or use another source. A different bank is an explicit override, not SoundCanvas.")
            }
        }
        if (!selected) return configuration
        if (midiSections > 1) throw IOException("Multiple MIDI sections cannot be safely overridden.")
        val output = mutableListOf<String>()
        section = ""
        var inserted = false
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                section = trimmed.substring(1, trimmed.length - 1).trim().lowercase()
                output += line
                if (section == "midi") {
                    output += "mididevice=fluidsynth"
                    output += "midiconfig=${SoundFontStore.SESSION_PATH}"
                    inserted = true
                }
            } else {
                val key = trimmed.substringBefore('=', "").trim().lowercase()
                val overridden = (section == "midi" && key in setOf("mididevice", "midiconfig", "fluid.soundfont")) ||
                    (section == "fluid" && key == "soundfont")
                if (!overridden) output += line
            }
        }
        if (!inserted) {
            val autoexec = output.indexOfFirst { it.trim().equals("[autoexec]", true) }
            output.addAll(if (autoexec < 0) output.size else autoexec,
                listOf("[midi]", "mididevice=fluidsynth", "midiconfig=${SoundFontStore.SESSION_PATH}"))
        }
        return output.joinToString("\n")
    }
}
