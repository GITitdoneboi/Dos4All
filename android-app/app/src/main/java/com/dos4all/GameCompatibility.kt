package com.dos4all

internal enum class GameCompatibility(
    val label: String,
    val cardLabel: String,
    val storageValue: String?,
    val foregroundColor: Int,
    val backgroundColor: Int
) {
    UNTESTED("Untested", "Untested - Set result", null, 0xFFE0E6ED.toInt(), 0xFF35404D.toInt()),
    WORKING("Working", "Working", "working", 0xFF75D6C1.toInt(), 0xFF173D35.toInt()),
    PARTLY_WORKING("Partly working", "Partly working", "partly-working", 0xFFFFC66D.toInt(), 0xFF49371D.toInt()),
    NOT_WORKING("Not working", "Not working", "not-working", 0xFFFF8A80.toInt(), 0xFF4A2929.toInt());

    companion object {
        fun fromStorage(value: String?): GameCompatibility =
            entries.firstOrNull { it.storageValue != null && it.storageValue == value } ?: UNTESTED
    }
}

internal fun gameCompatibilityPreferenceKey(gameId: String): String =
    "game-compatibility:$gameId"
