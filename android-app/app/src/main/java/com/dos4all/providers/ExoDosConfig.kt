package com.dos4all.providers

import com.dos4all.SoundFontConfiguration
import com.dos4all.Mt32Configuration
import java.io.IOException
import java.util.zip.ZipFile

internal object ExoDosConfig {
    private val name = Regex("[A-Za-z0-9_+\\$~-]{1,8}(?:\\.[A-Za-z0-9_+\\$~-]{1,3})?")
    private val sectionName = Regex("^\\[([a-z0-9]+)]$", RegexOption.IGNORE_CASE)
    private val mount = Regex("^mount\\s+c\\s+\\.\\\\eXoDOS(?:\\\\([A-Za-z0-9_+\\$~-]{1,8}))?\\\\?$", RegexOption.IGNORE_CASE)
    private val imageMount = Regex(
        """^imgmount\s+d\s+("[^"]+"|\S+)\s+-t\s+cdrom$""",
        RegexOption.IGNORE_CASE
    )
    private val directoryMount = Regex(
        """^mount\s+d\s+("[^"]+"|\S+)\s+-t\s+cdrom$""",
        RegexOption.IGNORE_CASE
    )
    private val floppyMount = Regex(
        """^mount\s+([ab])\s+\.\\eXoDOS\\([A-Za-z0-9_+$~\\.-]+)\s+-t\s+floppy$""",
        RegexOption.IGNORE_CASE
    )
    private val imageFilename = Regex("[A-Za-z0-9_+\\$~ .-]{1,251}\\.(?:cue|iso)", RegexOption.IGNORE_CASE)
    private val batchSwitch = Regex("/[A-Za-z0-9_+\\$~-]{1,64}")
    private val positionalArgument = Regex("%[1-9]")
    private val directoryCommand = Regex("^(?:cd|chdir)(?:\\s+(.*)|([.\\\\/].*))?$", RegexOption.IGNORE_CASE)
    private val call = Regex("^call\\s+([A-Za-z0-9_+\\$~-]{1,8}(?:\\.(?:bat|exe|com))?)$", RegexOption.IGNORE_CASE)
    private val machines = setOf("svga_s3", "cga", "tandy", "pcjr", "ega", "hercules",
        "svga_et3000", "svga_et4000", "svga_paradise", "vesa_nolfb", "vesa_oldvbe", "vgaonly")
    private val sampleRates = setOf("8000", "11025", "16000", "22050", "32000", "44100", "48000", "49716")

    fun prepareAudio(
        configuration: String,
        selectedSoundFont: Boolean = false,
        selectedMt32: Boolean = false,
        bestEffort: Boolean = false,
        approveBuiltInAudio: () -> Boolean
    ): String {
        var section = ""
        var requestsMt32 = false
        var requestsBank = false
        var midiDevice: String? = null
        var mpu: String? = null
        val seen = mutableSetOf<String>()
        configuration.lineSequence().forEach { raw ->
            val line = raw.trim()
            val header = sectionName.matchEntire(line)
            if (header != null) {
                section = header.groupValues[1].lowercase()
                if (!seen.add("[$section]") && !bestEffort) throw IOException("Unsupported eXoDOS configuration: duplicate section $section")
            } else if (section != "autoexec" && '=' in line && !line.startsWith("#") && !line.startsWith(";") &&
                !seen.add("$section.${line.substringBefore('=').trim().lowercase()}") && !bestEffort) {
                throw IOException("Unsupported eXoDOS configuration: duplicate setting in $section")
            }
            if (header == null && section == "midi" && !line.startsWith("#") && !line.startsWith(";") &&
                line.substringBefore('=').trim().equals("mididevice", true) &&
                line.substringAfter('=').trim().lowercase() in setOf("mt32", "mt-32")) {
                requestsMt32 = true
            }
            if (header == null && !line.startsWith("#") && !line.startsWith(";") && '=' in line) {
                val key = line.substringBefore('=').trim().lowercase()
                val value = line.substringAfter('=').trim().lowercase()
                if (section == "midi" && key == "mididevice") midiDevice = value
                if (section == "midi" && key == "mpu401") mpu = value
                if ((section == "fluid" && key == "soundfont") ||
                    (section == "midi" && key in setOf("fluid.soundfont", "midiconfig")) ||
                    (section == "fluidsynth" && key == "soundfont")) {
                    if (value.endsWith(".sf2")) requestsBank = true
                }
            }
        }
        val fallback = (requestsMt32 && !selectedMt32) || (!selectedSoundFont &&
            mpu != "none" && (requestsBank && midiDevice in setOf(null, "auto", "default", "fluidsynth") ||
                midiDevice in setOf("auto", "default")))
        if (fallback && !bestEffort && !approveBuiltInAudio()) {
            throw IOException("Requested MIDI audio is unavailable. Built-in AdLib fallback was not approved.")
        }
        section = ""
        return buildString {
            if (fallback) append(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE).append('\n')
            val source = if (requestsMt32 && selectedMt32) Mt32Configuration.apply(configuration, true) else configuration
            source.lineSequence().forEach { raw ->
                val line = raw.trim()
                val header = sectionName.matchEntire(line)
                if (header != null) section = header.groupValues[1].lowercase()
                if (section == "mt32") return@forEach
                if (header != null) {
                    if (fallback && section == "autoexec" && "[midi]" !in seen) {
                        append("[midi]\nmididevice=none\nmpu401=none\n")
                    }
                    if (fallback && section == "autoexec" && "[sblaster]" !in seen) {
                        append("[sblaster]\nsbtype=sb16\noplmode=opl2\n")
                    }
                    append(raw).append('\n')
                    if (fallback && section == "midi") {
                        append("mpu401=none\n")
                        if (midiDevice == null) append("mididevice=none\n")
                    }
                    if (fallback && section == "sblaster") append("sbtype=sb16\noplmode=opl2\n")
                } else {
                    val key = line.substringBefore('=').trim().lowercase()
                    val setting = '=' in line && !line.startsWith("#") && !line.startsWith(";")
                    if (fallback && setting) {
                        val value = line.substringAfter('=').trim().lowercase()
                        val supported = when ("$section.$key") {
                            "midi.mpu401" -> value in setOf("none", "intelligent", "uart")
                            "midi.midiconfig" -> value.isEmpty() || value.endsWith(".sf2")
                            "fluid.soundfont", "midi.fluid.soundfont" -> value.endsWith(".sf2")
                            else -> true
                        }
                        if (!supported && !bestEffort) throw IOException("Unsupported eXoDOS configuration: $section.$key=$value")
                    }
                    when {
                        setting && section == "midi" && key.startsWith("mt32.") -> Unit
                        fallback && setting && section in setOf("fluid", "fluidsynth") && key == "soundfont" -> Unit
                        fallback && setting && section == "midi" &&
                            key in setOf("mpu401", "midiconfig", "fluid.soundfont") -> Unit
                        fallback && setting && section == "midi" && key == "mididevice" ->
                            append("mididevice=none\n")
                        fallback && setting && section == "sblaster" && key in setOf("sbtype", "oplmode") -> Unit
                        else -> append(raw).append('\n')
                    }
                }
            }
        }
    }

    fun translate(
        directory: String, configuration: String, zip: ZipFile, selectedSoundFont: Boolean = false,
        selectedMt32: Boolean = false,
        approveMcbCompatibility: () -> Boolean = { false },
        bestEffort: Boolean = false
    ): String {
        fun unsupported(reason: String): Nothing = throw IOException("Unsupported eXoDOS configuration: $reason")
        val mt32Mode = selectedMt32 && Mt32Configuration.requests(configuration)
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
                    (sourceSection == "fluidsynth" && key == "soundfont") ||
                    (sourceSection == "midi" && key == "fluid.soundfont") ||
                    (sourceSection == "midi" && key == "midiconfig" && value.endsWith(".sf2", true))) {
                    requestedBank = value
                }
            }
        }
        fun bankRequired(): Nothing = unsupported(
            "requested SoundFont '${requestedBank ?: "unspecified"}' is unavailable. Choose a local SF2 using MIDI on the library screen or this game's SoundFont settings; a different bank is an explicit override, not SoundCanvas"
        )
        val settings = linkedMapOf<String, MutableList<String>>()
        val commands = mutableListOf<String>()
        var section = ""
        var mcbCompatibility = false
        var videoMemoryCompatibility = false
        var monochromeCompatibility: String? = null
        var stagingCompatibility = false
        var oplCompatibility = false
        val seen = mutableSetOf<String>()
        for (raw in configuration.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val header = sectionName.matchEntire(line)
            if (header != null) {
                section = header.groupValues[1].lowercase()
                if (!seen.add("[$section]") && !bestEffort) unsupported("duplicate section $section")
                if (section == "mt32") {
                    if (mt32Mode && selectedMt32) {
                        continue
                    }
                    if (!approveMcbCompatibility()) {
                        unsupported("MT-32 ROMs are missing or not configured. The kernel panic may be caused by missing MT-32 ROM files. Open Settings > MT-32 ROM settings and select both the Control ROM and PCM ROM before launching this game again. A SoundFont is not a substitute.")
                    }
                    stagingCompatibility = true
                    continue
                }
                if (section !in setOf("sdl", "dosbox", "render", "cpu", "mixer", "midi", "fluid",
                        "sblaster", "gus", "speaker", "joystick", "serial", "dos", "ipx", "pci",
                        "composite", "voodoo", "mouse", "reelmagic", "imfc", "innovation",
                        "ethernet", "fluidsynth", "autoexec")) {
                    if (bestEffort) continue else unsupported("section $section")
                }
                continue
            }
            if (section == "mt32" && !mt32Mode) continue
            if (bestEffort && section !in setOf("sdl", "dosbox", "render", "cpu", "mixer", "midi", "fluid",
                    "sblaster", "gus", "speaker", "joystick", "serial", "dos", "ipx", "pci",
                    "composite", "voodoo", "mouse", "reelmagic", "imfc", "innovation",
                    "ethernet", "fluidsynth", "autoexec")) continue
            if (section == "autoexec") {
                commands += line.removePrefix("@").trim()
                continue
            }
            val eq = line.indexOf('=')
            if (section.isEmpty() || eq <= 0) {
                if (bestEffort) continue else unsupported("invalid setting")
            }
            val key = line.substring(0, eq).trim().lowercase()
            val originalValue = line.substring(eq + 1).trim()
            val value = originalValue.lowercase()
            if (!seen.add("$section.$key") && !bestEffort) unsupported("duplicate $section.$key")
            if (bestEffort && section in setOf("midi", "fluid", "fluidsynth") &&
                key in setOf("mididevice", "mpu401", "midiconfig", "fluid.soundfont", "soundfont", "gain")) continue
            if (mt32Mode && "$section.$key" in setOf("fluid.soundfont", "midi.fluid.soundfont")) {
                if (!value.endsWith(".sf2")) unsupported("$section.$key=$value")
                settings.getOrPut(section) { mutableListOf() } += "# Inactive FluidSynth setting: $key=$originalValue"
                continue
            }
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
                "dosbox.vmemsize" -> {
                    if (value != "auto" || !approveMcbCompatibility()) {
                        unsupported(
                            "dosbox.vmemsize=$value requires DOSBox Staging video-memory settings; " +
                                "the packaged backend uses classic fixed video memory"
                        )
                    }
                    videoMemoryCompatibility = true
                    continue
                }
                "dosbox.mcb_fault_strategy" -> {
                    if (value != "deny" || !approveMcbCompatibility()) {
                        unsupported(
                            "dosbox.mcb_fault_strategy=$value requires a DOSBox Staging memory-fault policy; " +
                                "the packaged backend has different fixed checks"
                        )
                    }
                    mcbCompatibility = true
                    continue
                }
                "render.aspect" -> value in setOf("true", "false")
                "render.glshader" -> {
                    if (!approveMcbCompatibility()) unsupported("render.glshader=$value requires a Staging shader; the classic backend uses fixed rendering")
                    stagingCompatibility = true
                    continue
                }
                "render.integer_scaling" -> {
                    if (value !in setOf("auto", "true", "false") || !approveMcbCompatibility()) {
                        unsupported("render.integer_scaling=$value requires Staging scaling compatibility")
                    }
                    stagingCompatibility = true
                    continue
                }
                "render.monochrome_palette" -> {
                    if (value !in setOf("white", "amber", "green", "gray", "grey")) {
                        unsupported("render.monochrome_palette=$value is unsupported")
                    }
                    monochromeCompatibility = value
                    continue
                }
                "render.scaler" -> value == "normal2x"
                "cpu.core" -> {
                    if (value == "dynamic") {
                        if (!approveMcbCompatibility()) unsupported("cpu.core=dynamic requires the classic interpreter")
                        settings.getOrPut("cpu") { mutableListOf() } += "core=normal"
                        stagingCompatibility = true
                        continue
                    }
                    value in setOf("auto", "normal", "simple")
                }
                "cpu.cputype" -> value in setOf("auto", "386", "386_slow", "486_slow", "pentium_slow", "386_prefetch")
                "cpu.cycles" -> value in setOf("auto", "max") ||
                    value.toIntOrNull()?.let { it in 1..100000 } == true
                "cpu.cpu_cycles" -> {
                    val cycles = value.toIntOrNull()?.takeIf { it in 1..100000 }
                    if (cycles == null) false else {
                        settings.getOrPut("cpu") { mutableListOf() } += "cycles=$cycles"
                        continue
                    }
                }
                "cpu.cpu_cycles_protected", "cpu.cpu_throttle" -> {
                    if (!approveMcbCompatibility()) unsupported("$section.$key=$value requires Staging CPU compatibility")
                    stagingCompatibility = true
                    continue
                }
                "cpu.cycleup", "cpu.cycledown" -> value.toIntOrNull()?.let { it in 1..100000 } == true
                "mixer.prebuffer" -> value.toIntOrNull()?.let { it in 0..100 } == true
                "mixer.rate", "sblaster.oplrate" -> value in sampleRates
                "mixer.blocksize" -> value == "2048"
                "composite.composite", "composite.era", "composite.hue",
                    "composite.saturation", "composite.contrast", "composite.brightness",
                    "composite.convergence" -> {
                        if (!approveMcbCompatibility()) unsupported("$section.$key=$value requires Staging composite compatibility")
                        stagingCompatibility = true
                        continue
                    }
                "voodoo.voodoo", "voodoo.voodoo_memsize", "voodoo.voodoo_threads",
                    "voodoo.voodoo_multithreading",
                    "voodoo.voodoo_bilinear_filtering", "voodoo.voodoo_perf" -> {
                        if (key == "voodoo_multithreading" && value !in setOf("true", "false")) {
                            unsupported("$section.$key=$value")
                        }
                        if (("$section.$key" == "voodoo.voodoo" && value == "false")) {
                            stagingCompatibility = true
                            continue
                        }
                        if (!approveMcbCompatibility()) unsupported("$section.$key=$value requires Staging Voodoo compatibility")
                        stagingCompatibility = true
                        continue
                    }
                "mouse.mouse_capture", "mouse.mouse_middle_release", "mouse.mouse_multi_display_aware",
                    "mouse.mouse_sensitivity", "mouse.mouse_raw_input", "mouse.dos_mouse_driver",
                    "mouse.dos_mouse_immediate", "mouse.ps2_mouse_model", "mouse.com_mouse_model" -> {
                        if (!approveMcbCompatibility()) unsupported("$section.$key=$value requires Staging mouse compatibility")
                        stagingCompatibility = true
                        continue
                    }
                "midi.mididevice" -> {
                    if (value in setOf("mt32", "mt-32") && !mt32Mode) unsupported("MT-32 ROMs are missing or not configured. The kernel panic may be caused by missing MT-32 ROM files. Open Settings > MT-32 ROM settings and select both the Control ROM and PCM ROM before launching this game again.")
                    if (value == "fluidsynth" && !selectedSoundFont) bankRequired()
                    value == "none" || mt32Mode && value == "mt32" ||
                        selectedSoundFont && value in setOf("fluidsynth", "default", "auto")
                }
                "midi.mpu401" -> {
                    if (!selectedSoundFont && !mt32Mode && value in setOf("intelligent", "uart")) bankRequired()
                    value == "none" || (selectedSoundFont || mt32Mode) && value in setOf("intelligent", "uart")
                }
                "midi.midiconfig" -> {
                    if (!selectedSoundFont && value.endsWith(".sf2")) bankRequired()
                    mt32Mode && value.isEmpty() || selectedSoundFont && (value.isEmpty() || value.endsWith(".sf2"))
                }
                "midi.mt32.romdir" -> unsupported("MT-32 ROMs are missing or not configured. The kernel panic may be caused by missing MT-32 ROM files. Open Settings > MT-32 ROM settings and select both the Control ROM and PCM ROM before launching this game again. A SoundFont is not a substitute.")
                "sblaster.sb_filter" -> {
                    if (value !in setOf("auto", "sb1", "sb2", "sbpro1", "sbpro2", "sb16", "modern", "off")) {
                        unsupported("sblaster.sb_filter=$value is unsupported")
                    }
                    if (!approveMcbCompatibility()) unsupported("sblaster.sb_filter=$value requires Staging sound-filter compatibility")
                    stagingCompatibility = true
                    continue
                }
                "fluid.soundfont", "midi.fluid.soundfont" -> {
                    if (!selectedSoundFont) bankRequired()
                    value.endsWith(".sf2")
                }
                "fluidsynth.soundfont" -> {
                    if (value.endsWith(".sf2") && selectedSoundFont) {
                        if (!seen.add("fluid.soundfont")) unsupported("multiple SoundFont settings")
                        settings.getOrPut("fluid") { mutableListOf() } += "soundfont=$originalValue"
                        continue
                    }
                    if (value.endsWith(".sf2")) bankRequired()
                    unsupported("fluidsynth.soundfont=$value")
                }
                "fluidsynth.gain", "fluid.gain", "midi.fluid.gain" -> {
                    if (value.toDoubleOrNull()?.let { it.isFinite() && it in 0.0..10.0 } != true ||
                        !approveMcbCompatibility()) {
                        unsupported("$section.$key=$value requires FluidSynth gain compatibility")
                    }
                    stagingCompatibility = true
                    continue
                }
                "sblaster.irq" -> value in setOf("3", "5", "7", "9", "10", "11", "12")
                "sblaster.sbtype" -> value in setOf("sb1", "sb2", "sbpro1", "sbpro2", "sb16", "gb", "none")
                "sblaster.sbbase" -> value in setOf("220", "240", "260", "280", "2a0", "2c0", "2e0", "300")
                "sblaster.dma", "sblaster.hdma" -> value in setOf("0", "1", "3", "5", "6", "7")
                "sblaster.sbmixer" -> value in setOf("true", "false")
                "sblaster.oplmode" -> value in setOf("auto", "cms", "opl2", "dualopl2", "opl3", "opl3gold", "none")
                "sblaster.oplemu" -> {
                    if (value == "nuked") {
                        if (!approveMcbCompatibility()) unsupported("sblaster.oplemu=nuked requires an alternative OPL emulator")
                        settings.getOrPut("sblaster") { mutableListOf() } += "oplemu=default"
                        oplCompatibility = true
                        continue
                    }
                    value in setOf("default", "compat", "fast", "mame")
                }
                "sblaster.cms" -> {
                    if (!approveMcbCompatibility()) unsupported("sblaster.cms=$value requires Staging CMS compatibility")
                    stagingCompatibility = true
                    continue
                }
                "gus.gus" -> value in setOf("true", "false")
                "gus.gusrate" -> value in sampleRates
                "gus.gusbase" -> value in setOf("240", "220", "260", "280", "2a0", "2c0", "2e0", "300")
                "gus.gusirq" -> value in setOf("5", "3", "7", "9", "10", "11", "12")
                "gus.gusdma" -> value in setOf("3", "0", "1", "5", "6", "7")
                "gus.ultradir" -> value.isNotBlank() && value.none { it in "<>|&^%" }
                "speaker.pcspeaker" -> {
                    if (value in setOf("true", "false")) {
                        true
                    } else if (value in setOf("off", "none")) {
                        settings.getOrPut("speaker") { mutableListOf() } += "pcspeaker=false"
                        continue
                    } else if (value in setOf("impulse", "discrete") && approveMcbCompatibility()) {
                        stagingCompatibility = true
                        continue
                    } else {
                        unsupported("speaker.pcspeaker=$value requires recognized classic PC-speaker behavior")
                    }
                }
                "speaker.disney" -> value in setOf("true", "false")
                "speaker.tandy" -> value in setOf("on", "off", "auto")
                "speaker.ps1audio" -> value == "false"
                "speaker.lpt_dac" -> {
                    if (value in setOf("none", "off", "false")) true
                    else {
                        if (!approveMcbCompatibility()) unsupported("speaker.lpt_dac=$value requires Staging DAC compatibility")
                        stagingCompatibility = true
                        continue
                    }
                }
                "joystick.joysticktype" -> value in setOf("auto", "2axis", "4axis", "4axis_2", "fcs", "ch", "none")
                "joystick.timed", "joystick.autofire", "joystick.buttonwrap", "joystick.circularinput",
                    "joystick.use_joy_calibration_hotkeys" -> value in setOf("true", "false")
                "joystick.deadzone" -> value.toIntOrNull()?.let { it in 0..100 } == true
                "joystick.joy_x_calibration", "joystick.joy_y_calibration" -> {
                    if (value != "auto" || !approveMcbCompatibility()) {
                        unsupported("$section.$key=$value requires Staging joystick calibration compatibility")
                    }
                    stagingCompatibility = true
                    continue
                }
                "dos.xms", "dos.ems", "dos.umb" -> value in setOf("true", "false")
                "dos.keyboardlayout" -> value == "none"
                "dos.ver" -> {
                    if (value != "5.0" || !approveMcbCompatibility()) {
                        unsupported("dos.ver=$value requires Staging DOS-version compatibility")
                    }
                    stagingCompatibility = true
                    continue
                }
                "ipx.ipx" -> value in setOf("true", "false")
                "serial.serial1" -> value == "dummy"
                "serial.phonebookfile" -> {
                    if (!approveMcbCompatibility()) unsupported("serial.phonebookfile requires Staging serial compatibility")
                    stagingCompatibility = true
                    continue
                }
                "imfc.imfc" -> {
                    if (value == "false") true
                    else if (value == "true" && approveMcbCompatibility()) {
                        stagingCompatibility = true
                        continue
                    } else {
                        unsupported("imfc.imfc=$value requires Staging IBM Music Feature Card compatibility; the pinned core has no IMFC emulation")
                    }
                }
                "innovation.sidmodel" -> value == "none"
                "reelmagic.reelmagic" -> value == "off"
                "reelmagic.reelmagic_key", "reelmagic.reelmagic_fcode" -> {
                    if (!approveMcbCompatibility()) unsupported("$section.$key=$value requires Staging ReelMagic compatibility")
                    stagingCompatibility = true
                    continue
                }
                "ethernet.ne2000" -> value == "false"
                "ethernet.nicbase", "ethernet.nicirq", "ethernet.macaddr",
                    "ethernet.tcp_port_forwards", "ethernet.udp_port_forwards" -> {
                        stagingCompatibility = true
                        continue
                    }
                else -> false
            }
            if (!output) {
                if (bestEffort) continue else unsupported("$section.$key=$value")
            }
            if (section != "sdl") settings.getOrPut(section) { mutableListOf() } +=
                "$key=${if ("$section.$key" in setOf("fluid.soundfont", "midi.fluid.soundfont", "midi.midiconfig")) originalValue else value}"
        }
        val cpuSettings = settings["cpu"].orEmpty()
        if ("cputype=386_prefetch" in cpuSettings && "core=simple" in cpuSettings) {
            if (bestEffort) settings["cpu"] = cpuSettings.filterNot { it == "core=simple" }.toMutableList()
            else unsupported("cpu.cputype=386_prefetch requires cpu.core=auto or normal")
        }
        if ("[autoexec]" !in seen && !bestEffort) unsupported("missing startup commands")
        if (bestEffort) return bestEffortTranslation(directory, settings, commands, zip)
        var mounted = false
        var drive = false
        var exited = false
        var mountedDirectory = ""
        var workingDirectory = ""
        var program: String? = null
        var disc: ExoDosDisc? = null
        var cdDirectory: String? = null
        var discDrive = false
        val floppyDirectories = linkedMapOf<String, String>()
        for ((index, raw) in commands.withIndex()) {
            val command = raw.trim()
            if (command.isEmpty()) continue
            val lower = command.lowercase()
            val mountedPath = mount.matchEntire(command)
            val imagePath = imageMount.matchEntire(command)
            val directoryPath = directoryMount.matchEntire(command)
            val floppyPath = floppyMount.matchEntire(command)
            val requestedDirectory = directoryArgument(command)
            when {
                program == null && lower in setOf("cls", "echo off", "echo.") -> Unit
                !mounted && requestedDirectory == ".." -> Unit
                !mounted && mountedPath != null -> {
                    mountedDirectory = mountedPath.groupValues[1]
                    if (mountedDirectory.isNotEmpty() && !mountedDirectory.equals(directory, ignoreCase = true)) {
                        unsupported("mount does not match the game directory")
                    }
                    mounted = true
                }
                mounted && !drive && floppyPath != null -> {
                    val letter = floppyPath.groupValues[1].lowercase()
                    val path = floppyPath.groupValues[2].replace('\\', '/').trimEnd('/')
                    if (path.split('/').any { !name.matches(it) } ||
                        !path.substringBefore('/').equals(directory, true)) {
                        unsupported("floppy drive $letter requires a directory from another game or an unsafe path")
                    }
                    if (floppyDirectories.putIfAbsent(letter, path) != null) unsupported("duplicate floppy drive $letter")
                }
                mounted && !drive && disc == null && cdDirectory == null && directoryPath != null -> {
                    val mountedCd = directoryPath.groupValues[1].removeSurrounding("\"").replace('\\', '/')
                    if (!mountedCd.startsWith("./eXoDOS/", true)) unsupported("CD directory mount path")
                    val path = mountedCd.substring("./eXoDOS/".length).trimEnd('/')
                    if (path.split('/').any { !name.matches(it) } ||
                        !path.substringBefore('/').equals(directory, true)) unsupported("CD directory mount path")
                    cdDirectory = path
                }
                mounted && !drive && disc == null && cdDirectory == null && imagePath != null -> {
                    val mountedImage = imagePath.groupValues[1].removeSurrounding("\"").replace('\\', '/')
                    if (!mountedImage.startsWith("./eXoDOS/", true)) unsupported("image mount path")
                    val path = mountedImage.substring("./eXoDOS/".length)
                    val components = path.split('/')
                    if (components.dropLast(1).any { !name.matches(it) } ||
                        !imageFilename.matches(components.last()) ||
                        !path.substringBefore('/').equals(directory, true)) unsupported("image mount path")
                    disc = ExoDosDisc.inspect(zip, path)
                }
                mounted && !drive && (lower == "c:" || (lower == "d:" && disc != null)) -> {
                    drive = true
                    discDrive = lower == "d:"
                }
                lower == "cls" || lower == "echo off" || lower == "echo." ||
                    lower.startsWith("echo ") || lower == "pause" ||
                    requestedDirectory == "" ||
                    Regex("^set\\s+[A-Za-z_][A-Za-z0-9_]*=[^%&|<>^]*$", RegexOption.IGNORE_CASE).matches(command) ->
                    Unit
                !drive -> unsupported("startup command $command")
                program == null && requestedDirectory != null -> {
                    workingDirectory = normalizedDirectory(workingDirectory, requestedDirectory)
                        ?: unsupported("working directory $requestedDirectory")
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
        val archiveDirectories = mutableSetOf("")
        zip.entries().asSequence().forEach { entry ->
            val components = entry.name.lowercase().trimEnd('/').split('/')
            for (count in 1..(components.size - if (entry.isDirectory) 0 else 1)) {
                archiveDirectories += components.take(count).joinToString("/")
            }
            if (entry.isDirectory) return@forEach
            val lower = entry.name.lowercase()
            if (!paths.add(lower)) unsupported("case-colliding archive entries")
            if (lower == ".jsdos/dosbox.conf") unsupported("bundle already has its own startup configuration")
        }
        cdDirectory?.let {
            if (it.lowercase() !in archiveDirectories) unsupported("CD directory '$it' is missing")
        }
        floppyDirectories.forEach { (letter, path) ->
            if (path.lowercase() !in archiveDirectories) unsupported("floppy drive $letter directory '$path' is missing")
        }
        val requested = call.matchEntire(program)?.groupValues?.get(1) ?: program
        val directories = linkedSetOf(workingDirectory)
        if (!discDrive && mountedDirectory.isNotEmpty()) {
            directories += listOf(mountedDirectory, workingDirectory).filter(String::isNotEmpty).joinToString("/")
        }
        val startupPaths = if (discDrive) requireNotNull(disc).files else paths
        val matches = directories.flatMap { candidate ->
            executableCandidates(candidate, requested).filter(startupPaths::contains).map { candidate to it }
        }
        if (matches.size != 1) {
            val reason = if (matches.isEmpty()) "missing" else "ambiguous"
            unsupported("startup '$program' is $reason in ${directories.joinToString { it.ifEmpty { "/" } }}")
        }
        val (resolvedDirectory, executable) = matches.single()
        workingDirectory = resolvedDirectory
        if (executable.endsWith(".bat")) {
            if (discDrive) {
                val mountedDisc = requireNotNull(disc)
                validateBatch(mountedDisc.batches.getValue(executable), workingDirectory,
                    mountedDisc.files, mountedDisc.directories)
            } else {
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
                validateBatch(data.toString(Charsets.ISO_8859_1), workingDirectory, paths, archiveDirectories)
            }
        }
        return buildString {
            if (mcbCompatibility) {
                append("# Dos4All: user approved classic memory checks instead of dosbox.mcb_fault_strategy=deny\n")
            }
            if (videoMemoryCompatibility) {
                append("# Dos4All: user approved classic video memory instead of dosbox.vmemsize=auto\n")
            }
            if (stagingCompatibility) {
                append("# Dos4All: user approved classic-core compatibility for Staging-only settings\n")
            }
            if (oplCompatibility) {
                append("# Dos4All: user approved default OPL emulation instead of Nuked OPL\n")
            }
            monochromeCompatibility?.let { palette ->
                append("# Dos4All: Staging render.monochrome_palette=$palette is not a classic-core setting; ")
                append("classic Hercules can use F11 for white, amber or green where supported\n")
            }
            settings.forEach { (key, values) ->
                append("[$key]\n")
                values.forEach { append(it).append('\n') }
            }
            append("[autoexec]\n@echo off\nmount c ")
            append(if (discDrive && mountedDirectory.isNotEmpty()) mountedDirectory else ".")
            append('\n')
            floppyDirectories.forEach { (letter, path) ->
                append("mount ").append(letter).append(" \"").append(path.replace('/', '\\'))
                    .append("\" -t floppy\n")
            }
            append("c:\n")
            disc?.let { append("imgmount d \"").append(it.path).append("\" -t cdrom\n") }
            cdDirectory?.let { append("mount d \"").append(it.replace('/', '\\')).append("\" -t cdrom\n") }
            if (discDrive) append("d:\n")
            if (workingDirectory.isNotEmpty()) append("cd \\").append(workingDirectory.replace('/', '\\')).append('\n')
            append(program).append('\n')
            if (exited) append("exit\n")
        }
    }

    private fun automaticCuePath(zip: ZipFile): String? {
        val entries = zip.entries().asSequence().filter { !it.isDirectory }.toList()
        val entryPaths = entries.map { it.name.lowercase() }.toSet()
        val candidates = entries.filter { it.name.endsWith(".cue", true) && it.size in 1L..65536L }
            .mapNotNull { cue ->
                val pathParts = cue.name.replace('\\', '/').split('/')
                if (pathParts.any { it.isEmpty() || it == "." || it == ".." } ||
                    cue.name.startsWith('/') || '\\' in cue.name) return@mapNotNull null
                val text = runCatching {
                    zip.getInputStream(cue).use { input -> input.readBytes().toString(Charsets.ISO_8859_1) }
                }.getOrNull() ?: return@mapNotNull null
                val fileLines = text.lineSequence().map(String::trim)
                    .filter { it.startsWith("FILE ", true) }.toList()
                val filePattern = Regex("""^FILE\s+"([^"]{1,251})"\s+BINARY$""", RegexOption.IGNORE_CASE)
                val references = fileLines.mapNotNull { filePattern.matchEntire(it)?.groupValues?.get(1) }
                val hasDataTrack = Regex("""^\s*TRACK\s+\d{1,2}\s+MODE1/(?:2048|2352)\s*$""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)).containsMatchIn(text)
                if (fileLines.isEmpty() || references.size != fileLines.size || !hasDataTrack) return@mapNotNull null
                val parent = cue.name.substringBeforeLast('/', "")
                val validReferences = references.all { reference ->
                    val name = reference.replace('\\', '/')
                    if (name.contains('/') || name in setOf(".", "..") || ':' in name ||
                        !name.substringAfterLast('.', "").lowercase().let { it in setOf("bin", "img", "iso") }) {
                        false
                    } else {
                        val imagePath = listOf(parent, name).filter(String::isNotEmpty).joinToString("/")
                        imagePath.lowercase() in entryPaths &&
                            entries.firstOrNull { it.name.equals(imagePath, true) }?.size?.let { it in 1L..(1024L * 1024L * 1024L) } == true
                    }
                }
                cue.name.takeIf { validReferences }
            }
        return candidates.singleOrNull()
    }

    /**
     * Catalogue-wide fallback: preserve the game's own DOS startup commands and let DOSBox
     * interpret them. Only standard eXoDOS archive mounts are rewritten; unsafe external mounts
     * are ignored. ZIP path validation remains enforced by the bundle writer.
     */
    private fun bestEffortTranslation(
        directory: String,
        settings: LinkedHashMap<String, MutableList<String>>,
        commands: List<String>,
        zip: ZipFile
    ): String {
        val archiveDirectories = linkedSetOf("")
        zip.entries().asSequence().forEach { entry ->
            val path = entry.name.replace('\\', '/').trimEnd('/').lowercase()
            if (path.isEmpty()) return@forEach
            val parts = path.split('/')
            val limit = if (entry.isDirectory) parts.size else parts.size - 1
            for (count in 1..limit) archiveDirectories += parts.take(count).joinToString("/")
        }

        fun archivePath(raw: String): String? {
            val path = raw.removeSurrounding("\"").replace('\\', '/')
            if (!path.startsWith("./eXoDOS/", true)) return null
            val relative = path.substring("./eXoDOS/".length).trimEnd('/')
            val parts = relative.split('/')
            if (parts.isEmpty() || parts.any { it.isEmpty() || it == "." || it == ".." || !name.matches(it) }) return null
            return parts.joinToString("/")
        }

        val hasExplicitCdMount = commands.any { raw ->
            val command = raw.trim().removePrefix("@").trim()
            imageMount.matches(command) || directoryMount.matches(command) ||
                Regex("(?i)^(?:imgmount|mount)\\s+d\\b").containsMatchIn(command)
        }
        val automaticCue = if (hasExplicitCdMount) null else automaticCuePath(zip)
        val floppy = linkedMapOf<String, String>()
        val startup = mutableListOf<String>()
        var hasCdDrive = automaticCue != null
        var disc: ExoDosDisc? = automaticCue?.let { ExoDosDisc(it, emptySet(), emptySet(), emptyMap()) }
        var cdDirectory: String? = null
        var explicitDirectory = false
        var defaultDirectory: String? = null
        var currentDirectory = ""

        for (raw in commands) {
            val command = raw.trim().removePrefix("@").trim()
            if (command.isEmpty()) continue
            val lower = command.lowercase()
            val image = imageMount.matchEntire(command)
            val cdMount = directoryMount.matchEntire(command)
            val floppyMatch = floppyMount.matchEntire(command)
            when {
                mount.matchEntire(command) != null -> Unit
                lower == "c:" -> Unit
                image != null -> {
                    val path = archivePath(image.groupValues[1])
                    if (path != null && path.substringBefore('/').equals(directory, true)) {
                        // Keep an archive-contained CD mount when ISO inspection cannot parse the disc.
                        val inspected = runCatching { ExoDosDisc.inspect(zip, path) }.getOrNull()
                        disc = inspected ?: ExoDosDisc(path, emptySet(), emptySet(), emptyMap())
                        hasCdDrive = true
                    }
                }
                cdMount != null -> {
                    val path = archivePath(cdMount.groupValues[1])
                    if (path != null && path.substringBefore('/').equals(directory, true) &&
                        path.lowercase() in archiveDirectories) {
                        cdDirectory = path
                        hasCdDrive = true
                    }
                }
                floppyMatch != null -> {
                    val letter = floppyMatch.groupValues[1].lowercase()
                    val path = archivePath(".\\eXoDOS\\${floppyMatch.groupValues[2]}")
                    if (path != null && path.substringBefore('/').equals(directory, true) &&
                        path.lowercase() in archiveDirectories) floppy.putIfAbsent(letter, path)
                }
                lower == "d:" -> if (hasCdDrive) startup += "d:"
                lower.startsWith("mount ") || lower.startsWith("imgmount ") -> Unit
                directoryArgument(command) != null -> {
                    val requested = directoryArgument(command).orEmpty()
                    if (!(requested == ".." && currentDirectory.isEmpty())) {
                        val rootResolved = normalizedDirectory(currentDirectory, requested)
                        val gameRoot = directory.takeIf {
                            currentDirectory.isEmpty() && !requested.replace('\\', '/').startsWith('/') &&
                                it.lowercase() in archiveDirectories
                        }
                        val gameResolved = gameRoot?.let { base ->
                            normalizedDirectory(base, requested)?.takeIf { it.lowercase() in archiveDirectories }
                        }
                        val resolved = when {
                            rootResolved != null && rootResolved.lowercase() in archiveDirectories -> rootResolved
                            gameResolved != null -> {
                                if (defaultDirectory == null) defaultDirectory = gameRoot
                                gameResolved
                            }
                            else -> rootResolved
                        }
                        if (resolved != null) {
                            currentDirectory = resolved
                            explicitDirectory = true
                            startup += command
                        }
                    }
                }
                else -> startup += command
            }
        }

        if (defaultDirectory == null && !explicitDirectory && directory.lowercase() in archiveDirectories) {
            defaultDirectory = directory
        }
        return buildString {
            settings.forEach { (section, values) ->
                if (values.isNotEmpty()) {
                    append("[").append(section).append("]\n")
                    values.distinct().forEach { append(it).append('\n') }
                }
            }
            append("[autoexec]\n@echo off\nmount c .\nc:\n")
            floppy.forEach { (letter, path) ->
                append("mount ").append(letter).append(" \"").append(path)
                    .append("\" -t floppy\n")
            }
            disc?.let { append("imgmount d \"").append(it.path).append("\" -t cdrom\n") }
            cdDirectory?.let { append("mount d \"").append(it).append("\" -t cdrom\n") }
            if (defaultDirectory != null) append("cd ").append(defaultDirectory).append('\n')
            startup.forEach { append(it).append('\n') }
        }
    }

    private fun directoryArgument(command: String): String? =
        directoryCommand.matchEntire(command)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] }.trim() }

    private fun normalizedDirectory(current: String, requested: String): String? {
        val path = requested.replace('\\', '/')
        val parts = if (path == "/") emptyList() else path.trimStart('/').split('/')
        if (parts.any { it != "." && it != ".." && !name.matches(it) }) return null
        val resolved = if (path.startsWith('/')) mutableListOf() else
            current.split('/').filter(String::isNotEmpty).toMutableList()
        for (part in parts) when (part) {
            "." -> Unit
            ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
            else -> resolved += part
        }
        return resolved.joinToString("/")
    }

    private fun executableCandidates(directory: String, program: String): List<String> {
        val base = listOf(directory, program).filter(String::isNotEmpty).joinToString("/").lowercase()
        return if ('.' in program) {
            listOf(base).filter { it.substringAfterLast('.') in setOf("exe", "com", "bat") }
        } else listOf("$base.com", "$base.exe", "$base.bat")
    }

    private fun validateBatch(text: String, directory: String, paths: Set<String>, directories: Set<String>) {
        fun unsupported(reason: String): Nothing = throw IOException("Unsupported eXoDOS batch: $reason")
        data class Redirection(val input: Boolean, val target: String)
        data class Command(val text: String, val redirects: List<Redirection>)
        data class State(val variables: Set<String>, val files: Set<String>)

        fun parseCommand(source: String): Command {
            val command = StringBuilder()
            val redirects = linkedMapOf<Boolean, Redirection>()
            var quoted = false
            var position = 0
            while (position < source.length) {
                val character = source[position++]
                if (character in "&|^" || character.code < 32) unsupported("unsafe command")
                if (character == '"') quoted = !quoted
                if (quoted || character !in "<>") {
                    command.append(character)
                    continue
                }
                if (command.lastOrNull()?.isDigit() == true &&
                    Regex("(?:^|\\s)[0-9]+$").containsMatchIn(command)) {
                    unsupported("numbered stream redirection is not supported by this DOS shell")
                }
                val input = character == '<'
                if (!input && source.getOrNull(position) == '>') position++
                while (source.getOrNull(position) == ' ') position++
                val start = position
                val boundaries = if (input) " >|" else " <|"
                while (position < source.length && source[position] !in boundaries) position++
                val target = source.substring(start, position)
                if (target.isEmpty()) unsupported("redirection requires a literal file")
                if (!target.equals("nul:", true) && !target.equals("con:", true) &&
                    (target.length > 128 || target.any { it in ":\"%*?&^<>" })) {
                    unsupported("unsafe redirection target '$target'")
                }
                // DOSBox keeps the final input and output target, rather than chaining streams.
                redirects[input] = Redirection(input, target)
            }
            if (quoted) unsupported("unterminated quote")
            val line = command.toString().trim().let {
                val path = directoryArgument(it)
                if (path == null) it else if (path.isEmpty()) "cd" else "cd $path"
            }
            if (redirects.isNotEmpty() && (line.isEmpty() || line.startsWith(':'))) {
                unsupported("redirection requires a command")
            }
            return Command(line, redirects.values.toList())
        }

        fun redirectionPath(current: String, redirect: Redirection): String? {
            val target = redirect.target.replace('\\', '/').lowercase()
            if (target in setOf("nul", "nul:", "con", "con:")) return null
            val parts = target.trimStart('/').split('/')
            if (parts.any { it != "." && !name.matches(it) } || parts.last() == ".") {
                unsupported("unsafe redirection path '${redirect.target}'")
            }
            val relative = parts.filterNot { it == "." }.joinToString("/")
            val resolved = if (target.startsWith('/')) relative else
                listOf(current, relative).filter(String::isNotEmpty).joinToString("/")
            val parent = resolved.substringBeforeLast('/', "")
            if (parent !in directories) unsupported("redirection directory '$parent' is missing")
            if (resolved in directories) unsupported("redirection target '$resolved' is a directory")
            if (!redirect.input && resolved.substringAfterLast('.') in setOf("exe", "com", "bat")) {
                unsupported("redirection cannot generate or overwrite executable files")
            }
            return resolved
        }

        val labels = mutableMapOf<String, Int>()
        val targets = mutableSetOf<String>()
        var executableCount = 0
        var hasSafeBatchAction = false
        val label = Regex("^:([A-Za-z0-9_]{1,64})$")
        val jump = Regex("^(?:if\\s+errorlevel\\s*=?\\s*(?:0|[1-9][0-9]*)\\s+)?goto\\s+([A-Za-z0-9_]{1,64})$", RegexOption.IGNORE_CASE)
        val choice = Regex("^choice\\s+/c:[A-Za-z0-9]{1,36}\\s+/n(?:\\s+[A-Za-z0-9 .,!?':;-]+)?$", RegexOption.IGNORE_CASE)
        val mouseGuard = Regex("^if\\s+errorlevel\\s*=?\\s*1\\s+goto\\s+[A-Za-z0-9_]{1,64}$", RegexOption.IGNORE_CASE)
        val setSetting = Regex("^set\\s+[A-Za-z_][A-Za-z0-9_]*=[^&|<>^%]*$", RegexOption.IGNORE_CASE)
        val assignment = Regex("^set\\s+([A-Za-z_][A-Za-z0-9_]{0,63})=(.*)$", RegexOption.IGNORE_CASE)
        val existsBranch = Regex("^if\\s+(not\\s+)?exist\\s+([A-Za-z0-9_.\\\\-]{1,128})\\s+goto\\s+([A-Za-z0-9_]{1,64})$", RegexOption.IGNORE_CASE)
        val existsAction = Regex(
            "^if\\s+(?:not\\s+)?exist\\s+[A-Za-z0-9_.\\\\-]{1,128}\\s+" +
                "(?:set\\s+[A-Za-z_][A-Za-z0-9_]{0,63}=(?:TRUE|FALSE)|echo(?:\\.|\\s+[^%]+))$",
            RegexOption.IGNORE_CASE
        )
        val booleanCondition = Regex(
            "^if\\s+%([A-Za-z_][A-Za-z0-9_]{0,63})%==(TRUE|FALSE)\\s+" +
                "(goto\\s+[A-Za-z0-9_]{1,64}|echo(?:\\.|\\s+[^%]+)|pause)$",
            RegexOption.IGNORE_CASE
        )
        val tandySetting = Regex("^config(?:\\.com)?\\s+-set\\s+\"tandy=(?:on|off|auto)\"$", RegexOption.IGNORE_CASE)
        val midiSetting = Regex(
            "^config(?:\\.com)?\\s+-set\\s+\"(?:midi\\.)?(?:mididevice=(?:default|auto|fluidsynth|none|mt32)|mpu401=(?:intelligent|uart|none))\"$",
            RegexOption.IGNORE_CASE
        )
        val soundBlasterSetting = Regex(
            "^config(?:\\.com)?\\s+-set\\s+\"(?:sbtype|sblaster\\.sbtype)=(?:none|sb1|sb2|sbpro1|sbpro2|sb16|gb)\"$",
            RegexOption.IGNORE_CASE
        )
        val parsed = text.trimEnd('\u001a').lineSequence().map { raw ->
            if (raw.any { it.code < 32 && it != '\t' }) unsupported("unsafe control character")
            parseCommand(raw.trim().removePrefix("@").trim())
        }.filter { it.text.isNotEmpty() }.toList()
        val lines = parsed.map { it.text }
        lines.forEach { line ->
            if ('%' in line && !booleanCondition.matches(line)) {
                val tokens = line.split(Regex("\\s+"))
                val executable = tokens.first()
                if (!name.matches(executable) ||
                    executable.substringAfterLast('.').lowercase() !in setOf("com", "exe") ||
                    tokens.drop(1).any { !name.matches(it) && !batchSwitch.matches(it) && !positionalArgument.matches(it) }) {
                    unsupported("unsafe parameter expansion")
                }
            }
        }
        val booleanVariables = lines.mapNotNull {
            booleanCondition.matchEntire(it)?.groupValues?.get(1)?.lowercase()
        }.toSet()
        fun branchTarget(line: String): String? =
            jump.matchEntire(line)?.groupValues?.get(1)
                ?: existsBranch.matchEntire(line)?.groupValues?.get(3)
                ?: booleanCondition.matchEntire(line)?.groupValues?.get(3)?.let {
                    jump.matchEntire(it)?.groupValues?.get(1)
                }
        lines.forEachIndexed { position, line ->
            label.matchEntire(line)?.let {
                if (labels.put(it.groupValues[1].lowercase(), position) != null) unsupported("duplicate label")
            }
            assignment.matchEntire(line)?.let {
                if (it.groupValues[1].lowercase() in booleanVariables &&
                    it.groupValues[2].uppercase() !in setOf("TRUE", "FALSE")) {
                    unsupported("conditional variables require literal TRUE/FALSE assignments")
                }
            }
            val target = branchTarget(line)
            if (target != null) targets += target.lowercase()
        }
        if (!labels.keys.containsAll(targets)) unsupported("missing label: ${(targets - labels.keys).joinToString()}")

        fun changeDirectory(current: String, requested: String): String {
            val resolved = normalizedDirectory(current, requested)?.lowercase()
                ?: unsupported("working directory $requested")
            // DOS leaves the current directory unchanged when CD fails.
            return resolved.takeIf { it in directories } ?: current
        }

        val incoming = List(lines.size) { mutableMapOf<String, State>() }
        val pending = java.util.ArrayDeque<Pair<Int, String>>()
        var states = 0
        fun visit(position: Int, current: String, state: State) {
            if (position !in lines.indices) return
            val previous = incoming[position][current]
            val definite = if (previous == null) state else State(
                previous.variables.intersect(state.variables), previous.files.intersect(state.files)
            )
            if (previous == definite) return
            incoming[position][current] = definite
            if (++states > 8192) unsupported("batch control flow exceeds the analysis limit")
            pending.add(position to current)
        }
        visit(0, directory.lowercase(), State(emptySet(), emptySet()))
        while (pending.isNotEmpty()) {
            val (position, current) = pending.removeFirst()
            val line = lines[position]
            val state = incoming[position].getValue(current)
            val assigned = assignment.matchEntire(line)?.groupValues?.get(1)?.lowercase()
                ?.takeIf { it in booleanVariables }
            val created = parsed[position].redirects.filterNot { it.input }
                .mapNotNull { redirectionPath(current, it) }
            val nextState = State(
                if (assigned == null) state.variables else state.variables + assigned,
                state.files + created
            )
            val arguments = line.split(Regex("\\s+"))
            val nextDirectory = if (arguments.first().equals("cd", true) && arguments.size == 2)
                changeDirectory(current, arguments[1]) else current
            val target = branchTarget(line)
            if (target != null) {
                visit(labels.getValue(target.lowercase()), nextDirectory, nextState)
                if (line.startsWith("goto ", true)) continue
            }
            if (!line.equals("exit", true)) visit(position + 1, nextDirectory, nextState)
        }
        for ((position, line) in lines.withIndex()) {
            val currentDirectories = incoming[position].keys.ifEmpty { setOf(directory.lowercase()) }
            for (current in currentDirectories) {
                for (redirect in parsed[position].redirects) {
                    val target = redirectionPath(current, redirect) ?: continue
                    if (redirect.input && target !in paths &&
                        target !in incoming[position][current]?.files.orEmpty()) {
                        unsupported("input redirection file '$target' is missing")
                    }
                }
            }
            // Failed relative CDs can revisit a menu; successful executable resolutions must still agree.
            fun resolveExecutables(program: String): List<String> = currentDirectories.mapNotNull {
                executableCandidates(it, program).firstOrNull(paths::contains)
            }.distinct()
            val marker = label.matchEntire(line)
            val branch = jump.matchEntire(line)
            val existsMatch = existsBranch.matchEntire(line)
            val booleanMatch = booleanCondition.matchEntire(line)
            val arguments = line.split(Regex("\\s+"))
            val executable = arguments.first()
            when {
                marker != null -> Unit
                branch != null -> targets += branch.groupValues[1].lowercase()
                booleanMatch != null -> {
                    val variable = booleanMatch.groupValues[1].lowercase()
                    if (incoming[position].isEmpty() || incoming[position].values.any { variable !in it.variables }) {
                        unsupported("conditional variable '$variable' is not initialized on every path")
                    }
                }
                existsAction.matches(line) -> Unit
                existsMatch != null -> {
                    val notExists = existsMatch.groupValues[1].isNotBlank()
                    val filename = existsMatch.groupValues[2].replace('\\', '/').lowercase()
                    val exists = filename.split('/').let { parts ->
                        val relative = (parts.takeIf { it.size > 1 }?.joinToString("/") ?: filename)
                        paths.any { it.equals(relative, true) } || currentDirectories.any { current ->
                            listOf(current, filename).filter(String::isNotEmpty).joinToString("/") in paths
                        }
                    }
                    if (!notExists && !exists) unsupported("IF EXIST target '$filename' is missing")
                    targets += existsMatch.groupValues[3].lowercase()
                }
                line.equals("cls", true) || line.equals("echo off", true) ||
                    line.equals("echo.", true) || line.startsWith("echo ", true) -> Unit
                line.equals("rem", true) || line.startsWith("rem ", true) -> Unit
                setSetting.matches(line) -> Unit
                line.equals("exit", true) -> {
                    if (position != lines.lastIndex) unsupported("EXIT must be the final batch command")
                }
                choice.matches(line) -> Unit
                line.equals("pause", true) -> Unit
                executable.equals("copy", true) -> {
                    val copyArguments = arguments.drop(1)
                    if (copyArguments.isEmpty() || copyArguments.size > 4 ||
                        copyArguments.any { it.contains("..") || it.contains(':') || it.any { c -> c in "<>|&^%" } }) {
                        unsupported("unsafe copy command")
                    }
                    hasSafeBatchAction = true
                }
                tandySetting.matches(line) || midiSetting.matches(line) || soundBlasterSetting.matches(line) -> {
                    if (currentDirectories.any { executableCandidates(it, executable).any(paths::contains) }) {
                        unsupported("CONFIG is shadowed by a local executable")
                    }
                }
                executable.equals("call", true) && arguments.size == 2 &&
                    (name.matches(arguments[1]) || name.matches(arguments[1] + ".bat")) -> {
                    val target = if (arguments[1].contains('.')) arguments[1] else arguments[1] + ".bat"
                    val called = resolveExecutables(target).singleOrNull()
                    if (called == null || !called.endsWith(".bat", true)) {
                        unsupported("CALL target '$target' is missing or resolves to another batch")
                    }
                    hasSafeBatchAction = true
                }
                executable.equals("cd", true) && arguments.size in 1..2 -> {
                    if (arguments.size == 2) currentDirectories.forEach { changeDirectory(it, arguments[1]) }
                }
                name.matches(executable) && arguments.drop(1).all {
                    name.matches(it) || batchSwitch.matches(it) || positionalArgument.matches(it)
                } -> {
                    val candidates = resolveExecutables(executable)
                    if (candidates.size > 1) unsupported("executable '$executable' is ambiguous across batch branches")
                    // The pinned DOS shell searches COM, EXE, then BAT in this directory.
                    val selected = candidates.singleOrNull()
                    val builtinMouseCheck = candidates.isEmpty() && arguments.size == 1 &&
                        executable.lowercase() in setOf("mousechk", "mousechk.com") &&
                        lines.getOrNull(position + 1)?.let(mouseGuard::matches) == true
                    if (!builtinMouseCheck && (selected == null || selected.endsWith(".bat"))) {
                        unsupported("executable '$executable' is missing or resolves to another batch")
                    }
                    executableCount++
                }
                else -> unsupported("command $line")
            }
        }
        if (executableCount == 0 && !hasSafeBatchAction) unsupported("no executable")
    }
}
