package com.dos4all

/**
 * Converts eXoDOS combined genre labels into individual filterable genre tags.
 * The eXoDOS metadata commonly joins genre tags with slashes; commas,
 * semicolons, pipes and line breaks are also treated as separators.
 */
internal object DosGenreTags {
    private val separators = Regex("[/,;|\\r\\n]+")

    fun split(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return separators.split(value)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinctBy { it.lowercase() }
    }

    fun options(values: Collection<String>): List<String> =
        values.flatMap(::split)
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }

    fun contains(value: String?, selectedGenre: String): Boolean {
        val selected = selectedGenre.trim()
        if (selected.isEmpty()) return false
        return split(value).any { it.equals(selected, ignoreCase = true) }
    }
}
