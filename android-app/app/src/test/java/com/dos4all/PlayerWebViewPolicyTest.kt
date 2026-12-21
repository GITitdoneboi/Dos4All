package com.dos4all

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerWebViewPolicyTest {
    @Test
    fun permitsOnlyHttpsResourcesFromThePackagedAssetHost() {
        assertFalse(
            PlayerWebViewPolicy.shouldBlockResourceRequest(
                "https",
                PlayerWebViewPolicy.ASSET_HOST
            )
        )
        assertTrue(PlayerWebViewPolicy.shouldBlockResourceRequest("http", PlayerWebViewPolicy.ASSET_HOST))
        assertTrue(PlayerWebViewPolicy.shouldBlockResourceRequest("file", PlayerWebViewPolicy.ASSET_HOST))
        assertTrue(PlayerWebViewPolicy.shouldBlockResourceRequest("https", "example.com"))
        assertTrue(PlayerWebViewPolicy.shouldBlockResourceRequest(null, PlayerWebViewPolicy.ASSET_HOST))
        assertTrue(PlayerWebViewPolicy.shouldBlockResourceRequest("https", null))
    }

    @Test
    fun permitsNavigationOnlyWithinThePackagedAssetHost() {
        assertFalse(PlayerWebViewPolicy.shouldOverrideNavigation(PlayerWebViewPolicy.ASSET_HOST))
        assertTrue(PlayerWebViewPolicy.shouldOverrideNavigation("example.com"))
        assertTrue(PlayerWebViewPolicy.shouldOverrideNavigation(null))
    }

    @Test
    fun playerEntryPointUsesThePackagedHttpsOrigin() {
        assertTrue(PlayerWebViewPolicy.PLAYER_URL.startsWith("https://appassets.androidplatform.net/"))
        assertTrue(PlayerWebViewPolicy.PLAYER_URL.endsWith(PlayerWebViewPolicy.PLAYER_PATH))
    }
}
