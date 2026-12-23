package com.dos4all

import com.dos4all.providers.ExoDosProvider
import com.dos4all.providers.ExoDosArtwork
import com.dos4all.providers.ExoDosEntry
import com.dos4all.providers.ExoDosConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExoDosProviderTest {
    @Rule @JvmField val folder = TemporaryFolder()
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val configFile = """{"name":"eXoDOS/Content/!DOSmetadata.zip","size":"50","sha1":"$hash"}"""
    private val gameFile = """{"name":"eXoDOS/eXo/eXoDOS/Example (1993).zip","size":"100","sha1":"$hash"}"""

    private fun metadata(files: String, extra: String = ""): String =
        """{"metadata":{"identifier":"exodos-full"$extra},"files":[$configFile,$files]}"""

    @Test fun artworkMembersUseOnlyPublishedScreenshotPathsIncludingPngAndGif() {
        val prefix = "//archive.org/download/exodos-full/eXoDOS/Content/XODOSMetadata.zip/"
        val html = """
            <a href="${prefix}Images%2FMS-DOS%2FScreenshot%20-%20Game%20Title%2FExample-01.png">image</a>
            <a href="${prefix}Images%2FMS-DOS%2FScreenshot%20-%20Game%20Title%2FExample-01.jpg">image</a>
            <a href="${prefix}Images%2FMS-DOS%2FScreenshot%20-%20Game%20Title%2FOther-01.gif">image</a>
            <a href="${prefix}Images%2FMS-DOS%2FScreenshot%20-%20Game%20Title%2FOther-02.jpg">image</a>
            <a href="${prefix}Images%2FMS-DOS%2FBox%20-%20Front%2FNot%20a%20screenshot-01.jpg">image</a>
            <a href="${prefix}Images%2FMS-DOS%2FScreenshot%20-%20Game%20Title%2F..%2FUnsafe-01.png">image</a>
            <a href="https://other.example/Example-01.png">image</a>
        """.trimIndent()
        assertEquals(mapOf(
            "example" to "Images/MS-DOS/Screenshot - Game Title/Example-01.png",
            "other" to "Images/MS-DOS/Screenshot - Game Title/Other-01.gif"
        ), ExoDosArtwork.members(html))
        assertTrue(ExoDosArtwork.members("<html>No screenshots</html>").isEmpty())
    }

    @Test fun parsesGameDescriptionDeveloperPublisherGenreAndVideoFromExoDosMetadata() {
        val xml = """<?xml version="1.0"?><LaunchBox><Game>
            <ApplicationPath>eXo\eXoDOS\!dos\example\Example (1993).bat</ApplicationPath>
            <Title>Example</Title><Developer>Studio</Developer><Publisher>Publisher</Publisher>
            <Notes>A DOS classic &amp; a detailed description.</Notes><Genre>Adventure; Puzzle</Genre>
            <PlayMode>Single Player</PlayMode><VideoUrl>https://example.org/trailer</VideoUrl>
            <ReleaseDate>1993-04-02T00:00:00</ReleaseDate>
        </Game></LaunchBox>""".toByteArray()
        val details = ExoDosArtwork.details(xml).getValue("example (1993)")
        assertEquals("Example", details.title)
        assertEquals("Studio", details.developer)
        assertEquals("Publisher", details.publisher)
        assertEquals("A DOS classic & a detailed description.", details.notes)
        assertEquals("Adventure; Puzzle", details.genre)
        assertEquals("Single Player", details.playMode)
        assertEquals("https://example.org/trailer", details.videoUrl)
        assertEquals("1993-04-02", details.releaseDate)
    }
    @Test fun acceptsOnlySafeYouTubeVideoUrlsAndRepairsKnownMalformedIds() {
        assertEquals("https://www.youtube.com/watch?v=IasAeIYDV_s",
            ExoDosArtwork.videoUrl("http://www.youtube.com/watch?v=IasAeIYDV_s"))
        assertEquals("https://www.youtube.com/watch?v=b9RE7yzk7NY",
            ExoDosArtwork.videoUrl("http://www.youtube.com/watch?v=https://b9RE7yzk7NY"))
        assertEquals("https://youtu.be/abc12345", ExoDosArtwork.videoUrl("https://youtu.be/abc12345"))
        assertNull(ExoDosArtwork.videoUrl("javascript:alert(1)"))
        assertNull(ExoDosArtwork.videoUrl("https://example.org/trailer"))
    }
    @Test fun readsOnlyExplicitUnambiguousReleaseYearsFromArchiveNames() {
        fun year(title: String) = ExoDosProvider.parseIndex(
            metadata(gameFile.replace("Example (1993)", title))
        ).entries.single().year
        assertEquals(1993, year("Example (1993)"))
        assertEquals(1996, year("Aliens (1996)(Christoph Roschter)"))
        assertEquals(1984, year("Blackjack (IBM)(1984)"))
        assertEquals(1991, year("'Nam 1965-1975 (1991)"))
        assertNull(year("Bangalore (198x)"))
        assertNull(year("Game 1993"))
        assertNull(year("Game (1993) sequel"))
        assertNull(year("Game (1993)(1994)"))
    }

    @Test fun yearFilterIncludesBoundariesAndDoesNotGuessUnknownYears() {
        val entries = listOf("Before (1979)", "First (1980)", "Last (1990)", "After (1991)",
            "Unknown (198x)", "No date").map { ExoDosEntry(it, "$it.zip", hash, 100) }
        assertEquals(listOf("First (1980)", "Last (1990)"),
            entries.filter { it.matchesYearRange(1980, 1990) }.map { it.title })
        assertEquals(6, entries.count { it.matchesYearRange(null, null) })
        assertEquals(3, entries.count { it.matchesYearRange(1980, null) })
        assertEquals(3, entries.count { it.matchesYearRange(null, 1990) })
        assertEquals(listOf("Last (1990)"),
            entries.filter { it.matchesYearRange(1990, 1990) }.map { it.title })
        assertTrue(entries.none { it.matchesYearRange(1990, 1980) })
    }

    @Test fun cachesFileIndexAcrossProviderRestartsWithoutAnotherDownload() {
        val directory = folder.newFolder("index")
        val now = 1_700_000_000_000L
        val payload = metadata(gameFile).toByteArray()
        val provider = ExoDosProvider(directory)
        val index = provider.index(now = now) { payload }
        assertEquals(index, provider.index(now = now + 1) { throw AssertionError("Unexpected network request") })
        assertEquals(index, ExoDosProvider(directory).index(now = now + 1000) {
            throw AssertionError("Restart downloaded a fresh index")
        })
        assertArrayEquals(payload, File(directory, ExoDosProvider.INDEX_CACHE_FILE).readBytes())
        assertEquals(listOf(ExoDosProvider.INDEX_CACHE_FILE), directory.list()!!.toList())
    }

    @Test fun cacheAgeDoesNotSlideAndExplicitRefreshBypassesBothCaches() {
        val directory = folder.newFolder("expiry")
        val now = 1_700_000_000_000L
        ExoDosProvider(directory).index(now = now) { metadata(gameFile).toByteArray() }
        val provider = ExoDosProvider(directory)
        val expiry = now + ExoDosProvider.INDEX_CACHE_MAX_AGE_MS
        provider.index(now = expiry - 1) { throw AssertionError("Cache expired early") }
        val updated = metadata(gameFile.replace("Example (1993)", "Updated"))
        assertEquals("Updated", provider.index(now = expiry) { updated.toByteArray() }.entries.single().title)
        val refreshed = metadata(gameFile.replace("Example (1993)", "Refreshed"))
        assertEquals("Refreshed", provider.index(forceRefresh = true, now = expiry + 1) {
            refreshed.toByteArray()
        }.entries.single().title)
        assertEquals("Refreshed", ExoDosProvider(directory).index(now = expiry + 2) {
            throw AssertionError("Refreshed cache was not persisted")
        }.entries.single().title)
    }

    @Test fun failedOrInvalidRefreshPreservesTheLastValidatedIndex() {
        val directory = folder.newFolder("failed-refresh")
        val now = 1_700_000_000_000L
        val payload = metadata(gameFile).toByteArray()
        val provider = ExoDosProvider(directory)
        val original = provider.index(now = now) { payload }
        val invalid = listOf<() -> ByteArray>(
            { throw IOException("Offline") },
            { "{".toByteArray() },
            { metadata(gameFile, ""","access-restricted-item":"true"""").toByteArray() },
            { ByteArray(16 * 1024 * 1024 + 1) }
        )
        for (fetch in invalid) {
            assertThrows(IOException::class.java) { provider.index(forceRefresh = true, now = now + 1, fetch = fetch) }
            val file = File(directory, ExoDosProvider.INDEX_CACHE_FILE)
            assertArrayEquals(payload, file.readBytes())
            assertEquals(now, file.lastModified())
            assertEquals(original, provider.index(now = now + 2) { throw AssertionError("Lost in-memory cache") })
            assertEquals(listOf(ExoDosProvider.INDEX_CACHE_FILE), directory.list()!!.toList())
        }
    }

    @Test fun corruptCachedIndexReportsRecoveryAndExplicitRefreshReplacesIt() {
        val directory = folder.newFolder("corrupt")
        val now = 1_700_000_000_000L
        File(directory, ExoDosProvider.INDEX_CACHE_FILE).apply {
            writeText("{")
            assertTrue(setLastModified(now))
        }
        val provider = ExoDosProvider(directory)
        val error = assertThrows(IOException::class.java) {
            provider.index(now = now) { throw AssertionError("Corrupt cache was silently ignored") }
        }
        assertTrue(error.message!!.contains("Refresh index"))
        val recovered = provider.index(forceRefresh = true, now = now) { metadata(gameFile).toByteArray() }
        assertEquals(recovered, ExoDosProvider(directory).index(now = now + 1) {
            throw AssertionError("Recovered cache was not saved")
        })
    }

    @Test fun mouseCheckedStartupUsesBuiltinOnlyForTheVerifiedMissingHelperContract() {
        val batch = "echo OFF\nmousechk\nif errorlevel 1 goto exit\ncd camman\nfxnoshow video\ncd ..\n:exit\necho ON"
        val game = zip("GAME/RUN.BAT" to batch, "GAME/FXNOSHOW.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val translated = ExoDosProvider.translateConfig("GAME", config, input)
                assertTrue(translated.contains("cd \\GAME\nRUN"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/RUN.BAT")).reader().readText())
                assertNull(input.getEntry("GAME/MOUSECHK.COM"))
            }
        } finally { game.delete() }
        for (command in listOf("mousechk", "mousechk /x", "mousechk.exe", "unknownchk")) {
            val source = if (command == "mousechk") "$command\nRUN" else
                "$command\nif errorlevel 1 goto exit\nRUN\n:exit"
            val missing = zip("GAME/START.BAT" to source, "GAME/RUN.EXE" to "synthetic")
            try {
                ZipFile(missing).use { input ->
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                    }
                }
            } finally { missing.delete() }
        }
    }

    @Test fun preservesProvidedMouseHelperAndTracksLiteralBatchDirectories() {
        val source = "MOUSECHK\nif errorlevel 1 goto done\ncd SUB\nRUN DATA\ncd ..\n:done"
        val game = zip("GAME/START.BAT" to source, "GAME/MOUSECHK.EXE" to "provided",
            "GAME/SUB/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                assertEquals("provided", input.getInputStream(input.getEntry("GAME/MOUSECHK.EXE")).reader().readText())
            }
        } finally { game.delete() }
        val branched = zip("GAME/START.BAT" to
            "choice /c:12 /n\nif errorlevel 2 goto other\ncd SUB\n:other\nRUN",
            "GAME/SUB/RUN.EXE" to "synthetic", "GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(branched).use { input ->
                val error = assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                }
                assertTrue(error.message!!.contains("ambiguous across batch branches"))
            }
        } finally { branched.delete() }
    }

    @Test fun followsEpisodeMenuBranchesWithoutRewritingTheProvidedBatch() {
        val batch = ":menu\nchoice /c:123 /n\nif errorlevel = 3 goto quit\n" +
            "if errorlevel = 2 goto second\nif errorlevel = 1 goto first\n" +
            ":first\ncd PART1\nEPISODE1\ngoto menu\n" +
            ":second\ncd PART2\nEPISODE2\npause\ngoto menu\n:quit\nexit"
        for (includeSecond in listOf(true, false)) {
            val entries = mutableListOf("GAME/START.BAT" to batch, "GAME/PART1/EPISODE1.EXE" to "synthetic")
            if (includeSecond) entries += "GAME/PART2/EPISODE2.EXE" to "synthetic"
            val source = zip(*entries.toTypedArray())
            try {
                ZipFile(source).use { input ->
                    if (includeSecond) {
                        val translated = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                        assertTrue(translated.contains("cd \\GAME\nSTART"))
                        assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
                    } else {
                        val error = assertThrows(IOException::class.java) {
                            ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                        }
                        assertTrue(error.message!!.contains("EPISODE2"))
                    }
                }
            } finally { source.delete() }
        }
    }

    @Test fun preservesBooleanGatedOptionalSaveTransferMenus() {
        val batch = """
            :menu
            choice /C:12 /N
            if errorlevel 2 goto transfer
            RUN
            goto quit
            :transfer
            cd..
            SET FOUND=FALSE
            IF EXIST .\PART1\SAVE.BIN SET FOUND=TRUE
            IF %FOUND%==FALSE echo No previous save
            IF %FOUND%==FALSE echo.
            IF %FOUND%==FALSE pause
            IF %FOUND%==FALSE goto menu
            IF EXIST .\PART1\SAVE.BIN echo Import previous save
            copy .\PART1\SAVE.BIN .\GAME\SAVE.BIN
            cd GAME
            CONVERT
            goto menu
            :quit
            exit
        """.trimIndent()
        for (includeSave in listOf(false, true)) {
            val entries = mutableListOf("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic",
                "GAME/CONVERT.EXE" to "synthetic")
            if (includeSave) entries += "PART1/SAVE.BIN" to "synthetic save"
            val game = zip(*entries.toTypedArray())
            try {
                ZipFile(game).use { input ->
                    val translated = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                    assertTrue(translated.contains("cd \\GAME\nSTART"))
                    assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
                }
            } finally { game.delete() }
        }
    }

    @Test fun requiresLiteralBooleanInitializationOnEveryPathAndRejectsOtherExpansions() {
        val programs = listOf(
            "IF %PATH%==FALSE echo inherited\nRUN",
            "choice /C:12 /N\nif errorlevel 2 goto check\nSET FOUND=FALSE\n:check\nIF %FOUND%==FALSE pause\nRUN",
            "IF EXIST RUN.EXE SET FOUND=FALSE\nIF %FOUND%==FALSE pause\nRUN",
            "SET FOUND=FALSE\nSET FOUND=unknown\nIF %FOUND%==FALSE pause\nRUN",
            "SET FOUND=FALSE\nIF %FOUND%==FALSE RUN",
            "SET FOUND=FALSE\nIF %FOUND%==FALSE echo %PATH%\nRUN",
            "SET FOUND=FALSE\nIF %FOUND%==FALSE goto missing\nRUN",
            "SET FOUND=FALSE\nIF %FOUND%==FALSE echo safe & del SAVE.BIN\nRUN",
            "IF EXIST RUN.EXE SET FOUND=%PATH%\nRUN"
        )
        for (batch in programs) {
            val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic")
            try {
                ZipFile(game).use { input ->
                    assertThrows(batch, IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                    }
                }
            } finally { game.delete() }
        }
    }

    @Test fun preservesDosFileRedirectionAcrossProgramsHelpersAndMenus() {
        val programs = listOf(
            "RUN.EXE DATA /s >tmp.txt",
            "RUN.EXE>>.\\LOG.TXT",
            "RUN.EXE <INPUT.DAT >LOGS\\OUT.TXT",
            "RUN.EXE >LOGS\\OUT.TXT <INPUT.DAT",
            "RUN.EXE >NUL:",
            "RUN.EXE <nul >con",
            "RUN.EXE %1 >LOG.TXT",
            "RUN.EXE >FIRST.TXT >LAST.TXT",
            "RUN.EXE <MISSING.DAT <INPUT.DAT",
            "echo \"literal > character\"\nRUN.EXE",
            "echo Started>TRACE.LOG\nRUN.EXE <TRACE.LOG",
            "echo Started>\\GAME\\TRACE.LOG\nRUN.EXE <.\\TRACE.LOG",
            "pause >NUL\nRUN.EXE",
            "choice /C:12 /N\nif errorlevel 2 goto other\necho One>TRACE.LOG\ngoto ready\n" +
                ":other\necho Two>>TRACE.LOG\n:ready\nRUN.EXE <TRACE.LOG"
        )
        for (batch in programs) {
            val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic",
                "GAME/INPUT.DAT" to "synthetic input", "GAME/LOGS/KEEP.DAT" to "synthetic")
            try {
                ZipFile(game).use { input ->
                    val translated = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                    assertTrue(batch, translated.contains("cd \\GAME\nSTART"))
                    assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
                }
            } finally { game.delete() }
        }
    }

    @Test fun directoryDisplayDoesNotBecomeAProgramOrRejectTheFollowingCall() {
        for (command in listOf("cd", "CD", "chdir", "CHDIR")) {
            val batch = "$command\nRUN.EXE\nexit"
            val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic")
            try {
                ZipFile(game).use { input ->
                    val source = config.replace("c:\n", "c:\n$command\n").replace("@RUN", "@call START")
                    val translated = ExoDosProvider.translateConfig("GAME", source, input)
                    assertTrue(command, translated.contains("cd \\GAME\ncall START\nexit"))
                    assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
                }
            } finally { game.delete() }
        }
    }

    @Test fun normalizesLiteralDirectorySyntaxBeforeResolvingTheConfiguredProgram() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (command in listOf("cd .\\GAME", "CD\\GAME", "CHDIR GAME", "cd GAME\\..\\GAME")) {
                    val translated = ExoDosProvider.translateConfig("GAME", config.replace("cd GAME", command), input)
                    assertTrue(command, translated.contains("cd \\GAME\nRUN\nexit"))
                }
            }
        } finally { game.delete() }
    }

    @Test fun redirectedMenusStillRequireSafePathsDefiniteInputAndRealExecutables() {
        val programs = listOf(
            "RUN.EXE >",
            "RUN.EXE >>>OUT.TXT",
            "RUN.EXE >ONE.TXT>TWO.TXT",
            "RUN.EXE >\"SPACE NAME.TXT\"",
            "RUN.EXE >..\\OUT.TXT",
            "RUN.EXE >C:\\OUT.TXT",
            "RUN.EXE >%TEMP%\\OUT.TXT",
            "RUN.EXE >*.TXT",
            "RUN.EXE >MISSING\\OUT.TXT",
            "RUN.EXE >LOGS",
            "RUN.EXE <MISSING.DAT",
            "RUN.EXE >RUN.EXE",
            "RUN.EXE >NEW.BAT",
            "RUN.EXE 2>ERROR.TXT",
            "RUN.EXE >OUT.TXT & del SAVE.DAT",
            "RUN.EXE >OUT.TXT | OTHER",
            "RUN.EXE >OUT.TXT^more",
            "MISSING.EXE >OUT.TXT",
            "echo \"unterminated\nRUN.EXE",
            "choice /C:12 /N\nif errorlevel 2 goto ready\necho One>TRACE.LOG\n:ready\nRUN.EXE <TRACE.LOG"
        )
        for (batch in programs) {
            val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic",
                "GAME/LOGS/KEEP.DAT" to "synthetic")
            try {
                ZipFile(game).use { input ->
                    assertThrows(batch, IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@START"), input)
                    }
                }
            } finally { game.delete() }
        }
    }

    @Test fun indexesOnlyRootGameArchivesAndRetainsIdentityAndRestrictions() {
        val index = ExoDosProvider.parseIndex(metadata(
            """$gameFile,
                {"name":"eXoDOS/eXo/eXoDOS/!german/Example.zip","size":"9","sha1":"$hash"},
                {"name":"eXoDOS/Content/GameData/eXoDOS/Example.zip","size":"9","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/Locked.zip","size":"9","sha1":"$hash","private":"true"},
                {"name":"eXoDOS/eXo/eXoDOS/Huge.zip","size":"999999999","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/Large.zip","size":"${64L * 1024 * 1024 + 1}","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/Unknown.zip","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/Empty.zip","size":"0","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/Invalid.zip","size":"-1","sha1":"$hash"},
                {"name":"eXoDOS/eXo/eXoDOS/No hash.zip","size":"9"}
            """.trimIndent()
        ))
        assertEquals(8, index.entries.size)
        val entry = index.entries.single { it.title == "Example (1993)" }
        assertEquals("eXoDOS/eXo/eXoDOS/Example (1993).zip", entry.fileName)
        assertTrue(entry.id.startsWith("exodos:"))
        assertNull(entry.unavailable)
        assertTrue(index.entries.single { it.title == "Locked" }.unavailable!!.contains("restricted"))
        assertNull(index.entries.single { it.title == "Huge" }.unavailable)
        assertNull(index.entries.single { it.title == "Large" }.unavailable)
        assertNull(index.entries.single { it.title == "Unknown" }.unavailable)
        assertTrue(index.entries.single { it.title == "Empty" }.unavailable!!.contains("empty"))
        assertTrue(index.entries.single { it.title == "Invalid" }.unavailable!!.contains("invalid"))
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

    private fun discZip(raw: Boolean, batch: String = "@RUN +S", cueName: String = "DISC.IMG",
        corrupt: Boolean = false, imageName: String = "DISC", multiTrack: Boolean = false,
        paddingBytes: Int = 0): File {
        val image = ByteArray(24 * 2048)
        fun record(name: ByteArray, block: Int, size: Int, directory: Boolean = false): ByteArray {
            val length = 33 + name.size + if (name.size % 2 == 0) 1 else 0
            return ByteArray(length).apply {
                this[0] = length.toByte()
                for (index in 0..3) {
                    this[2 + index] = (block ushr (index * 8)).toByte()
                    this[10 + index] = (size ushr (index * 8)).toByte()
                }
                this[25] = if (directory) 2 else 0
                this[32] = name.size.toByte()
                name.copyInto(this, 33)
            }
        }
        image[16 * 2048] = 1
        "CD001\u0001".toByteArray().copyInto(image, 16 * 2048 + 1)
        record(byteArrayOf(0), 20, 2048, true).copyInto(image, 16 * 2048 + 156)
        val commands = batch.toByteArray()
        var at = 20 * 2048
        for (entry in listOf(record("START.BAT;1".toByteArray(), 22, commands.size),
            record("RUN.EXE;1".toByteArray(), if (corrupt) 1000 else 23, 9))) {
            entry.copyInto(image, at)
            at += entry.size
        }
        commands.copyInto(image, 22 * 2048)
        "synthetic".toByteArray().copyInto(image, 23 * 2048)
        val payload = if (raw) ByteArray((if (multiTrack) 30 else 24) * 2352 + paddingBytes).apply {
            for (sector in 0..23) image.copyInto(this, sector * 2352 + 16,
                sector * 2048, (sector + 1) * 2048)
        } else image
        val cue = buildString {
            append("""FILE "$cueName" BINARY
TRACK 1 MODE1/${if (raw) 2352 else 2048}
INDEX 1 00:00:00""")
            if (multiTrack) append("\nTRACK 2 AUDIO\nINDEX 1 00:00:24")
        }
        val file = folder.newFile()
        ZipOutputStream(file.outputStream()).use { output ->
            for ((path, bytes) in listOf(
                "GAME/CD/$imageName.CUE" to cue.toByteArray(),
                "GAME/CD/$imageName.IMG" to payload,
                "GAME/CD/DISC.ISO" to image,
                "GAME/RUN.EXE" to "synthetic".toByteArray(),
                "GAME/START.BAT" to "MISSING".toByteArray()
            )) {
                output.putNextEntry(ZipEntry(path))
                output.write(bytes)
                output.closeEntry()
            }
        }
        return file
    }

    private val discConfig = """
        [autoexec]
        mount c .\eXoDOS\GAME
        imgmount d .\eXoDOS\GAME\CD\DISC.CUE -t cdrom
        d:
        call START
        exit
    """.trimIndent()

    @Test fun mountsPublishedDataDiscAndValidatesItsOwnStartupRatherThanHostFiles() {
        for (raw in listOf(false, true)) ZipFile(discZip(raw)).use { input ->
            val actual = ExoDosProvider.translateConfig("GAME", discConfig, input)
            assertEquals("[autoexec]\n@echo off\nmount c GAME\nc:\n" +
                "imgmount d \"GAME/CD/DISC.CUE\" -t cdrom\nd:\ncall START\nexit\n", actual)
        }
        ZipFile(discZip(false)).use { input ->
            assertTrue(ExoDosProvider.translateConfig("GAME", discConfig.replace("DISC.CUE", "DISC.ISO"), input)
                .contains("imgmount d \"GAME/CD/DISC.ISO\" -t cdrom\nd:\ncall START"))
            val hostStartup = ExoDosProvider.translateConfig("GAME",
                discConfig.replace("\nd:", "\nc:").replace("call START", "RUN"), input)
            assertTrue(hostStartup.contains("mount c .\nc:\n"))
            assertTrue(hostStartup.contains("cd \\GAME\nRUN\n"))
        }
    }

    @Test fun acceptsCdImageLargerThanGeneralBundleEntryLimit() {
        ZipFile(discZip(raw = true, paddingBytes = 3 * 1024 * 1024)).use { input ->
            val actual = ExoDosProvider.translateConfig("GAME", discConfig, input)
            assertTrue(actual.contains("""imgmount d "GAME/CD/DISC.CUE" -t cdrom
d:
call START"""))
        }
    }

    @Test fun bestEffortAutoMountsSingleValidCueAfterSwitchingToCDrive() {
        val cue = """
            FILE "Astrorck.BIN" BINARY
            TRACK 01 MODE1/2352
            INDEX 01 00:00:00
            TRACK 02 AUDIO
            PREGAP 00:02:00
            INDEX 01 25:29:43
        """.trimIndent()
        val archive = zip(
            "Astrorck/CD/Astrorck.CUE" to cue,
            "Astrorck/CD/Astrorck.BIN" to "synthetic BIN",
            "Astrorck/ASTRODOS/ASTRODOS.EXE" to "synthetic EXE"
        )
        val source = """
            [dosbox]
            machine=svga_s3
            memsize=63
            [autoexec]
            mount c .
            c:
            cd ASTRODOS
            ASTRODOS
            exit
        """.trimIndent()
        try {
            ZipFile(archive).use { input ->
                val translated = ExoDosConfig.translate("Astrorck", source, input, bestEffort = true)
                assertTrue(translated.contains("""mount c .
c:
imgmount d "Astrorck/CD/Astrorck.CUE" -t cdrom
cd Astrorck
cd ASTRODOS
ASTRODOS"""))
            }
        } finally { archive.delete() }
    }

    @Test fun bestEffortResolvesRelativeStartupFolderInsideArchiveGameDirectory() {
        val archive = zip(
            "Astrorck/ASTRODOS/ASTRODOS.EXE" to "synthetic EXE",
            "Astrorck/ASTRODOS/DOS4GW.EXE" to "synthetic runtime",
            "Astrorck/OTHER/OTHER.EXE" to "other game"
        )
        val source = """
            [dosbox]
            machine=svga_s3
            [autoexec]
            mount c .
            c:
            cd ASTRODOS
            ASTRODOS
            exit
        """.trimIndent()
        try {
            ZipFile(archive).use { input ->
                val translated = ExoDosConfig.translate("Astrorck", source, input, bestEffort = true)
                assertTrue(translated.contains("""mount c .
c:
cd Astrorck
cd ASTRODOS
ASTRODOS"""))
            }
        } finally { archive.delete() }
    }

    @Test fun bestEffortDoesNotGuessWhenMultipleValidCuesExist() {
        val cue = """
            FILE "DISC.BIN" BINARY
            TRACK 01 MODE1/2048
            INDEX 01 00:00:00
        """.trimIndent()
        val archive = zip(
            "GAME/CD1/DISC1.CUE" to cue,
            "GAME/CD1/DISC.BIN" to "disc one",
            "GAME/CD2/DISC2.CUE" to cue,
            "GAME/CD2/DISC.BIN" to "disc two"
        )
        val source = """
            [dosbox]
            machine=svga_s3
            [autoexec]
            mount c .
            c:
            RUN
            exit
        """.trimIndent()
        try {
            ZipFile(archive).use { input ->
                val translated = ExoDosConfig.translate("GAME", source, input, bestEffort = true)
                assertFalse(translated.contains("imgmount d"))
            }
        } finally { archive.delete() }
    }

    @Test fun bestEffortRetainsCdMountForUninspectableMultiTrackCue() {
        val cue = """
            FILE "cd.BIN" BINARY
            TRACK 1 MODE1/2352
            INDEX 1 00:00:00
            TRACK 2 AUDIO
            INDEX 1 00:00:10
        """.trimIndent()
        val source = """
            [dosbox]
            machine=svga_s3
            memsize=63
            [autoexec]
            mount c .
            imgmount d "./eXoDOS/DBorD/CD/cd.cue" -t cdrom
            d:
            call wildwest
            exit
        """.trimIndent()
        val game = zip("DBorD/CD/cd.cue" to cue, "DBorD/CD/cd.BIN" to "synthetic BIN")
        try { ZipFile(game).use { input ->
            val result = ExoDosConfig.translate("DBorD", source, input, bestEffort = true)
            assertTrue(result.contains("""imgmount d "DBorD/CD/cd.cue" -t cdrom"""))
            assertTrue(result.contains("""d:
call wildwest"""))
        } } finally { game.delete() }
    }

    @Test fun acceptsMultiTrackDataCueWithAudioTracks() {
        ZipFile(discZip(raw = true, multiTrack = true)).use { input ->
            val actual = ExoDosProvider.translateConfig("GAME", discConfig, input)
            assertTrue(actual.contains("""imgmount d "GAME/CD/DISC.CUE" -t cdrom
d:
call START"""))
        }
    }

    @Test fun imageStartupRejectsMissingFilesUnsafeCueReferencesCorruptExtentsAndUnsafeBatches() {
        for (archive in listOf(discZip(true, cueName = "../DISC.IMG"),
            discZip(true, cueName = "MISSING.IMG"), discZip(true, corrupt = true),
            discZip(true, batch = "RUN & del SAVE.DAT"), discZip(true, batch = "MISSING"))) {
            ZipFile(archive).use { input ->
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", discConfig, input)
                }
            }
        }
        ZipFile(discZip(true)).use { input ->
            for (source in listOf(discConfig.replace("GAME\\CD", "OTHER\\CD"),
                discConfig.replace("GAME\\CD", "GAME\\..\\CD"), discConfig.replace("call START", "MISSING"))) {
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source, input)
                }
            }
        }
    }

    @Test fun acceptsSafeLongImageNamesWithoutAllowingHostPathsOrTraversal() {
        for (filename in listOf("Bible_Adventures", "Bible Adventures")) {
            ZipFile(discZip(true, cueName = "$filename.IMG", imageName = filename)).use { input ->
                val source = discConfig.replace(".\\eXoDOS\\GAME\\CD\\DISC.CUE",
                    "\".\\eXoDOS\\GAME\\CD\\$filename.CUE\"")
                assertTrue(ExoDosProvider.translateConfig("GAME", source, input)
                    .contains("imgmount d \"GAME/CD/$filename.CUE\" -t cdrom"))
                for (unsafe in listOf("C:\\GAME\\CD\\$filename.CUE", ".\\eXoDOS\\GAME\\..\\$filename.CUE",
                    ".\\eXoDOS\\GAME\\CD\\..\\$filename.CUE")) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME",
                            source.replace(".\\eXoDOS\\GAME\\CD\\$filename.CUE", unsafe), input)
                    }
                }
            }
        }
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

    @Test fun mt32FallbackRequiresApprovalAndPreservesBuiltInSoundAndStartup() {
        val original = config.replace("[autoexec]", """
            [midi]
            mididevice=mt32
            mpu401=intelligent
            fluid.soundfont=.\mt32\SoundCanvas.sf2
            mt32.romdir=.\mt32
            [mt32]
            romdir=.\mt32
            [sblaster]
            sbtype=sb16
            irq=7
            [autoexec]
        """.trimIndent())
        assertThrows(IOException::class.java) { ExoDosConfig.prepareAudio(original) { false } }
        assertThrows(IOException::class.java) {
            ExoDosConfig.prepareAudio(original.replace("mpu401=intelligent",
                "mpu401=intelligent\nmpu401=uart")) { true }
        }
        var approvals = 0
        val fallback = ExoDosConfig.prepareAudio(original) { approvals++; true }
        assertEquals(1, approvals)
        ZipFile(zip("GAME/RUN.EXE" to "synthetic")).use { input ->
            val actual = ExoDosProvider.translateConfig("GAME", fallback, input)
            assertTrue(actual.contains("[midi]\nmpu401=none\nmididevice=none\n"))
            assertTrue(actual.contains("[sblaster]\nsbtype=sb16\noplmode=opl2\nirq=7\n"))
            assertTrue(actual.endsWith("cd \\GAME\nRUN\nexit\n"))
            assertFalse(actual.contains("romdir"))
            assertFalse(actual.contains("soundfont"))
            assertThrows(IOException::class.java) {
                ExoDosProvider.translateConfig("GAME", fallback.replace("memsize=16", "memsize=999"), input)
            }
            val absentCard = original.substringBefore("[sblaster]") + original.substringAfter("[sblaster]")
                .substringAfter("[autoexec]").let { "[autoexec]$it" }
            assertTrue(ExoDosProvider.translateConfig("GAME",
                ExoDosConfig.prepareAudio(absentCard) { true }, input)
                .contains("[sblaster]\nsbtype=sb16\noplmode=opl2\n"))
        }
    }

    @Test fun stagingBankAndAutoMidiRequireExplicitAudioChoice() {
        val source = config.replace("[autoexec]",
            "[midi]\nmididevice=auto\n[fluidsynth]\nsoundfont=.\\mt32\\SoundCanvas.sf2\n[autoexec]")
        assertThrows(IOException::class.java) { ExoDosConfig.prepareAudio(source) { false } }
        assertThrows(IOException::class.java) {
            ExoDosConfig.prepareAudio(source, selectedMt32 = true) { false }
        }
        val fallback = ExoDosConfig.prepareAudio(source) { true }
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val muted = ExoDosConfig.translate("GAME", fallback, input)
                assertTrue(muted.contains("mididevice=none"))
                assertFalse(muted.contains("SoundCanvas.sf2"))
                val selected = ExoDosConfig.prepareAudio(source, selectedSoundFont = true) {
                    throw AssertionError("Selected bank must not request fallback")
                }
                val translated = ExoDosConfig.translate("GAME", selected, input, selectedSoundFont = true)
                assertTrue(translated.contains("[fluid]\nsoundfont=.\\mt32\\SoundCanvas.sf2"))
                assertTrue(SoundFontConfiguration.apply(translated, true)
                    .contains("midiconfig=.jsdos/dos4all-selected.sf2"))
                assertThrows(IOException::class.java) {
                    ExoDosConfig.translate("GAME",
                        selected.replace("[autoexec]", "[fluid]\nsoundfont=OTHER.sf2\n[autoexec]"),
                        input, selectedSoundFont = true)
                }
            }
        } finally { game.delete() }
    }

    @Test fun commonClassicAndApprovedStagingSettingsKeepTheirMeaningVisible() {
        val original = config.replace("[autoexec]",
            "[sblaster]\noplemu=nuked\n[dos]\nkeyboardlayout=none\n" +
                "[voodoo]\nvoodoo_multithreading=true\n" +
                "[joystick]\njoy_x_calibration=auto\n[midi]\nfluid.gain=.2\n[autoexec]")
            .replace("core=normal", "core=dynamic")
            .replace("[joystick]\ntimed=false\n", "")
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                assertThrows(IOException::class.java) { ExoDosConfig.translate("GAME", original, input) }
                val translated = ExoDosConfig.translate("GAME", original, input, approveMcbCompatibility = { true })
                assertTrue(translated.contains("keyboardlayout=none"))
                assertTrue(translated.contains("oplemu=default"))
                assertTrue(translated.contains("core=normal"))
                assertFalse(translated.contains("fluid.gain"))
                assertTrue(translated.contains("user approved default OPL emulation instead of Nuked OPL"))
                assertTrue(translated.contains("user approved classic-core compatibility"))
                assertFalse(translated.contains("voodoo_multithreading"))
                for (bad in listOf(
                    original.replace("voodoo_multithreading=true", "voodoo_multithreading=maybe"),
                    original.replace("joy_x_calibration=auto", "joy_x_calibration=unsafe"),
                    original.replace("fluid.gain=.2", "fluid.gain=NaN"),
                    original.replace("keyboardlayout=none", "keyboardlayout=unknown")
                )) {
                    assertThrows(IOException::class.java) {
                        ExoDosConfig.translate("GAME", bad, input, approveMcbCompatibility = { true })
                    }
                }
            }
        } finally { game.delete() }
    }

    @Test fun selectedMt32PreservesRequestedMidiAndRejectsUnsupportedSettings() {
        val original = config.replace("[autoexec]",
            "[midi]\nmididevice=mt32\nmpu401=intelligent\nfluid.soundfont=.\\mt32\\SoundCanvas.sf2\n" +
                "mt32.romdir=.\\mt32\n[mt32]\nromdir=.\\mt32\n[autoexec]")
        val prepared = ExoDosConfig.prepareAudio(original, selectedMt32 = true) {
            throw AssertionError("Selected MT-32 ROMs requested AdLib fallback")
        }
        ZipFile(zip("GAME/RUN.EXE" to "synthetic")).use { input ->
            val translated = ExoDosConfig.translate("GAME", prepared, input, selectedMt32 = true)
            assertTrue(translated.contains("mididevice=mt32"))
            assertTrue(translated.contains("mpu401=intelligent"))
            assertTrue(translated.contains("# Inactive FluidSynth setting:"))
            assertFalse(translated.contains("mididevice=none"))
            assertTrue(translated.endsWith("cd \\GAME\nRUN\nexit\n"))
        }
        assertThrows(IOException::class.java) {
            ExoDosConfig.prepareAudio(original.replace("[mt32]", "[mt32]\nreverb=off"), selectedMt32 = true) { true }
        }
    }

    @Test fun inactiveMt32RomSettingsDoNotRequireRomsOrChangeSelectedMidiDevice() {
        val original = config.replace("[autoexec]",
            "[midi]\nmididevice=fluidsynth\n[mt32]\nromdir=.\\mt32\n[autoexec]")
        val prepared = ExoDosConfig.prepareAudio(original) { throw AssertionError("Inactive MT-32 requested approval") }
        assertFalse(prepared.contains("[mt32]"))
        ZipFile(zip("GAME/RUN.EXE" to "synthetic")).use { input ->
            assertTrue(ExoDosProvider.translateConfig("GAME", prepared, input, true)
                .contains("mididevice=fluidsynth"))
        }
    }

    @Test fun unavailableSoundFontFallbackRequiresApprovalAndPreservesExplicitBank() {
        val original = config.replace("[autoexec]",
            "[midi]\nfluid.soundfont=.\\mt32\\SoundCanvas.sf2\nmt32.romdir=.\\mt32\n[autoexec]")
        assertThrows(IOException::class.java) { ExoDosConfig.prepareAudio(original) { false } }
        var approvals = 0
        val prepared = ExoDosConfig.prepareAudio(original) { approvals++; true }
        assertEquals(1, approvals)
        assertTrue(prepared.startsWith(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE))
        ZipFile(zip("GAME/RUN.EXE" to "synthetic")).use { input ->
            val translated = ExoDosProvider.translateConfig("GAME", prepared, input)
            assertTrue(translated.contains("mpu401=none\nmididevice=none"))
            assertTrue(translated.contains("sbtype=sb16\noplmode=opl2"))
            assertFalse(translated.contains("soundfont"))
            assertTrue(translated.endsWith("cd \\GAME\nRUN\nexit\n"))
            val absentMidi = ExoDosConfig.prepareAudio(original.replace(
                "[midi]\nfluid.soundfont", "[fluid]\nsoundfont")
                .replace("mt32.romdir=.\\mt32\n", "")) { true }
            assertTrue(ExoDosProvider.translateConfig("GAME", absentMidi, input)
                .contains("[midi]\nmididevice=none\nmpu401=none"))
            val selected = ExoDosConfig.prepareAudio(original, true) {
                throw AssertionError("Selected SoundFont requested fallback")
            }
            assertTrue(ExoDosProvider.translateConfig("GAME", selected, input, true)
                .contains("fluid.soundfont=.\\mt32\\SoundCanvas.sf2"))
            assertTrue(ExoDosProvider.translateConfig("GAME",
                selected.replace("[midi]", "[midi]\nmididevice=auto"), input, true)
                .contains("mididevice=auto"))
            for (extra in listOf("mpu401=unknown", "midiconfig=unsafe", "fluid.unknown=value")) {
                assertThrows(IOException::class.java) {
                    val unsafe = ExoDosConfig.prepareAudio(original.replace("[midi]", "[midi]\n$extra")) { true }
                    ExoDosProvider.translateConfig("GAME", unsafe, input)
                }
            }
        }
    }

    @Test fun directoryCdMountRetainsSafeExistingGameDirectory() {
        val original = config.replace("c:\n", "mount d .\\eXoDOS\\GAME\\CD\\ -t cdrom\nc:\n")
        ZipFile(zip("GAME/RUN.EXE" to "synthetic", "GAME/CD/DATA.DAT" to "synthetic")).use { input ->
            val translated = ExoDosProvider.translateConfig("GAME", original, input)
            assertTrue(translated.contains("mount d \"GAME\\CD\" -t cdrom"))
            assertTrue(translated.endsWith("cd \\GAME\nRUN\nexit\n"))
            for (path in listOf("GAME\\..\\CD", "OTHER\\CD", "GAME\\MISSING", "GAME\\CD\\..", "GAME\\CD\\\\BAD")) {
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME",
                        original.replace("GAME\\CD\\", path), input)
                }
            }
            assertThrows(IOException::class.java) {
                ExoDosProvider.translateConfig("GAME",
                    original.replace("c:\n", "mount d .\\eXoDOS\\GAME\\CD\\ -t cdrom\nc:\n"), input)
            }
        }
    }

    @Test fun floppyDrivesMountOnlyExistingDirectoriesInTheSelectedArchive() {
        val source = config.replace("c:\n", "mount a .\\eXoDOS\\GAME\\DISK\\ -t floppy\nc:\n")
        val game = zip("GAME/RUN.EXE" to "synthetic", "GAME/DISK/DATA.DAT" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val translated = ExoDosProvider.translateConfig("GAME", source, input)
                assertTrue(translated.contains("mount a \"GAME\\DISK\" -t floppy"))
                for (path in listOf("OTHER", "GAME\\MISSING", "GAME\\..\\OTHER", "GAME\\DISK\\..")) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME",
                            source.replace("GAME\\DISK\\", path), input)
                    }
                }
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME",
                        source.replace("c:\n", "mount a .\\eXoDOS\\GAME\\DISK -t floppy\nc:\n"), input)
                }
            }
        } finally { game.delete() }
    }

    @Test fun soundFontMidiRequiresExplicitSelectionAndNeverAcceptsMt32OrUnknownAudio() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val midi = "[midi]\nmpu401=intelligent\nmididevice=fluidsynth\n[fluid]\nsoundfont=SoundCanvas.sf2\n"
                val source = config.replace("[autoexec]", "${midi}[autoexec]")
                val missing = assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source, input)
                }

                assertTrue(missing.message!!.contains("Choose a local SF2"))
                assertTrue(missing.message!!.contains("SoundCanvas.sf2"))
                val translated = ExoDosProvider.translateConfig("GAME", source, input, true)
                assertTrue(translated.contains("mpu401=intelligent"))
                assertTrue(translated.contains("soundfont=SoundCanvas.sf2"))
                for (other in listOf(
                    source.replace("mididevice=fluidsynth", "mididevice=mt32"),
                    source.replace("soundfont=SoundCanvas.sf2", "soundfont=SoundCanvas.sf2\nunknown=value"),
                    source.replace("mpu401=intelligent", "mpu401=unknown")
                )) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", other, input, true)
                    }
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preinstallExodosSoundCanvasChoiceStagesOverrideAndRetainsSourceRequirement() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        val root = game.parentFile
        val bankDir = File(root, "${game.name}-banks")
        val sessions = File(root, "${game.name}-sessions")
        val source = config.replace("[autoexec]",
            "[midi]\nmpu401=intelligent\nmididevice=fluidsynth\n" +
                "fluid.soundfont=.\\mt32\\soundcanvas.sf2\n[autoexec]")
        try {
            ZipFile(game).use { input ->
                val missing = assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source, input)
                }
                assertTrue(missing.message!!.contains(".\\mt32\\soundcanvas.sf2"))
                assertTrue(missing.message!!.contains("Choose a local SF2"))
                val translated = ExoDosProvider.translateConfig("GAME", source, input, true)
                assertTrue(translated.contains("fluid.soundfont=.\\mt32\\soundcanvas.sf2"))
                assertThrows(IOException::class.java) { SoundFontConfiguration.apply(translated, false) }
                val alternate = source.replace("fluid.soundfont=", "midiconfig=")
                val alternateMissing = assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", alternate, input)
                }
                assertTrue(alternateMissing.message!!.contains(".\\mt32\\soundcanvas.sf2"))
                val alternateTranslated = ExoDosProvider.translateConfig("GAME", alternate, input, true)
                assertTrue(SoundFontConfiguration.apply(alternateTranslated, true)
                    .contains("midiconfig=.jsdos/dos4all-selected.sf2"))
                val body = ("sfbk" + listOf("INFO", "sdta", "pdta").joinToString("") {
                    "LIST\u0004\u0000\u0000\u0000$it"
                }).toByteArray(Charsets.ISO_8859_1)
                val bankBytes = "RIFF".toByteArray() + byteArrayOf(body.size.toByte(), 0, 0, 0) + body
                val store = SoundFontStore(bankDir)
                store.select("exodos:game", "Different.sf2", ByteArrayInputStream(bankBytes))
                val staged = SessionBundleStaging(sessions).stage(
                    game.readBytes(), translated, "session-1.jsdos", store.get("exodos:game")
                )
                ZipFile(staged).use { session ->
                    val conf = session.getInputStream(session.getEntry(".jsdos/dosbox.conf"))
                        .bufferedReader().use { it.readText() }
                    assertTrue(conf.contains("mididevice=fluidsynth"))
                    assertTrue(conf.contains("midiconfig=.jsdos/dos4all-selected.sf2"))
                    assertFalse(conf.contains("fluid.soundfont"))
                    assertArrayEquals(bankBytes, session.getInputStream(session.getEntry(SoundFontStore.SESSION_PATH)).readBytes())
                }
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source.replace(
                        "fluid.soundfont=.\\mt32\\soundcanvas.sf2",
                        "fluid.soundfont=.\\mt32\\soundcanvas.sf2\nfluid.unknown=value"
                    ), input, true)
                }
                val mt32 = assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source.replace(
                        "fluid.soundfont=.\\mt32\\soundcanvas.sf2", "mt32.romdir=.\\mt32"
                    ), input, true)
                }
                assertTrue(mt32.message!!.contains("kernel panic"))
            }
        } finally {
            game.delete()
            bankDir.deleteRecursively()
            sessions.deleteRecursively()
        }
    }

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

    @Test fun preservesNativeSoundBlasterHardwareAndExplicitDisable() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (type in listOf("sb1", "sb2", "sbpro1", "sbpro2", "sb16", "gb", "none")) {
                    val hardware = "[sblaster]\nsbtype=$type\nsbbase=2a0\nirq=5\ndma=3\nhdma=7\n" +
                        "sbmixer=false\noplmode=dualopl2\noplemu=compat\n"
                    val source = config.replace("[autoexec]", hardware.uppercase() + "[autoexec]")
                    val actual = ExoDosProvider.translateConfig("GAME", source, input)
                    assertTrue(actual.contains(hardware))
                    assertTrue(actual.contains("mount c .\nc:\ncd \\GAME\nRUN\nexit\n"))
                }
                for ((mode, emulator) in listOf("none" to "default", "cms" to "fast", "opl3" to "mame")) {
                    val hardware = "[sblaster]\noplmode=$mode\noplemu=$emulator\n"
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("[autoexec]", hardware + "[autoexec]"), input
                    )
                    assertTrue(actual.contains(hardware))
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun rejectsUnsupportedSoundBlasterValuesInsteadOfUsingNativeFallbacks() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (setting in listOf("sbtype=sbpro", "sbbase=210", "dma=2", "hdma=4",
                    "sbmixer=yes", "oplmode=esfm", "oplemu=nuked")) {
                    val error = assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig(
                            "GAME", config.replace("[autoexec]", "[sblaster]\n$setting\n[autoexec]"), input
                        )
                    }
                    assertTrue(error.message!!.contains("sblaster.$setting"))
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesRegisteredPrefetchCpuOnlyWithCompatibleCores() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val prefetch = config.replace("cputype=auto", "cputype=386_prefetch")
                for (source in listOf(prefetch, prefetch.replace("core=normal", "core=auto"),
                    prefetch.replace("core=normal\n", ""))) {
                    val actual = ExoDosProvider.translateConfig("GAME", source, input)
                    assertTrue(actual.contains("cputype=386_prefetch\ncycles=5000"))
                    assertFalse(actual.contains("cputype=auto"))
                }
                val simple = prefetch.replace("core=normal", "core=simple")
                for (source in listOf(simple, simple.replace(
                    "core=simple\ncputype=386_prefetch", "cputype=386_prefetch\ncore=simple"))) {
                    val error = assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", source, input)
                    }
                    assertTrue(error.message!!.contains("requires cpu.core=auto or normal"))
                }
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig(
                        "GAME", prefetch.replace("386_prefetch", "486_prefetch"), input
                    )
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun resolvesGameMountWithoutCdAndCollectionRootMountWithCd() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val noCd = config.replace("@cd GAME\n", "")
                val rootMount = config.replace("mount c .\\eXoDOS\\GAME", "mount c .\\eXoDOS\\")
                for (startup in listOf(noCd, rootMount, config)) {
                    val actual = ExoDosProvider.translateConfig("GAME", startup, input)
                    assertTrue(actual.contains("mount c .\nc:\ncd \\GAME\nRUN\nexit\n"))
                    assertFalse(actual.contains(".\\eXoDOS"))
                }
                for (path in listOf(".\\eXoDOS\\OTHER", ".\\eXoDOS\\..\\GAME", "C:\\Games\\GAME")) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig(
                            "GAME", config.replace(".\\eXoDOS\\GAME", path), input
                        )
                    }
                }
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", rootMount.replace("@cd GAME\n", ""), input)
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesNativeMixerAndOplRatesWithoutDowngradingThem() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (rate in listOf(8000, 11025, 16000, 22050, 32000, 44100, 48000, 49716)) {
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("prebuffer=20", "rate=$rate\nprebuffer=20")
                            .replace("[autoexec]", "[sblaster]\noplrate=$rate\n[autoexec]"), input
                    )
                    assertTrue(actual.contains("[mixer]\nrate=$rate\nprebuffer=20\n"))
                    assertTrue(actual.contains("[sblaster]\noplrate=$rate\n"))
                }
                for (rate in listOf("0", "4800", "497160", "49716 garbage")) {
                    for (setting in listOf("[mixer]\nrate=$rate", "[sblaster]\noplrate=$rate")) {
                        assertThrows(IOException::class.java) {
                            ExoDosProvider.translateConfig(
                                "GAME", "$setting\n[autoexec]\nmount c .\\eXoDOS\\GAME\nc:\nRUN", input
                            )
                        }
                    }
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun doesNotSilentlyDiscardForeignMcbFaultPolicies() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (policy in listOf("deny", "repair", "report", "allow")) {
                    val error = assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig(
                            "GAME", config.replace("memsize=16", "memsize=16\nmcb_fault_strategy=$policy"), input
                        )
                    }
                    assertTrue(error.message!!.contains("dosbox.mcb_fault_strategy=$policy"))
                    assertTrue(error.message!!.contains("requires a DOSBox Staging memory-fault policy"))
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun mcbDenyCompatibilityRequiresApprovalAndKeepsOtherChecks() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        val sessions = File(game.parentFile, "${game.name}-mcb-sessions")
        val source = config.replace("memsize=16", "memsize=16\nmcb_fault_strategy=deny")
        try {
            ZipFile(game).use { input ->
                var approvals = 0
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source, input, false) { approvals++; false }
                }
                assertEquals(1, approvals)
                val translated = ExoDosProvider.translateConfig("GAME", source, input, false) {
                    approvals++
                    true
                }
                assertEquals(2, approvals)
                assertTrue(translated.contains("# Dos4All: user approved classic memory checks instead of dosbox.mcb_fault_strategy=deny\n"))
                assertTrue(translated.contains("[dosbox]\nmachine=svga_s3\nmemsize=16\n"))
                assertFalse(translated.contains("\nmcb_fault_strategy="))
                assertTrue(source.contains("\nmcb_fault_strategy=deny"))
                val staged = SessionBundleStaging(sessions).stage(game.readBytes(), translated, "session-1.jsdos")
                assertTrue(SessionBundleStaging(sessions).readConfiguration(staged)
                    .contains("# Dos4All: user approved classic memory checks instead of dosbox.mcb_fault_strategy=deny"))
                for (policy in listOf("repair", "report", "allow", "unknown")) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", source.replace("=deny", "=$policy"), input, false) {
                            throw AssertionError("Approval requested for $policy")
                        }
                    }
                }
                for (invalid in listOf(
                    source.replace("memsize=16", "memsize=999"),
                    source.replace("mcb_fault_strategy=deny", "mcb_fault_strategy=deny\nmcb_fault_strategy=deny"),
                    source.replace("@RUN", "@missing")
                )) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", invalid, input, false) { true }
                    }
                }
                ExoDosProvider.translateConfig("GAME", config, input, false) {
                    throw AssertionError("Approval requested for a configuration without deny")
                }
            }
        } finally {
            game.delete()
            sessions.deleteRecursively()
        }
    }

    @Test fun exactIsharAndAcidWarpCompatibilityFamiliesRemainHonest() {
        val game = zip("ISHAR1/START.EXE" to "synthetic", "acidwarp/Acidwarp.exe" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val ishar = """
                    [dosbox]
                    machine=svga_s3
                    memsize=32
                    mcb_fault_strategy=deny
                    vmemsize=auto
                    [render]
                    aspect=true
                    monochrome_palette=green
                    glshader=sharp
                    integer_scaling=auto
                    [composite]
                    composite=auto
                    era=auto
                    [voodoo]
                    voodoo=true
                    voodoo_memsize=4
                    voodoo_threads=auto
                    voodoo_bilinear_filtering=false
                    [cpu]
                    core=auto
                    cputype=auto
                    cpu_cycles=6000
                    cpu_cycles_protected=auto
                    cpu_throttle=false
                    [mixer]
                    rate=48000
                    [midi]
                    mididevice=auto
                    [sblaster]
                    sbtype=sbpro2
                    oplmode=auto
                    sb_filter=modern
                    cms=auto
                    [gus]
                    gus=false
                    ultradir=C:\ULTRASND
                    [mouse]
                    mouse_capture=onclick
                    mouse_middle_release=true
                    mouse_sensitivity=100
                    [speaker]
                    pcspeaker=impulse
                    tandy=auto
                    ps1audio=false
                    lpt_dac=none
                    [reelmagic]
                    reelmagic=off
                    [serial]
                    serial1=dummy
                    phonebookfile=phonebook.txt
                    [dos]
                    xms=true
                    ems=true
                    umb=true
                    ver=5.0
                    [ipx]
                    ipx=false
                    [ethernet]
                    ne2000=false
                    [autoexec]
                    mount c .\eXoDOS\ISHAR1
                    c:
                    cd ishar1
                    START
                    exit
                """.trimIndent()
                var approvals = 0
                val translatedIshar = ExoDosProvider.translateConfig("ISHAR1", ishar, input, true) {
                    approvals++
                    true
                }
                assertTrue(approvals >= 1)
                assertFalse(translatedIshar.contains("\nmcb_fault_strategy="))
                assertFalse(translatedIshar.contains("\nvmemsize="))
                assertTrue(translatedIshar.contains("classic video memory"))
                assertTrue(translatedIshar.contains("Staging-only settings"))

            }
        } finally {
            game.delete()
        }
    }

    @Test fun exactPoliceQuest2StagingConfigurationPassesApprovedFallbackTranslation() {
        val game = zip("PQ2/RUN.BAT" to "@PQ2\nexit", "PQ2/PQ2.EXE" to "synthetic",
            "PQ2/PQ2A.COM" to "synthetic")
        val source = """
            [dosbox]
            machine=svga_s3
            memsize=16
            mcb_fault_strategy=deny
            vmemsize=auto
            [render]
            aspect=true
            monochrome_palette=green
            glshader=sharp
            integer_scaling=auto
            [composite]
            composite=auto
            era=auto
            hue=0
            saturation=100
            contrast=100
            brightness=0
            convergence=0
            [voodoo]
            voodoo_memsize=12
            voodoo_perf=1
            [cpu]
            core=auto
            cputype=auto
            cycles=auto
            [mixer]
            rate=48000
            [midi]
            mididevice=auto
            [fluidsynth]
            soundfont=.\\mt32\\SoundCanvas.sf2
            [mt32]
            romdir=.\\mt32\\rev0
            [sblaster]
            sbtype=sb16
            oplmode=auto
            sb_filter=modern
            [gus]
            gus=true
            ultradir=C:\ULTRASND
            [imfc]
            imfc=true
            [speaker]
            pcspeaker=discrete
            tandy=off
            lpt_dac=none
            ps1audio=false
            [mouse]
            mouse_capture=onclick
            mouse_sensitivity=100
            [serial]
            serial1=dummy
            [dos]
            xms=true
            ems=true
            umb=true
            ver=5.0
            [ipx]
            ipx=false
            [ethernet]
            ne2000=false
            nicbase=300
            nicirq=3
            macaddr=AC:DE:48:88:99:AA
            tcp_port_forwards=
            udp_port_forwards=
            [autoexec]
            mount c .\eXoDOS\PQ2
            c:
            cd pq2
            call run.bat
            exit
        """.trimIndent()
        try {
            ZipFile(game).use { input ->
                var approvals = 0
                val translated = ExoDosProvider.translateConfig("PQ2", source, input, true) {
                    approvals++
                    true
                }
                assertTrue(approvals >= 1)
                assertTrue(translated.contains("classic video memory"))
                assertTrue(translated.contains("Staging-only settings"))
                assertTrue(translated.lowercase().contains("call run"))
                assertFalse(translated.contains("\nmcb_fault_strategy="))
                assertFalse(translated.contains("\nvmemsize="))
            }
        } finally {
            game.delete()
        }
    }

    @Test fun exactIshar1StagingConfigurationPassesApprovedFallbackTranslation() {
        val game = zip(
            "ISHAR1/START.EXE" to "synthetic",
            "ISHAR1/START2.EXE" to "synthetic"
        )
        val source = """
            [sdl]
            fullscreen=false
            fullresolution=desktop
            windowresolution=1280x960
            output=opengl
            texture_renderer=auto
            priority=higher higher
            mapperfile=mapper.map
            [dosbox]
            machine=svga_s3
            memsize=32
            mcb_fault_strategy=deny
            vmemsize=auto
            [render]
            aspect=true
            monochrome_palette=green
            glshader=sharp
            integer_scaling=auto
            [composite]
            composite=auto
            era=auto
            hue=0
            saturation=100
            contrast=100
            brightness=0
            convergence=0
            [voodoo]
            voodoo=true
            voodoo_memsize=4
            voodoo_threads=auto
            voodoo_bilinear_filtering=false
            [cpu]
            core=auto
            cputype=auto
            cpu_cycles=6000
            cpu_cycles_protected=auto
            cpu_throttle=false
            [mixer]
            rate=48000
            [midi]
            mididevice=auto
            [fluidsynth]
            soundfont=.\\mt32\\SoundCanvas.sf2
            [mt32]
            romdir=.\\mt32
            [sblaster]
            sbtype=sbpro2
            sbmixer=true
            sb_filter=modern
            oplmode=auto
            cms=auto
            [gus]
            gus=false
            ultradir=C:\ULTRASND
            [imfc]
            imfc=false
            [innovation]
            sidmodel=none
            [speaker]
            pcspeaker=impulse
            tandy=auto
            lpt_dac=none
            ps1audio=false
            [reelmagic]
            reelmagic=off
            reelmagic_key=auto
            reelmagic_fcode=0
            [serial]
            serial1=dummy
            phonebookfile=phonebook.txt
            [dos]
            xms=true
            ems=true
            umb=true
            ver=5.0
            [ipx]
            ipx=false
            [ethernet]
            ne2000=false
            [autoexec]
            mount c .\eXoDOS\
            c:
            cd ishar1
            cls
            echo.
            echo Use the Numpad with Numlock ON when prompted
            echo to choose a language.
            echo.
            pause
            cls
            set blaster=
            start
            exit
        """.trimIndent()
        try {
            ZipFile(game).use { input ->
                var approvals = 0
                val translated = ExoDosProvider.translateConfig(
                    "ISHAR1", source, input, true
                ) { approvals++; true }
                assertTrue(approvals >= 1)
                assertTrue(translated.contains("classic video memory"))
                assertTrue(translated.contains("Staging-only settings"))
                assertFalse(translated.contains("\nmcb_fault_strategy="))
                assertFalse(translated.contains("\nvmemsize="))
                assertTrue(translated.lowercase().contains("start"))
                assertFalse(translated.contains("[mt32]"))
            }
        } finally {
            game.delete()
        }
    }

    @Test fun representativeStagingMemoryAndPaletteConfigsRemainHonest() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val policeQuest = config
                    .replace("memsize=16", "memsize=16\nvmemsize=auto")
                    .replace("[render]", "[render]\nmonochrome_palette=green")
                var approvals = 0
                val police = ExoDosProvider.translateConfig("GAME", policeQuest, input, false) {
                    approvals++
                    true
                }
                assertEquals(1, approvals)
                assertTrue(police.contains("dosbox.vmemsize=auto"))
                assertTrue(police.contains("render.monochrome_palette=green"))
                assertFalse(police.contains("\nvmemsize="))
                assertTrue(police.contains("classic Hercules"))

                val ishar = config
                    .replace("memsize=16", "memsize=16\nmcb_fault_strategy=deny\nvmemsize=auto")
                    .replace("[render]", "[render]\nmonochrome_palette=green")
                approvals = 0
                val approvedIshar = ExoDosProvider.translateConfig("GAME", ishar, input, false) {
                    approvals++
                    true
                }
                assertEquals(2, approvals)
                assertTrue(approvedIshar.contains("mcb_fault_strategy=deny"))
                assertTrue(approvedIshar.contains("dosbox.vmemsize=auto"))
                assertTrue(ishar.contains("mcb_fault_strategy=deny"))
                assertTrue(ishar.contains("vmemsize=auto"))
            }
        } finally {
            game.delete()
        }
    }

    @Test fun supportsNativeIpxJoystickAndSerialSettings() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val source = config
                    .replace("[joystick]\ntimed=false", "[serial]\nserial1=dummy\n[joystick]\njoysticktype=2axis\ntimed=true\nautofire=false\nbuttonwrap=true\ncircularinput=false\ndeadzone=10\nuse_joy_calibration_hotkeys=false")
                    .replace("[autoexec]", "[ipx]\nipx=false\n[autoexec]")
                val translated = ExoDosProvider.translateConfig("GAME", source, input)
                assertTrue(translated.contains("joysticktype=2axis"))
                assertTrue(translated.contains("deadzone=10"))
                assertTrue(translated.contains("serial1=dummy"))
                assertTrue(translated.contains("ipx=false"))
            }
        } finally {
            game.delete()
        }
    }

    @Test fun supportsNativeGusAndSpeakerSettingsWithoutUnknownSubstitutions() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val source = config
                    .replace("[joystick]\ntimed=false", "[gus]\ngus=true\ngusrate=49716\ngusbase=240\ngusirq=5\ngusdma=3\nultradir=C:\\ULTRASND\n[joystick]\ntimed=false")
                    .replace("[autoexec]", "[speaker]\npcspeaker=true\ntandy=off\ndisney=false\n[autoexec]")
                val translated = ExoDosProvider.translateConfig("GAME", source, input)
                assertTrue(translated.contains("[gus]\ngus=true\ngusrate=49716\ngusbase=240\ngusirq=5\ngusdma=3\nultradir=c:\\ultrasnd"))
                assertTrue(translated.contains("tandy=off"))
                assertTrue(translated.contains("disney=false"))
                for (unsupported in listOf(
                    source.replace("gus=true", "gus=auto"),
                    source.replace("gusrate=49716", "gusrate=12345"),
                    source.replace("gusbase=240", "gusbase=999"),
                    source.replace("gusdma=3", "gusdma=2")
                )) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", unsupported, input)
                    }
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesSafeSetRemAndExistBatchBranches() {
        val batch = "@echo off\nREM startup setup\nSET DOS4ALL=1\nIF EXIST RUN.EXE GOTO run\n:missing\necho missing\n:run\nRUN.EXE"
        val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val translated = ExoDosProvider.translateConfig(
                    "GAME", config.replace("@RUN", "@call START"), input
                )
                assertTrue(translated.contains("call START"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
            }
        } finally {
            game.delete()
        }
    }

    @Test fun monochromePaletteUsesExplicitCompatibilityNoteAndRejectsUnknownValues() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (palette in listOf("green", "amber", "white", "gray", "grey")) {
                    val source = config.replace("[render]", "[render]\nmonochrome_palette=$palette")
                    val translated = ExoDosProvider.translateConfig("GAME", source, input)
                    assertTrue(translated.contains("render.monochrome_palette=$palette"))
                    assertTrue(source.contains("monochrome_palette=$palette"))
                }
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig(
                        "GAME", config.replace("[render]", "[render]\nmonochrome_palette=blue"), input
                    )
                }
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig(
                        "GAME", config.replace("[render]", "[render]\nmonochrome_pallet=green"), input
                    )
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun vmemsizeAutoRequiresApprovalAndPreservesSourceConfig() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        val source = config.replace("memsize=16", "memsize=16\nvmemsize=auto")
        try {
            ZipFile(game).use { input ->
                var approvals = 0
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", source, input, false) {
                        approvals++
                        false
                    }
                }
                assertEquals(1, approvals)
                val translated = ExoDosProvider.translateConfig("GAME", source, input, false) {
                    approvals++
                    true
                }
                assertTrue(translated.contains("# Dos4All: user approved classic video memory instead of dosbox.vmemsize=auto"))
                assertFalse(translated.contains("\nvmemsize="))
                assertTrue(source.contains("\nvmemsize=auto"))
                for (value in listOf("0", "1", "8", "unknown", "-1")) {
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig(
                            "GAME", source.replace("vmemsize=auto", "vmemsize=$value"), input, false
                        ) { throw AssertionError("Approval requested for unsupported $value") }
                    }
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesSupportedMachineAndMemorySettingsAndHandlesDesktopOnlyPreferences() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (machine in listOf("ega", "cga", "tandy", "pcjr", "svga_et4000")) {
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("machine=svga_s3", "machine=$machine")
                            .replace("fullresolution=0x0", "fullresolution=desktop\npriority=higher,higher\nusescancodes=false\ntexture_renderer=auto\nautolock=true")
                            .replace("output=openglnb", "output=opengl")
                            .replace("cycles=5000", "cycles=5000\ncycleup=500\ncycledown=20")
                            .replace("prebuffer=20", "prebuffer=20\nblocksize=2048")
                            .replace("[autoexec]", "[pci]\n[sblaster]\nirq=5\n[dos]\nxms=false\nems=false\numb=false\n[autoexec]\n@echo off\ncls\necho."),
                        input
                    )
                    assertTrue(actual.contains("[dosbox]\nmachine=$machine\nmemsize=16\n"))
                    assertTrue(actual.contains("cycles=5000\ncycleup=500\ncycledown=20\n"))
                    assertTrue(actual.contains("[mixer]\nprebuffer=20\nblocksize=2048\n"))
                    assertTrue(actual.contains("[sblaster]\nirq=5\n"))
                    assertTrue(actual.contains("[dos]\nxms=false\nems=false\numb=false\n"))
                    assertFalse(actual.contains("[sdl]"))
                    assertFalse(actual.contains("[pci]"))
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun rejectsActiveVoodooAndUnsupportedAdditionalPreferencesAndHardwareValues() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (setting in listOf(
                    "[pci]\nvoodoo=opengl", "[sdl]\ntexture_renderer=unknown",
                    "[mixer]\nblocksize=42", "[mixer]\nblocksize=1024", "[mixer]\nblocksize=4096",
                    "[dos]\numb=auto", "[sblaster]\nirq=17",
                    "[sdl]\npriority=higher garbage", "[sdl]\npriority=higher,,higher"
                )) {
                    val minimal = "$setting\n[autoexec]\nmount c .\\eXoDOS\\GAME\nc:\nRUN"
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", minimal, input)
                    }
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun recognizesCommaAndWhitespaceSeparatedDesktopPriorities() {
        val game = zip("GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                for (priority in listOf("higher,higher", "higher higher", "higher, higher")) {
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("fullscreen=false", "fullscreen=false\npriority=$priority"), input
                    )
                    assertFalse(actual.contains("[sdl]"))
                }
            }
        } finally {
            game.delete()
        }
    }

    @Test fun resolvesOnlyUniqueNamedStartupAndHonorsExplicitExtension() {
        val ambiguousLayout = zip("RUN.EXE" to "synthetic", "GAME/RUN.EXE" to "synthetic")
        val explicit = zip("GAME/RUN.EXE" to "synthetic", "GAME/RUN.COM" to "synthetic")
        try {
            ZipFile(ambiguousLayout).use { input ->
                val error = assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", config.replace("@cd GAME\n", ""), input)
                }
                assertTrue(error.message!!.contains("ambiguous"))
            }
            ZipFile(explicit).use { input ->
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig("GAME", config, input)
                }
                for (command in listOf("RUN.EXE", "call RUN.EXE")) {
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("@RUN", "@$command"), input
                    )
                    assertTrue(actual.contains("cd \\GAME\n$command\nexit\n"))
                }
            }
        } finally {
            ambiguousLayout.delete()
            explicit.delete()
        }
    }

    @Test fun batchHelpersFollowNativeComExePrecedenceWithoutChangingStartup() {
        for (files in listOf(
            arrayOf("GAME/BASICA.COM" to "synthetic COM", "GAME/BASICA.EXE" to "synthetic EXE"),
            arrayOf("GAME/BASICA.COM" to "synthetic COM", "GAME/BASICA.BAT" to "unsupported nested batch"),
            arrayOf("GAME/BASICA.EXE" to "synthetic EXE", "GAME/BASICA.BAT" to "unsupported nested batch")
        )) {
            val game = zip("GAME/START.BAT" to "basica HELLOA", *files)
            try {
                ZipFile(game).use { input ->
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("@RUN", "@call START"), input
                    )
                    assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
                    assertEquals("basica HELLOA", input.getInputStream(input.getEntry("GAME/START.BAT"))
                        .reader().readText())
                }
            } finally {
                game.delete()
            }
        }
    }

    @Test fun batchHelpersStillRequireProvidedFilesAndHonorExplicitExtensions() {
        for ((batch, files) in listOf(
            "copy \\..\\SAVE.DAT \\SAVE.DAT\nRUN" to emptyArray(),
            "basica HELLOA" to emptyArray(),
            "basica HELLOA" to arrayOf("GAME/BASICA.BAT" to "another batch"),
            "basica.exe HELLOA" to arrayOf("GAME/BASICA.COM" to "synthetic COM"),
            "basica.bat HELLOA" to arrayOf("GAME/BASICA.COM" to "synthetic COM", "GAME/BASICA.BAT" to "another batch")
        )) {
            val game = zip("GAME/START.BAT" to batch, *files)
            try {
                ZipFile(game).use { input ->
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                    }
                }
            } finally {
                game.delete()
            }
        }
    }

    @Test fun preservesNativeTandySettingInsideItsOriginalBatchBranch() {
        for ((command, value) in listOf(
            "CONFIG" to "on", "CONFIG" to "off", "CONFIG" to "auto", "config.com" to "ON"
        )) {
            val batch = "choice /C:12 /N\nif errorlevel 2 goto tandy\nRUN IBM\ngoto done\n" +
                ":tandy\n$command -set \"tandy=$value\"\nRUN TDY\n:done\nexit"
            val files = if (command.contains('.')) arrayOf("GAME/CONFIG.EXE" to "unselected local EXE")
                else emptyArray()
            val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic", *files)
            try {
                ZipFile(game).use { input ->
                    val actual = ExoDosProvider.translateConfig(
                        "GAME", config.replace("@RUN", "@call START"), input
                    )
                    assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
                    assertFalse(actual.contains("[speaker]"))
                    assertFalse(actual.contains("tandy="))
                    assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
                }
            } finally {
                game.delete()
            }
        }
    }

    @Test fun preservesMiamiViceStyleGeneralMidiConfigCommand() {
        val batch = "CONFIG -set \"mididevice=default\"\nRUN.EXE"
        val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val actual = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesMiamiViceGameBlasterConfigCommand() {
        val batch = "CONFIG -set \"sbtype=gb\"\nRUN.EXE"
        val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val actual = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesMiamiViceSoundBlasterCopyCommand() {
        val batch = "copy \\sb16\\*.* \\\ncopy \\soundblaster\\*.* .\nRUN.EXE"
        val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val actual = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
            }
        } finally {
            game.delete()
        }
    }

    @Test fun permitsHelperOnlyBatchWhenItCallsARealBatch() {
        val batch = "CONFIG -set \"sbtype=gb\"\nCALL START2\nexit"
        val game = zip("GAME/START.BAT" to batch, "GAME/START2.BAT" to "echo Safe")
        try {
            ZipFile(game).use { input ->
                val actual = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
            }
        } finally {
            game.delete()
        }
    }

    @Test fun preservesSafeMiamiViceCallToNamedBatch() {
        val batch = "CALL START2\nRUN.EXE"
        val game = zip("GAME/START.BAT" to batch, "GAME/START2.BAT" to "echo Safe",
            "GAME/RUN.EXE" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val actual = ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/START.BAT")).reader().readText())
            }
        } finally {
            game.delete()
        }
    }

    @Test fun rejectsOtherConfigCommandsLocalShadowingAndSettingOnlyBatches() {
        for ((batch, files) in listOf(
            "CONFIG -set \"cycles=max\"\nRUN" to emptyArray(),
            "CONFIG -set \"tandy=true\"\nRUN" to emptyArray(),
            "CONFIG -set \"tandy=on\" extra\nRUN" to emptyArray(),
            "CONFIG.EXE -set \"tandy=on\"\nRUN" to emptyArray(),
            "CONFIG -writeconf output.conf\nRUN" to emptyArray(),
            "CONFIG -set \"tandy=on\"" to emptyArray(),
            "exit\nRUN" to emptyArray(),
            "exit /b\nRUN" to emptyArray(),
            "CONFIG -set \"tandy=on\"\nRUN" to arrayOf("GAME/CONFIG.EXE" to "local override"),
            "CONFIG.COM -set \"tandy=on\"\nRUN" to arrayOf("GAME/CONFIG.COM" to "local override")
        )) {
            val game = zip("GAME/START.BAT" to batch, "GAME/RUN.EXE" to "synthetic", *files)
            try {
                ZipFile(game).use { input ->
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", config.replace("@RUN", "@call START"), input)
                    }
                }
            } finally {
                game.delete()
            }
        }
    }

    @Test fun validatesCalledBatchWithLiteralArgumentsInResolvedGameDirectory() {
        val game = zip("GAME/START.BAT" to "@echo off\ncls\nRUN DATAFILE",
            "GAME/RUN.EXE" to "synthetic")
        val unsupported = listOf("RUN DATAFILE & del SAVE.DAT", "RUN %DATAFILE%", "RUN ..\\DATAFILE", "MISSING")
            .map { zip("GAME/START.BAT" to it, "GAME/RUN.EXE" to "synthetic") }
        try {
            ZipFile(game).use { input ->
                val startup = config.replace("@cd GAME\n", "").replace("@RUN", "@call START")
                val actual = ExoDosProvider.translateConfig("GAME", startup, input)
                assertTrue(actual.contains("cd \\GAME\ncall START\nexit\n"))
            }
            for (file in unsupported) ZipFile(file).use { input ->
                assertThrows(IOException::class.java) {
                    ExoDosProvider.translateConfig(
                        "GAME", config.replace("@RUN", "@call START.BAT"), input
                    )
                }
            }
        } finally {
            game.delete()
            unsupported.forEach(File::delete)
        }
    }

    @Test fun preservesIceBoxStylePositionalArgumentsSwitchesAndErrorExitBatch() {
        val batch = "@echo off\nIB.COM %1 %2 /Normal_PC /Sound_Blaster /Right_Mouse\n" +
            "if errorlevel 1 goto error_exit\nif errorlevel 0 goto ok_exit\n:error_exit\npause\n:ok_exit\ncd .."
        val startup = config.replace("@RUN", "@call INTRO")
        val game = zip("GAME/INTRO.BAT" to batch, "GAME/IB.COM" to "synthetic")
        try {
            ZipFile(game).use { input ->
                val actual = ExoDosProvider.translateConfig("GAME", startup, input)
                assertTrue(actual.endsWith("cd \\GAME\ncall INTRO\nexit\n"))
                assertEquals(batch, input.getInputStream(input.getEntry("GAME/INTRO.BAT")).reader().readText())
            }
        } finally { game.delete() }
        for (command in listOf("IB.COM %PATH%", "IB.COM %1%2", "IB.COM %*", "IB.COM %0",
            "IB.COM %1 & del SAVE.DAT", "IB.COM %1 > ..\\SAVE.DAT", "IB.COM /Sound_Blaster|other",
            "OTHER.BAT %1", "IB.COM %1 /../OTHER", "pause > ..\\SAVE.DAT")) {
            val unsafe = zip("GAME/INTRO.BAT" to command, "GAME/IB.COM" to "synthetic")
            try {
                ZipFile(unsafe).use { input ->
                    assertThrows(IOException::class.java) {
                        ExoDosProvider.translateConfig("GAME", startup, input)
                    }
                }
            } finally { unsafe.delete() }
        }
    }

    @Test fun rejectsMissingAmbiguousUnsafeAndUnsupportedConfigurations() {
        val ambiguous = zip(
            "eXo/eXoDOS/!dos/GAME/Example (1993).bat" to "",
            "eXo/eXoDOS/!dos/GAME/dosbox.conf" to config,
            "eXo/eXoDOS/!dos/GAME/dosboxC.conf" to config.replace("core=normal", "core=dynamic")
        )
        val game = zip("GAME/RUN.EXE" to "synthetic", "GAME/RUN.COM" to "synthetic")
        val simple = zip("GAME/RUN.EXE" to "synthetic")
        try {
            val missing = assertThrows(IOException::class.java) {
                ExoDosProvider.findConfiguration(ambiguous, "missing")
            }
            assertTrue(ExoDosFailureLog.isUnsupportedConfiguration(missing))
            val preferred = ExoDosProvider.findConfiguration(ambiguous, "Example (1993)")
            assertEquals("GAME", preferred.first)
            assertEquals(config, preferred.second)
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
                val translated = ExoDosProvider.translateConfig(
                    "GAME", startup.replace("call run", "call run.bat"), input
                )
                assertTrue(translated.contains("cd \\GAME\ncall run.bat\nexit"))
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
