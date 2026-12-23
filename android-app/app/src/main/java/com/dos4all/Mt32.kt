package com.dos4all

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

internal class Mt32RomStore(private val directory: File) {
    enum class Kind(val fileName: String, val sessionPath: String) {
        CONTROL("control.rom", ".jsdos/dos4all-mt32-control.rom"),
        PCM("pcm.rom", ".jsdos/dos4all-mt32-pcm.rom")
    }

    data class Pair(val control: File, val pcm: File) {
        fun validate() = Mt32RomValidation.requireMatching(
            Mt32RomValidation.identify(Kind.CONTROL, control),
            Mt32RomValidation.identify(Kind.PCM, pcm)
        )
    }

    @Synchronized fun pair(): Pair? {
        val control = File(directory, Kind.CONTROL.fileName)
        val pcm = File(directory, Kind.PCM.fileName)
        return if (control.isFile && pcm.isFile) Pair(control, pcm) else null
    }

    @Synchronized fun has(kind: Kind): Boolean = File(directory, kind.fileName).isFile

    @Synchronized fun displayName(kind: Kind): String {
        val metadata = File(directory, kind.fileName + ".name")
        return metadata.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() } ?: kind.fileName
    }

    @Synchronized fun remove(kind: Kind) {
        val file = File(directory, kind.fileName)
        if (file.exists() && !file.delete()) throw IOException("Could not remove the selected MT-32 ROM.")
        File(directory, kind.fileName + ".name").delete()
    }

    @Synchronized fun select(kind: Kind, input: InputStream, originalName: String = kind.fileName) {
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
            Mt32RomValidation.identify(kind, partial)
            val other = File(directory, if (kind == Kind.CONTROL) Kind.PCM.fileName else Kind.CONTROL.fileName)
            if (other.isFile) {
                if (kind == Kind.CONTROL) Pair(partial, other).validate() else Pair(other, partial).validate()
            }
            moveIntoPlace(partial, target)
            File(directory, kind.fileName + ".name").writeText(originalName.substringAfterLast('/').take(255))
        } finally {
            partial.delete()
        }
    }

    companion object {
        const val MAX_BYTES = 4L * 1024 * 1024
    }
}

internal object Mt32RomValidation {
    enum class Family(val label: String, val pcmKiB: Int) {
        MT32("MT-32", 512), CM32L("CM-32L", 1024)
    }

    // Full-ROM identities from pinned Munt 2.8.4 mt32emu/src/ROMInfo.cpp.
    // https://github.com/munt/munt/blob/f5b968c4faf180c7e687346a4e0ad426eee5f2af/mt32emu/src/ROMInfo.cpp
    private val mt32Controls = setOf(
        "5a5cb5a77d7d55ee69657c2f870416daed52dea7", "e17a3a6d265bf1fa150312061134293d2b58288c",
        "a553481f4e2794c10cfe597fef154eef0d8257de", "b083518fffb7f66b03c23b7eb4f868e62dc5a987",
        "7b8c2a5ddb42fd0732e2f22b3340dcf5360edf92", "5837064c9df4741a55f7c4d8787ac158dff2d3ce",
        "2c16432b6c73dd2a3947cba950a0f4c19d6180eb", "2869cf4c235d671668cfcb62415e2ce8323ad4ed",
        "47b52adefedaec475c925e54340e37673c11707c"
    )
    private val cm32lControls = setOf(
        "73683d585cd6948cc19547942ca0e14a0319456d", "a439fbb390da38cada95a7cbb1d6ca199cd66ef8",
        "dc1c5b1b90a4646d00f7daf3679733c7badc7077"
    )

    fun identify(kind: Mt32RomStore.Kind, file: File): Family {
        if (file.length() !in 1..Mt32RomStore.MAX_BYTES) throw IOException("The selected ${kind.name} ROM has an invalid size.")
        val hash = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
        }
        return identify(kind, hash.digest().joinToString("") { "%02x".format(it) })
    }

    fun identify(kind: Mt32RomStore.Kind, sha1: String): Family {
        val (actualKind, family) = when (sha1) {
            in mt32Controls -> Mt32RomStore.Kind.CONTROL to Family.MT32
            in cm32lControls -> Mt32RomStore.Kind.CONTROL to Family.CM32L
            "f6b1eebc4b2d200ec6d3d21d51325d5b48c60252" -> Mt32RomStore.Kind.PCM to Family.MT32
            "289cc298ad532b702461bfc738009d9ebe8025ea" -> Mt32RomStore.Kind.PCM to Family.CM32L
            else -> throw IOException("The selected ${kind.name} file is not a supported complete MT-32 or CM-32L ROM. " +
                "Choose a full ROM under Settings > MT-32 ROMs. Split ROM dumps and SoundFonts cannot be used here.")
        }
        if (actualKind != kind) throw IOException("Wrong ROM type: this is a ${family.label} ${actualKind.name} ROM, " +
            "not a ${kind.name} ROM. Use Choose ${actualKind.name} ROM under Settings > MT-32 ROMs.")
        return family
    }

    fun requireMatching(control: Family, pcm: Family) {
        if (control != pcm) throw IOException("Wrong ROM pair: ${control.label} control requires the matching " +
            "${control.pcmKiB} KiB ${control.label} PCM ROM, but the selected PCM ROM is ${pcm.label} (${pcm.pcmKiB} KiB). " +
            "Select a matching control and PCM pair under Settings > MT-32 ROMs.")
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
        if (!selected) throw IOException("MT-32 ROMs are missing or not configured. The kernel panic may be caused by missing MT-32 ROM files. Open Settings > MT-32 ROM settings and select both the Control ROM and PCM ROM before launching this game again.")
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
