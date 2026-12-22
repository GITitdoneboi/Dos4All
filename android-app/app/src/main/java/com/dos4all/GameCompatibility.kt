package com.dos4all

internal enum class GameCompatibility(
    val label: String,
    val cardLabel: String,
    val storageValue: String?,
    val foregroundColor: Int,
    val backgroundColor: Int
) {
    UNKNOWN("Unknown", "Unknown - Set status", null, 0xFFE0E6ED.toInt(), 0xFF35404D.toInt()),
    WORKING("Working", "Working", "working", 0xFF75D6C1.toInt(), 0xFF173D35.toInt()),
    NOT_WORKING("Not working", "Not working", "not-working", 0xFFFF8A80.toInt(), 0xFF4A2929.toInt());

    companion object {
        fun fromStorage(value: String?): GameCompatibility =
            entries.firstOrNull { it.storageValue != null && it.storageValue == value } ?: UNKNOWN
    }
}

internal fun gameCompatibilityPreferenceKey(gameId: String): String =
    "game-compatibility:$gameId"
