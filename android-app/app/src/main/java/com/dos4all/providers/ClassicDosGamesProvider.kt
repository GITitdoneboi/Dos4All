package com.dos4all.providers

import java.net.URI
import java.net.URISyntaxException

internal object ClassicDosGamesProvider {
    val displayName = "RGB Classic Games"
    val capabilities = ProviderCapabilities(
        search = true,
        metadata = true,
        artwork = true,
        externalPlay = true,
        cleanPlayerLaunch = true,
        bundleAcquisition = false,
        offlineLaunch = false,
        bundleCache = false,
        verifiedReleaseRights = false
    )
    const val onlineCatalogUrl = "https://www.classicdosgames.com/online.html"
    const val alienCarnagePageUrl = "https://www.classicdosgames.com/game/Alien_Carnage.html"
    const val alienCarnagePlayerUrl = "https://www.classicdosgames.com/online/acfreew.html"

    fun isAllowedPageUrl(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("www.classicdosgames.com", ignoreCase = true) &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443)
    }
}
