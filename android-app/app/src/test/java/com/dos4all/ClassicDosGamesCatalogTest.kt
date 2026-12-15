package com.dos4all

import com.dos4all.providers.ClassicDosGamesCatalog
import com.dos4all.providers.UnsupportedOnlineGameException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassicDosGamesCatalogTest {
    @Test
    fun thumbnailCacheRespectsProviderFreshnessAndNoStore() {
        val now = 1_000_000L
        fun lifetime(control: String?, pragma: String? = null, age: String? = null, expires: Long = -1) =
            ClassicDosGamesCatalog.thumbnailCacheLifetime(control, pragma, age, expires, now, now)
        assertEquals(7L * 24 * 60 * 60 * 1000, lifetime("public, max-age=2592000"))
        assertEquals(30_000L, lifetime("max-age=60", age = "30"))
        assertEquals(20_000L, lifetime(null, expires = now + 20_000))
        assertNull(lifetime("no-store, max-age=100"))
        assertNull(lifetime("no-cache, max-age=100"))
        assertNull(lifetime("max-age=0"))
        assertNull(lifetime(null, pragma = "no-cache", expires = now + 20_000))
        assertNull(lifetime(null))
    }

    @Test
    fun parsesThumbnailCatalogIntoLauncherEntries() {
        val html = """
            <div id="detailed_view"><a href="/online/ignored.html">x</a></div>
            <div id="thumbnail_view">
            <figure class="thumbnail">
                <a href="/game/Synthetic_One.html" class="Freeware">
                    <img src="/images/thumbnails/dos/Synthetic_One.png" width="160" height="120" alt="t">
                </a>
                <figcaption>
                    <a href="/game/Synthetic_One.html" class="Freeware">Synthetic &amp; One</a> <a href="/online/syn1.html"><img class="gamepad" src="/images/gamepad.png"></a>
                </figcaption>
            </figure>
            <figure class="thumbnail">
                <a href="/game/Odd.html" class="Shareware">
                    <img src="/images/thumbnails/dos/Odd Name.png" alt="t">
                </a>
                <figcaption>
                    <a href="/game/Odd.html" class="Shareware">Odd</a> <a href="/online/war-8}!.html"><img></a>
                </figcaption>
            </figure>
            <figure class="thumbnail">
                <a href="/game/NoOnline.html" class="Freeware"><img src="/x.png"></a>
                <figcaption><a href="/game/NoOnline.html">No online</a></figcaption>
            </figure>
            </div>
        """.trimIndent()

        val games = ClassicDosGamesCatalog.parseOnlineCatalog(html)

        assertEquals(2, games.size)
        assertEquals("syn1", games[0].id)
        assertEquals("Synthetic & One", games[0].title)
        assertEquals("Freeware", games[0].licenseClass)
        assertEquals("https://www.classicdosgames.com/online/syn1.html", games[0].playerPageUrl)
        assertEquals(
            "https://www.classicdosgames.com/images/thumbnails/dos/Synthetic_One.png",
            games[0].thumbnailUrl
        )
        assertEquals("https://www.classicdosgames.com/online/war-8%7D!.html", games[1].playerPageUrl)
        assertEquals(
            "https://www.classicdosgames.com/images/thumbnails/dos/Odd%20Name.png",
            games[1].thumbnailUrl
        )
    }

    @Test
    fun convertsJsdos6StartupIntoJsdos8Configuration() {
        val launch = ClassicDosGamesCatalog.parsePlayerPage(PLAYER_URL, playerPage("synth.exe -v"))

        assertEquals("https://www.classicdosgames.com/online/zip/synth.zip", launch.archiveUrl)
        assertFalse(launch.batchStartup)
        assertEquals(
            "[cpu]\ncycles=max\ncore=simple\n\n[autoexec]\n@ECHO OFF\nmount c .\nc:\nsynth.exe -v",
            launch.dosboxConf
        )
    }

    @Test
    fun appliesPageCyclesOptionUnlessSourceConfSetsCycles() {
        val auto = ClassicDosGamesCatalog.parsePlayerPage(
            PLAYER_URL,
            playerPage("synth.exe", options = "{ wdosboxUrl: \"wdosbox.js\", cycles: \"auto\" }")
        )
        assertTrue(auto.dosboxConf.startsWith("[cpu]\ncycles=auto\ncore=simple"))

        val sourceWins = ClassicDosGamesCatalog.buildDosboxConf(
            "[cpu]\ncycles=fixed 4000\ncycleup=10", listOf("game.exe"), "max"
        )
        assertTrue(sourceWins.startsWith("[cpu]\ncycles=fixed 4000\ncycleup=10\n"))

        val noCpu = ClassicDosGamesCatalog.buildDosboxConf("[gus]\ngus=true", listOf("game.exe"), "max")
        assertTrue(noCpu.startsWith("[cpu]\ncycles=max\n\n[gus]\ngus=true"))
    }

    @Test
    fun keepsMultiLineStartupAsBatchLines() {
        val launch = ClassicDosGamesCatalog.parsePlayerPage(PLAYER_URL, playerPage("set temp=.\\\r\nrun.exe"))

        assertTrue(launch.batchStartup)
        assertTrue(launch.dosboxConf.endsWith("c:\nset temp=.\\\nrun.exe"))
    }

    @Test
    fun reportsUnsupportedPagesInsteadOfGuessing() {
        assertThrows(UnsupportedOnlineGameException::class.java) {
            ClassicDosGamesCatalog.parsePlayerPage(PLAYER_URL, "<script src=\"boxedwine-shell.js\"></script>")
        }
        assertThrows(UnsupportedOnlineGameException::class.java) {
            ClassicDosGamesCatalog.parsePlayerPage(PLAYER_URL, "<html>HTTP 404</html>")
        }
        assertThrows(UnsupportedOnlineGameException::class.java) {
            ClassicDosGamesCatalog.parsePlayerPage(PLAYER_URL, playerPage("<b>Warning</b>: include failed"))
        }
        assertThrows(UnsupportedOnlineGameException::class.java) {
            ClassicDosGamesCatalog.parsePlayerPage(
                PLAYER_URL,
                playerPage("synth.exe", archive = "https://example.org/online/zip/synth.zip")
            )
        }
        assertThrows(UnsupportedOnlineGameException::class.java) {
            ClassicDosGamesCatalog.parsePlayerPage(PLAYER_URL, playerPage("synth.exe", archive = "../game/x.zip"))
        }
    }

    private fun playerPage(
        command: String,
        archive: String = "zip/synth.zip",
        options: String = "{ wdosboxUrl: \"wdosbox.js\" }"
    ) = """
        <script>
        Dos(document.getElementById("jsdos"), $options).ready(function (fs, main) {
            fs.extract("$archive").then(function () {
                fs.createFile("dosbox.conf", `[cpu]
        core=simple

        [autoexec]
        @ECHO OFF
        `);
                main(["-conf", "dosbox.conf", "-c", "$command"]).then(function (ci) { window.ci = ci; });
            });
        });
        </script>
    """.trimIndent()

    private companion object {
        const val PLAYER_URL = "https://www.classicdosgames.com/online/synth.html"
    }
}
