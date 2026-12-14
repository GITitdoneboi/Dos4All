package com.whereq.dosbox

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PrivacyPolicyTest {
    @Test
    fun appDoesNotRequestInternetAccess() {
        val manifest = File("src/main/AndroidManifest.xml")
        assertTrue("Android manifest should be present", manifest.isFile)
        assertFalse(
            "offline game apps must not request INTERNET permission",
            manifest.readText().contains("android.permission.INTERNET")
        )
    }

    @Test
    fun privacyPolicyLinkTargetsTheDos2AndroidProject() {
        val strings = File("src/main/res/values/strings.xml")
        assertTrue("string resources should be present", strings.isFile)
        val match = Regex("""<string name="privacy_policy_url"[^>]*>([^<]+)</string>""")
            .find(strings.readText())
        assertTrue("strings.xml should carry a privacy_policy_url", match != null)
        assertTrue(
            "privacy policy should link to the DOS2Android documentation",
            match!!.groupValues[1].endsWith("/documentation/PRIVACY.md")
        )
    }
}
