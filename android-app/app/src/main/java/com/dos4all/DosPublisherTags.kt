package com.dos4all

/** Normalises distinct publisher names from eXoDOS description metadata. */
internal object DosPublisherTags {
    private val separators = Regex("[;|\\r\\n]+")

    fun split(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return separators.split(value).map(String::trim).filter(String::isNotEmpty)
            .distinctBy { it.lowercase() }
    }

    fun options(values: Collection<String>): List<String> = values.flatMap(::split)
        .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    fun contains(value: String?, selectedPublisher: String): Boolean {
        val selected = selectedPublisher.trim()
        if (selected.isEmpty()) return false
        return split(value).any { it.equals(selected, ignoreCase = true) }
    }
}
