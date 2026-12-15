package com.dos4all.providers

import java.io.IOException
import java.util.zip.ZipFile

internal object ExoDosConfig {
    private val name = Regex("[A-Za-z0-9_+\\$~-]{1,8}(?:\\.[A-Za-z0-9_+\\$~-]{1,3})?")
    private val sectionName = Regex("^\\[([a-z0-9]+)]$", RegexOption.IGNORE_CASE)
    private val mount = Regex("^mount\\s+c\\s+\\.\\\\eXoDOS\\\\([A-Za-z0-9_+\\$~-]{1,8})\\\\?$", RegexOption.IGNORE_CASE)

    fun translate(directory: String, configuration: String, zip: ZipFile): String {
        fun unsupported(reason: String): Nothing = throw IOException("Unsupported eXoDOS configuration: $reason")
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
                if (section !in setOf("sdl", "dosbox", "render", "cpu", "mixer", "midi",
                        "sblaster", "gus", "speaker", "joystick", "serial", "dos", "ipx", "autoexec")) {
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
            val value = line.substring(eq + 1).trim().lowercase()
            if (!seen.add("$section.$key")) unsupported("duplicate $section.$key")
            val output = when ("$section.$key") {
                "sdl.fullscreen" -> value == "false"
                "sdl.fulldouble" -> value == "false"
                "sdl.fullresolution" -> value == "0x0"
                "sdl.windowresolution" -> value == "1280x960"
                "sdl.output" -> value == "openglnb"
                "sdl.mapperfile" -> value == "mapper.map"
                "dosbox.machine" -> value == "svga_s3"
                "dosbox.memsize" -> value.toIntOrNull()?.let { it in 1..64 } == true
                "render.aspect" -> value in setOf("true", "false")
                "render.scaler" -> value == "normal2x"
                "cpu.core" -> value in setOf("auto", "normal", "simple")
                "cpu.cputype" -> value in setOf("auto", "386", "386_slow", "486_slow", "pentium_slow")
                "cpu.cycles" -> value == "auto" || value.toIntOrNull()?.let { it in 1..100000 } == true
                "mixer.prebuffer" -> value.toIntOrNull()?.let { it in 0..100 } == true
                "joystick.timed" -> value in setOf("true", "false")
                else -> false
            }
            if (!output) unsupported("$section.$key=$value")
            if (section != "sdl") settings.getOrPut(section) { mutableListOf() } += "$key=$value"
        }
        if ("[autoexec]" !in seen) unsupported("missing startup commands")
        var mounted = false
        var drive = false
        var exited = false
        var workingDirectory = ""
        var program: String? = null
        for ((index, raw) in commands.withIndex()) {
            val command = raw.trim()
            if (command.isEmpty()) continue
            val lower = command.lowercase()
            val mountedPath = mount.matchEntire(command)
            when {
                !mounted && lower == "cd .." -> Unit
                !mounted && mountedPath != null -> {
                    if (!mountedPath.groupValues[1].equals(directory, ignoreCase = true)) {
                        unsupported("mount does not match the game directory")
                    }
                    mounted = true
                }
                mounted && !drive && lower == "c:" -> drive = true
                !drive -> unsupported("startup command $command")
                program == null && lower == "cls" -> Unit
                program == null && lower.startsWith("cd ") -> {
                    val path = command.substring(3).trim().replace('\\', '/')
                    if (path.isEmpty() || path.split('/').any { !name.matches(it) }) {
                        unsupported("working directory $path")
                    }
                    workingDirectory = listOf(workingDirectory, path).filter(String::isNotEmpty).joinToString("/")
                }
                program != null && lower == "exit" && !exited -> exited = true
                program == null && name.matches(command) && !command.contains(".bat", ignoreCase = true) -> {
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
        val base = listOf(workingDirectory, program).filter(String::isNotEmpty).joinToString("/").lowercase()
        val names = if ('.' in program) listOf(base) else listOf("$base.exe", "$base.com")
        if (names.size == 1 && !names.single().endsWith(".exe") && !names.single().endsWith(".com")) {
            unsupported("startup is not a DOS executable")
        }
        val matches = names.filter(paths::contains)
        if (matches.size != 1) unsupported("startup executable is missing or ambiguous")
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
}
