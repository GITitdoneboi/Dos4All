package com.dos4all.providers

enum class RightsStatus {
    UNKNOWN,
    VERIFIED_PLAY,
    VERIFIED_REDISTRIBUTION
}

data class ProviderCapabilities(
    val search: Boolean,
    val metadata: Boolean,
    val artwork: Boolean,
    val externalPlay: Boolean,
    val cleanPlayerLaunch: Boolean,
    val bundleAcquisition: Boolean,
    val offlineLaunch: Boolean,
    val bundleCache: Boolean,
    val verifiedReleaseRights: Boolean
)

data class CatalogEntry(
    val providerId: String,
    val id: String,
    val title: String,
    val creator: String?,
    val year: String?,
    val description: String?,
    val sourceUrl: String,
    val rightsLabel: String?,
    val licenseUrl: String?,
    val rightsStatus: RightsStatus = RightsStatus.UNKNOWN,
    val hostedDosPlayer: Boolean = false,
    val downloadCount: Long? = null
)

internal enum class ArchiveSort(val parameter: String, val label: String) {
    RANDOM("identifier asc", "Random"),
    DOWNLOADS("downloads desc", "Downloads"),
    TITLE("titleSorter asc", "Title"),
    ADDED("addeddate desc", "Newest"),
    YEAR("year desc", "Year")
}

data class CatalogPage(
    val query: String,
    val page: Int,
    val pageSize: Int,
    val totalResults: Int,
    val entries: List<CatalogEntry>,
    val yearFilter: Int? = null
)

interface CatalogProvider {
    val id: String
    val displayName: String
    val capabilities: ProviderCapabilities

    fun search(query: String, page: Int, pageSize: Int, year: Int? = null): CatalogPage
}
