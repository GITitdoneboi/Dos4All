package com.dos4all.providers

/** Per-game DOSBox input overrides for touch-first pointer games. */
internal object ExoDosMouseConfiguration {
    private val absolutePointerGames = setOf("snood")
    private val yearSuffix = Regex("""\s*\(\d{4}\)$""")
    private val sectionHeader = Regex("""^\s*\[([^]]+)]\s*$""")
    private val autolockSetting = Regex("""^\s*autolock\s*=.*$""", RegexOption.IGNORE_CASE)

    fun apply(gameTitle: String, configuration: String): String {
        val key = gameTitle.trim().replace(yearSuffix, "").trim().lowercase()
        if (key !in absolutePointerGames) return configuration

        val newline = if ("\r\n" in configuration) "\r\n" else "\n"
        val hadTrailingNewline = configuration.endsWith("\n") || configuration.endsWith("\r")
        val lines = configuration.split(Regex("\r\n|\n|\r"))
        val output = ArrayList<String>(lines.size + 2)
        var section = ""
        var hasSdlSection = false
        var sdlAutolockWritten = false

        lines.forEach { line ->
            val header = sectionHeader.matchEntire(line.trim())
            if (header != null) {
                if (section == "sdl" && !sdlAutolockWritten) {
                    output += "autolock=false"
                    sdlAutolockWritten = true
                }
                section = header.groupValues[1].trim().lowercase()
                if (section == "sdl") hasSdlSection = true
                output += line
            } else if (section == "sdl" && autolockSetting.matches(line)) {
                output += "autolock=false"
                sdlAutolockWritten = true
            } else {
                output += line
            }
        }
        if (section == "sdl" && !sdlAutolockWritten) {
            output += "autolock=false"
            sdlAutolockWritten = true
        }
        if (!hasSdlSection) {
            output += "[sdl]"
            output += "autolock=false"
        }
        val result = output.joinToString(newline)
        return if (hadTrailingNewline) result + newline else result
    }
}
