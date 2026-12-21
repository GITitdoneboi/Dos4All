package com.dos4all

import com.dos4all.providers.ThumbnailDownload

/**
 * Routes artwork cache keys to the provider that owns their retrieval policy.
 *
 * Cache keys deliberately retain provider prefixes so an installed game's artwork
 * can be refreshed using the same source as its catalogue card.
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
        source.startsWith(CLASSIC_PREFIX) ->
            classicThumbnail(source.removePrefix(CLASSIC_PREFIX))
        else -> null
    }

    companion object {
        const val ARCHIVE_PREFIX = "archive-screenshot:"
        const val EXODOS_PREFIX = "exodos-art:"
        const val CLASSIC_PREFIX = "classic-thumbnail:"
    }
}
