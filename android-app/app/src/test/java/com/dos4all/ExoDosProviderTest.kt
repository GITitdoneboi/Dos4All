package com.dos4all

import com.dos4all.providers.ExoDosProvider
import com.dos4all.providers.ExoDosArtwork
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ExoDosProviderTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val configFile = """{"name":"eXoDOS/Content/!DOSmetadata.zip","size":"50","sha1":"$hash"}"""
    private val gameFile = """{"name":"eXoDOS/eXo/eXoDOS/Example (1993).zip","size":"100","sha1":"$hash"}"""

    private fun metadata(files: String, extra: String = ""): String =
        """{"metadata":{"identifier":"exodos-full"$extra},"files":[$configFile,$files]}"""

    @Test fun indexesOnlyRootGameArchivesAndRetainsIdentityAndRestrictions() {
        val index = ExoDosProvider.parseIndex(metadata(
            """$gameFile,
                {"name":"eXoDOS/eXo/eXoDOS/!german/Example.zip","size":"9","sha1":"$hash"},
                {"name":"eXoDOS/Content/GameData/eXoDOS/Example.zip","size":"9","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/Locked.zip","size":"9","sha1":"$hash","private":"true"},
                {"name":"eXoDOS/eXo/eXoDOS/Huge.zip","size":"999999999","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/No hash.zip","size":"9"}
            """.trimIndent()
        ))
        assertEquals(4, index.entries.size)
        val entry = index.entries.single { it.title == "Example (1993)" }
        assertEquals("eXoDOS/eXo/eXoDOS/Example (1993).zip", entry.fileName)
        assertTrue(entry.id.startsWith("exodos:"))
        assertNull(entry.unavailable)
        assertTrue(index.entries.single { it.title == "Locked" }.unavailable!!.contains("restricted"))
        assertTrue(index.entries.single { it.title == "Huge" }.unavailable!!.contains("64 MiB"))
        assertTrue(index.entries.single { it.title == "No hash" }.unavailable!!.contains("checksum"))
    }

    @Test fun rejectsRestrictedItemAndMissingConfigurationArchive() {
        assertThrows(IOException::class.java) {
            ExoDosProvider.parseIndex(metadata(gameFile, ""","access-restricted-item":"true""""))
        }
        assertThrows(IOException::class.java) {
            ExoDosProvider.parseIndex("""{"metadata":{"identifier":"exodos-full"},"files":[$gameFile]}""")
        }
        assertThrows(IOException::class.java) {
            ExoDosProvider.parseIndex(metadata("$gameFile,$gameFile"))
        }
    }

    private fun zip(vararg entries: Pair<String, String>): File {
        val file = File.createTempFile("exodos-test-", ".zip")
        ZipOutputStream(file.outputStream()).use { out ->
            entries.forEach { (name, value) ->
                out.putNextEntry(ZipEntry(name))
                out.write(value.toByteArray())
                out.closeEntry()
            }
        }
        return file
    }

    private val config = """
        # Config file for Dosbox-ECE r4230
        [sdl]
        fullscreen=false
        fulldouble=false
        fullresolution=0x0
        windowresolution=1280x960
        output=openglnb
        mapperfile=mapper.map
        [dosbox]
        machine=svga_s3
        memsize=16
        [render]
        aspect=true
        scaler=normal2x
        [cpu]
        core=normal
        cputype=auto
        cycles=5000
        [mixer]
        prebuffer=20
        [joystick]
        timed=false
        [autoexec]
        mount c .\eXoDOS\GAME
        c:
        @cd GAME
        @cls
        @RUN
        exit
    """.trimIndent()

    @Test fun exactMetadataMatchTranslatesOnlyVerifiedSettingsAndExecutable() {
        val metadata = zip(
            "eXo/eXoDOS/!dos/GAME/Example (1993).bat" to "windows host script; never executed",
            "eXo/eXoDOS/!dos/GAME/dosbox.conf" to config
        )
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            val (directory, contents) = ExoDosProvider.findConfiguration(metadata, "Example (1993)")
            assertEquals("GAME", directory)
            val actual = ZipFile(game).use { ExoDosProvider.translateConfig(directory, contents, it) }
            assertTrue(actual.contains("[cpu]\ncore=normal\ncputype=auto\ncycles=5000\n"))
            assertTrue(actual.contains("[joystick]\ntimed=false\n"))
            assertTrue(actual.contains("mount c .\nc:\ncd \\GAME\nRUN\nexit\n"))
            assertFalse(actual.contains("windows host script"))
            assertFalse(actual.contains("output=openglnb"))
        } finally {
            metadata.delete()
            game.delete()
        }
    }

    @Test fun preservesMaxCyclesInsteadOfRejectingOrReplacingIt() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (value in listOf("max", "MAX", " Max ")) {
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("cycles=5000", "cycles=$value"), input
                    )
                    assertTrue(actual.contains("[cpu]\ncore=normal\ncputype=auto\ncycles=max\n"))
                    assertTrue(actual.contains("[render]\naspect=true\nscaler=normal2x\n"))
                }
                for (value in listOf("maximum", "max garbage", "0", "-1", "100001")) {
                    val error = assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig(
                            "GAME", config.replace("cycles=5000", "cycles=$value"), input
                        )
                    }
                    assertTrue(error.message!!.contains("cpu.cycles=$value"))
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun rejectsMissingAmbiguousUnsafeAndUnsupportedConfigurations() {
        val ambiguous = zip(
            "eXo/eXoDOS/!dos/GAME/Example (1993).bat" to "",
            "eXo/eXoDOS/!dos/GAME/dosbox.conf" to config,
            "eXo/eXoDOS/!dos/GAME/dosboxC.conf" to config
        )
        val game = zip("GAME/RUN.EXE" to "synthetic", "GAME/RUN.COM" to "synthetic")
        val simple = zip("GAME/RUN.EXE" to "synthetic")
        try {
            assertThrows(IOException::class.java) { ExoDosProvider.findConfiguration(ambiguous, "missing") }
            assertThrows(IOException::class.java) { ExoDosProvider.findConfiguration(ambiguous, "Example (1993)") }
            ZipFile(game).use { input ->
                assertThrows(IOException::class.java) { ExoDosProvider.translateConfig("GAME", config, input) }
            }
            ZipFile(simple).use { input ->
                listOf(
                    config.replace("@RUN", "@call install.bat"),
                    config.replace("@RUN", "@missing"),
                    config.replace("mount c .\\eXoDOS\\GAME", "mount d .\\eXoDOS\\GAME"),
                    config.replace("machine=svga_s3", "machine=pc98"),
                    config.replace("cycles=5000", "cycles=5000\ncustom-option=true"),
                    config.replace("@cd GAME", "@cd ..\\outside")
                ).forEach { unsupported ->
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", unsupported, input)
                    }
                }

            }
        } finally {
            ambiguous.delete()
            game.delete()
            simple.delete()
        }
    }

    @Test fun rejectsOversizedAndMisreportedConfigurationEntries() {
        fun metadataWith(contents: String) = zip(
            "eXo/eXoDOS/!dos/GAME/Example (1993).bat" to "",
            "eXo/eXoDOS/!dos/GAME/dosbox.conf" to contents
        )
        val oversized = metadataWith("x".repeat(65537))
        val misreported = metadataWith("x".repeat(65537))
        try {
            val bytes = misreported.readBytes()
            val signature = byteArrayOf(0x50, 0x4b, 0x01, 0x02)
            val header = (0..bytes.size - signature.size).last { index ->
                signature.indices.all { bytes[index + it] == signature[it] }
            }
            bytes[header + 24] = 1
            bytes[header + 25] = 0
            bytes[header + 26] = 0
            bytes[header + 27] = 0
            misreported.writeBytes(bytes)
            assertThrows(IOException::class.java) {
                ExoDosProvider.findConfiguration(oversized, "Example (1993)")
            }
            assertThrows(IOException::class.java) {
                ExoDosProvider.findConfiguration(misreported, "Example (1993)")
            }
        } finally {
            oversized.delete()
            misreported.delete()
        }
    }

    @Test fun allowsOnlyValidatedDosMenuBatchesWithUnambiguousExecutables() {
        val menu = """
            :menu
            @echo off
            cls
            echo Press 1 for the game
            choice /c:12 /N Please Choose
            if errorlevel = 2 goto quit
            if errorlevel = 1 goto game
            :game
            GAME
            goto menu
            :quit
        """.trimIndent()
        val startup = config.replace("@RUN", "@call run")
        val game = zip("GAME/run.bat" to menu, "GAME/GAME.EXE" to "synthetic")
        val conflicting = zip("GAME/run.bat" to menu, "GAME/run.exe" to "synthetic", "GAME/GAME.EXE" to "synthetic")
        val unsafe = listOf(
            menu.replace("GAME\n", "GAME & del SAVE.DAT\n"),
            menu.replace("GAME\n", "call other.bat\n"),
            menu.replace("goto quit", "goto missing"),
            menu.replace("GAME\n", "MISSING\n")
        ).map { zip("GAME/run.bat" to it, "GAME/GAME.EXE" to "synthetic") }
        try {
            ZipFile(game).use { input ->
                val translated = ExoDosProvider.translateConfig("GAME", startup, input)
                assertTrue(translated.contains("cd \\GAME\ncall run\nexit"))
            }
            ZipFile(conflicting).use { input ->
                assertThrows(IOException::class.java) { ExoDosProvider.translateConfig("GAME", startup, input) }
            }
            unsafe.forEach { file -> ZipFile(file).use { input ->
                assertThrows(IOException::class.java) { ExoDosProvider.translateConfig("GAME", startup, input) }
            } }
        } finally {
            game.delete()
            conflicting.delete()
            unsafe.forEach(File::delete)
        }
    }

    @Test fun artworkMetadataMatchesExactGameAndRejectsAmbiguousTitles() {
        val xml = """
            <LaunchBox>
              <Game><ApplicationPath>eXo\eXoDOS\!dos\COSMO\Cosmo (1992).bat</ApplicationPath>
                <Title>Cosmo's Adventure</Title></Game>
              <Game><ApplicationPath>eXo\eXoDOS\!dos\FIRST\First (1990).bat</ApplicationPath>
                <Title>Shared: Title</Title></Game>
              <Game><ApplicationPath>eXo\eXoDOS\!dos\SECOND\Second (1991).bat</ApplicationPath>
                <Title>Shared? Title</Title></Game>
              <Game><ApplicationPath>other\Cosmo (1992).bat</ApplicationPath><Title>Other</Title></Game>
            </LaunchBox>
        """.trimIndent()
        assertEquals(mapOf("cosmo (1992)" to "Cosmo_s Adventure"), ExoDosArtwork.titles(xml.toByteArray()))
        assertThrows(IOException::class.java) {
            ExoDosArtwork.titles("""<!DOCTYPE x [<!ENTITY x SYSTEM "file:///etc/passwd">]><x>&x;</x>""".toByteArray())
        }
    }
}
