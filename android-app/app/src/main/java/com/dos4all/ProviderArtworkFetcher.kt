package com.dos4all

import com.dos4all.providers.ThumbnailDownload

/**
 * Routes provider artwork cache keys to the provider that owns their retrieval policy.
 * Unprefixed keys are RGB Classic Games thumbnail URLs, matching the existing cache-key
 * convention used by catalogue cards and installed-game artwork.
 */
internal class ProviderArtworkFetcher(
    private val archiveScreenshot: (String) -> ThumbnailDownload?,
    private val exoArtwork: (String) -> ThumbnailDownload?,
    private val classicThumbnail: (String) -> ThumbnailDownload?
) {
    fun fetch(source: String): ThumbnailDownload? = when {
        source.startsWith(ARCHIVE_PREFIX) ->
            archiveScreenshot(source.removePrefix(ARCHIVE_PREFIX))
        source.startsWith(EXODOS_PREFIX) ->
            exoArtwork(source.removePrefix(EXODOS_PREFIX))
        else -> classicThumbnail(source)
    }

    companion object {
        const val ARCHIVE_PREFIX = "archive-screenshot:"
        const val EXODOS_PREFIX = "exodos-art:"
    }
}
