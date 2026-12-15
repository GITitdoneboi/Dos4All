package com.dos4all.providers

import java.io.IOException
import java.util.zip.ZipFile

internal object ExoDosConfig {
    private val name = Regex("[A-Za-z0-9_+\\$~-]{1,8}(?:\\.[A-Za-z0-9_+\\$~-]{1,3})?")
    private val sectionName = Regex("^\\[([a-z0-9]+)]$", RegexOption.IGNORE_CASE)
    private val mount = Regex("^mount\\s+c\\s+\\.\\\\eXoDOS(?:\\\\([A-Za-z0-9_+\\$~-]{1,8}))?\\\\?$", RegexOption.IGNORE_CASE)
    private val call = Regex("^call\\s+([A-Za-z0-9_+\\$~-]{1,8}(?:\\.(?:bat|exe|com))?)$", RegexOption.IGNORE_CASE)
    private val machines = setOf("svga_s3", "cga", "tandy", "pcjr", "ega", "hercules",
        "svga_et3000", "svga_et4000", "svga_paradise", "vesa_nolfb", "vesa_oldvbe", "vgaonly")
    private val sampleRates = setOf("8000", "11025", "16000", "22050", "32000", "44100", "48000", "49716")

    fun translate(directory: String, configuration: String, zip: ZipFile, selectedSoundFont: Boolean = false): String {
        fun unsupported(reason: String): Nothing = throw IOException("Unsupported eXoDOS configuration: $reason")
        var sourceSection = ""
        var requestedBank: String? = null
        configuration.lineSequence().forEach { raw ->
            val line = raw.trim()
            val header = sectionName.matchEntire(line)
            if (header != null) sourceSection = header.groupValues[1].lowercase()
            else if (!line.startsWith("#") && !line.startsWith(";") && '=' in line) {
                val key = line.substringBefore('=').trim().lowercase()
                val value = line.substringAfter('=').trim()
                if ((sourceSection == "fluid" && key == "soundfont") ||
                    (sourceSection == "midi" && key == "fluid.soundfont") ||
                    (sourceSection == "midi" && key == "midiconfig" && value.endsWith(".sf2", true))) {
                    requestedBank = value
                }
            }
        }
        fun bankRequired(): Nothing = unsupported(
            "requested SoundFont '${requestedBank ?: "unspecified"}' is unavailable. Choose a local SF2 in this game's SoundFont settings; a different bank is an explicit override, not SoundCanvas"
        )
        val settings = linkedMapOf<String, MutableList<String>>()
        val commands = mutableListOf<String>()
        var section = ""
        val seen = mutableSetOf<String>()
        for (raw in configuration.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val header = sectionName.matchEntire(line)
            if (header != null) {
                section = header.groupValues[1].lowercase()
                if (!seen.add("[$section]")) unsupported("duplicate section $section")
                if (section == "mt32") unsupported("MT-32 requires an MT-32 emulator and ROMs; a SoundFont is not a substitute")
                if (section !in setOf("sdl", "dosbox", "render", "cpu", "mixer", "midi", "fluid",
                        "sblaster", "gus", "speaker", "joystick", "serial", "dos", "ipx", "pci", "autoexec")) {
                    unsupported("section $section")
                }
                continue
            }
            if (section == "autoexec") {
                commands += line.removePrefix("@").trim()
                continue
            }
            val eq = line.indexOf('=')
            if (section.isEmpty() || eq <= 0) unsupported("invalid setting")
            val key = line.substring(0, eq).trim().lowercase()
            val originalValue = line.substring(eq + 1).trim()
            val value = originalValue.lowercase()
            if (!seen.add("$section.$key")) unsupported("duplicate $section.$key")
            val output = when ("$section.$key") {
                "sdl.fullscreen", "sdl.fulldouble", "sdl.usescancodes", "sdl.autolock" -> value in setOf("true", "false")
                "sdl.fullresolution", "sdl.windowresolution" ->
                    value in setOf("desktop", "original") || Regex("[0-9]{1,5}x[0-9]{1,5}").matches(value)
                "sdl.priority" -> value.split(Regex("\\s*,\\s*|\\s+")).let { priorities ->
                    priorities.size == 2 && priorities.all {
                        it in setOf("lowest", "lower", "normal", "higher", "highest", "pause")
                    }
                }
                "sdl.output" -> value in setOf("opengl", "openglnb")
                "sdl.texture_renderer" -> value == "auto"
                "sdl.mapperfile" -> value == "mapper.map"
                "dosbox.machine" -> value in machines
                "dosbox.memsize" -> value.toIntOrNull()?.let { it in 1..64 } == true
                "dosbox.mcb_fault_strategy" -> unsupported(
                    "dosbox.mcb_fault_strategy=$value requires a DOSBox Staging memory-fault policy; " +
                        "the packaged backend has different fixed checks"
                )
                "render.aspect" -> value in setOf("true", "false")
                "render.scaler" -> value == "normal2x"
                "cpu.core" -> value in setOf("auto", "normal", "simple")
                "cpu.cputype" -> value in setOf("auto", "386", "386_slow", "486_slow", "pentium_slow")
                "cpu.cycles" -> value in setOf("auto", "max") ||
                    value.toIntOrNull()?.let { it in 1..100000 } == true
                "cpu.cycleup", "cpu.cycledown" -> value.toIntOrNull()?.let { it in 1..100000 } == true
                "mixer.prebuffer" -> value.toIntOrNull()?.let { it in 0..100 } == true
                "mixer.rate", "sblaster.oplrate" -> value in sampleRates
                "mixer.blocksize" -> value == "2048"
                "midi.mididevice" -> {
                    if (value in setOf("mt32", "mt-32")) unsupported("MT-32 requires an MT-32 emulator and ROMs; a SoundFont is not a substitute")
                    if (value == "fluidsynth" && !selectedSoundFont) bankRequired()
                    selectedSoundFont && value in setOf("fluidsynth", "default")
                }
                "midi.mpu401" -> {
                    if (!selectedSoundFont && value in setOf("intelligent", "uart")) bankRequired()
                    selectedSoundFont && value in setOf("intelligent", "uart")
                }
                "midi.midiconfig" -> {
                    if (!selectedSoundFont && value.endsWith(".sf2")) bankRequired()
                    selectedSoundFont && (value.isEmpty() || value.endsWith(".sf2"))
                }
                "midi.mt32.romdir" -> unsupported("MT-32 requires an MT-32 emulator and ROMs; a SoundFont is not a substitute")
                "fluid.soundfont", "midi.fluid.soundfont" -> {
                    if (!selectedSoundFont) bankRequired()
                    value.endsWith(".sf2")
                }
                "sblaster.irq" -> value in setOf("3", "5", "7", "9", "10", "11", "12")
                "joystick.timed" -> value in setOf("true", "false")
                "dos.xms", "dos.ems", "dos.umb" -> value in setOf("true", "false")
                else -> false
            }
            if (!output) unsupported("$section.$key=$value")
            if (section != "sdl") settings.getOrPut(section) { mutableListOf() } +=
                "$key=${if ("$section.$key" in setOf("fluid.soundfont", "midi.fluid.soundfont", "midi.midiconfig")) originalValue else value}"
        }
        if ("[autoexec]" !in seen) unsupported("missing startup commands")
        var mounted = false
        var drive = false
        var exited = false
        var mountedDirectory = ""
        var workingDirectory = ""
        var program: String? = null
        for ((index, raw) in commands.withIndex()) {
            val command = raw.trim()
            if (command.isEmpty()) continue
            val lower = command.lowercase()
            val mountedPath = mount.matchEntire(command)
            when {
                program == null && lower in setOf("cls", "echo off", "echo.") -> Unit
                !mounted && lower == "cd .." -> Unit
                !mounted && mountedPath != null -> {
                    mountedDirectory = mountedPath.groupValues[1]
                    if (mountedDirectory.isNotEmpty() && !mountedDirectory.equals(directory, ignoreCase = true)) {
                        unsupported("mount does not match the game directory")
                    }
                    mounted = true
                }
                mounted && !drive && lower == "c:" -> drive = true
                !drive -> unsupported("startup command $command")
                program == null && lower.startsWith("cd ") -> {
                    val path = command.substring(3).trim().replace('\\', '/')
                    if (path.isEmpty() || path.split('/').any { !name.matches(it) }) {
                        unsupported("working directory $path")
                    }
                    workingDirectory = listOf(workingDirectory, path).filter(String::isNotEmpty).joinToString("/")
                }
                program != null && lower == "exit" && !exited -> exited = true
                program == null && (call.matches(command) || name.matches(command)) -> {
                    program = command
                }
                else -> unsupported("startup command $command")
            }
            if (exited && commands.drop(index + 1).any { it.isNotBlank() }) unsupported("commands after exit")
        }
        if (!mounted || !drive || program == null) unsupported("missing single executable startup")
        val paths = mutableSetOf<String>()
        zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
            val lower = entry.name.lowercase()
            if (!paths.add(lower)) unsupported("case-colliding archive entries")
            if (lower == ".jsdos/dosbox.conf") unsupported("bundle already has its own startup configuration")
        }
        val requested = call.matchEntire(program)?.groupValues?.get(1) ?: program
        val directories = linkedSetOf(workingDirectory)
        if (mountedDirectory.isNotEmpty()) {
            directories += listOf(mountedDirectory, workingDirectory).filter(String::isNotEmpty).joinToString("/")
        }
        val matches = directories.flatMap { candidate ->
            executableCandidates(candidate, requested).filter(paths::contains).map { candidate to it }
        }
        if (matches.size != 1) {
            val reason = if (matches.isEmpty()) "missing" else "ambiguous"
            unsupported("startup '$program' is $reason in ${directories.joinToString { it.ifEmpty { "/" } }}")
        }
        val (resolvedDirectory, executable) = matches.single()
        workingDirectory = resolvedDirectory
        if (executable.endsWith(".bat")) {
            val entry = zip.entries().asSequence().single { it.name.equals(executable, ignoreCase = true) }
            if (entry.size !in 1..65536) unsupported("batch size is invalid")
            val data = zip.getInputStream(entry).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 65536 - output.size()) unsupported("batch exceeds the size limit")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            if (data.size.toLong() != entry.size) unsupported("batch size mismatch")
            validateBatch(data.toString(Charsets.ISO_8859_1), workingDirectory, paths)
        }
        return buildString {
            settings.forEach { (key, values) ->
                append("[$key]\n")
                values.forEach { append(it).append('\n') }
            }
            append("[autoexec]\n@echo off\nmount c .\nc:\n")
            if (workingDirectory.isNotEmpty()) append("cd \\").append(workingDirectory.replace('/', '\\')).append('\n')
            append(program).append('\n')
            if (exited) append("exit\n")
        }
    }

    private fun executableCandidates(directory: String, program: String): List<String> {
        val base = listOf(directory, program).filter(String::isNotEmpty).joinToString("/").lowercase()
        return if ('.' in program) {
            listOf(base).filter { it.substringAfterLast('.') in setOf("exe", "com", "bat") }
        } else listOf("$base.exe", "$base.com", "$base.bat")
    }

    private fun validateBatch(text: String, directory: String, paths: Set<String>) {
        fun unsupported(reason: String): Nothing = throw IOException("Unsupported eXoDOS batch: $reason")
        val labels = mutableSetOf<String>()
        val targets = mutableSetOf<String>()
        var executableCount = 0
        val label = Regex("^:([A-Za-z0-9_]{1,8})$")
        val jump = Regex("^(?:if\\s+errorlevel\\s*=?\\s*[1-9][0-9]*\\s+)?goto\\s+([A-Za-z0-9_]{1,8})$", RegexOption.IGNORE_CASE)
        val choice = Regex("^choice\\s+/c:[A-Za-z0-9]{1,36}\\s+/n(?:\\s+[A-Za-z0-9 .,!?':;-]+)?$", RegexOption.IGNORE_CASE)
        for (raw in text.trimEnd('\u001a').lineSequence()) {
            if (raw.any { it.code < 32 && it != '\t' }) unsupported("unsafe control character")
            val line = raw.trim().removePrefix("@").trim()
            if (line.isEmpty()) continue
            if (line.any { it in "&|<>%^" || it.code < 32 }) unsupported("unsafe command")
            val marker = label.matchEntire(line)
            val branch = jump.matchEntire(line)
            val arguments = line.split(Regex("\\s+"))
            val executable = arguments.first()
            when {
                marker != null -> if (!labels.add(marker.groupValues[1].lowercase())) unsupported("duplicate label")
                branch != null -> targets += branch.groupValues[1].lowercase()
                line.equals("cls", true) || line.equals("echo off", true) ||
                    line.equals("echo.", true) || line.startsWith("echo ", true) -> Unit
                choice.matches(line) -> Unit
                arguments.all(name::matches) -> {
                    val candidates = executableCandidates(directory, executable).filter(paths::contains)
                    if (candidates.size != 1 || candidates.single().endsWith(".bat")) {
                        unsupported("executable '$executable' is missing, ambiguous or another batch")
                    }
                    executableCount++
                }
                else -> unsupported("command $line")
            }
        }
        if (!labels.containsAll(targets)) unsupported("missing label: ${(targets - labels).joinToString()}")
        if (executableCount == 0) unsupported("no executable")
    }
}
