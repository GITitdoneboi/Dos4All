package com.dos4all

internal enum class ProviderArtworkState(val label: String, val color: Int) {
    LOADING("Artwork: Loading…", 0xFF9CA8B7.toInt()),
    WORKING("Artwork: Working", 0xFF75D6C1.toInt()),
    PARTLY_WORKING("Artwork: Partly working", 0xFFFFC66D.toInt()),
    NOT_WORKING("Artwork: Not working", 0xFFFF8A80.toInt())
}