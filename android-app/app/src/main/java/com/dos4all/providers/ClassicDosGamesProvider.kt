package com.dos4all.providers

import java.net.URI
import java.net.URISyntaxException

internal object ClassicDosGamesProvider {
    val displayName = "RGB Classic Games"
    val capabilities = ProviderCapabilities(
        search = false,
        metadata = false,
        artwork = false,
        externalPlay = true,
        cleanPlayerLaunch = true,
        bundleAcquisition = false,
        offlineLaunch = false
    )
    const val onlineCatalogUrl = "https://www.classicdosgames.com/online.html"
    const val alienCarnagePageUrl = "https://www.classicdosgames.com/game/Alien_Carnage.html"
    const val alienCarnagePlayerUrl = "https://www.classicdosgames.com/online/acfreew.html"
    const val alienCarnageArchiveUrl = "https://www.classicdosgames.com/online/zip/acfreew.zip"
    const val alienCarnageLicenseUrl =
        "https://www.classicdosgames.com/files/licenses/Alien_Carnage_Freeware_License.txt"
    val alienCarnageDosboxConf = """
        [cpu]
        core=simple
        cputype=pentium_slow

        [gus]
        gus=true

        [autoexec]
        @ECHO OFF
        mount c .
        c:
        carnage.exe
    """.trimIndent()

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
