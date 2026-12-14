package com.dos4all

import com.dos4all.providers.ClassicDosGamesProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicDosGamesProviderTest {
    @Test
    fun exposesOnlineLauncherWithoutClaimingDownloadOrOfflineSupport() {
        val provider = ClassicDosGamesProvider
        assertTrue(provider.capabilities.externalPlay)
        assertTrue(provider.capabilities.cleanPlayerLaunch)
        assertTrue(provider.capabilities.search)
        assertTrue(provider.capabilities.artwork)
        assertFalse(provider.capabilities.bundleAcquisition)
        assertFalse(provider.capabilities.offlineLaunch)
    }

    @Test
    fun siteNavigationRejectsOtherOriginsAndInsecureUrls() {
        val provider = ClassicDosGamesProvider
        assertTrue(provider.isAllowedPageUrl(provider.onlineCatalogUrl))
        assertTrue(provider.isAllowedPageUrl(provider.alienCarnagePlayerUrl))
        assertFalse(provider.isAllowedPageUrl("http://www.classicdosgames.com/online.html"))
        assertFalse(provider.isAllowedPageUrl("https://www.classicdosgames.com.example.org/"))
        assertFalse(provider.isAllowedPageUrl("https://www.classicdosgames.com:8443/"))
        assertFalse(provider.isAllowedPageUrl("https://user@www.classicdosgames.com/"))
        assertFalse(provider.isAllowedPageUrl("not a url"))
    }
}
