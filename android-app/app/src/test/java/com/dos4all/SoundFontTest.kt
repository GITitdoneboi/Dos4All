package com.dos4all

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SoundFontTest {
    @Rule @JvmField val folder = TemporaryFolder()

    private fun bank(): ByteArray {
        val lists = listOf("INFO", "sdta", "pdta").joinToString("") { "LIST\u0004\u0000\u0000\u0000$it" }
        val body = ("sfbk$lists").toByteArray(Charsets.ISO_8859_1)
        return "RIFF".toByteArray() + byteArrayOf(body.size.toByte(), 0, 0, 0) + body
    }

    @Test fun selectionIsPerGamePersistentAndInvalidReplacementKeepsPriorBankAndSaves() {
        val directory = folder.newFolder("banks")
        val saves = folder.newFolder("saves")
        val save = File(saves, "save.dat").apply { writeText("save") }
        val store = SoundFontStore(directory)
        store.select("game-a", "My Canvas.sf2", ByteArrayInputStream(bank()))
        assertNull(store.get("game-b"))
        val reopened = SoundFontStore(directory)
        assertEquals("My Canvas.sf2", reopened.get("game-a")!!.name)
        assertArrayEquals(bank(), reopened.get("game-a")!!.open().use { it.readBytes() })
        for (invalid in listOf(byteArrayOf(), bank().dropLast(1).toByteArray(), bank().apply { this[8] = 0 })) {
            assertThrows(IOException::class.java) {
                reopened.select("game-a", "bad.sf2", ByteArrayInputStream(invalid))
            }
            assertEquals("My Canvas.sf2", reopened.get("game-a")!!.name)
        }
        reopened.remove("game-a")
        assertNull(reopened.get("game-a"))
        assertEquals("save", save.readText())
    }

    @Test fun sessionStagesOnlyExplicitBankAndPreservesTouchAndOtherConfiguration() {
        val store = SoundFontStore(folder.newFolder("banks"))
        store.select("game", "Override.sf2", ByteArrayInputStream(bank()))
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((path, text) in listOf(
                "game.exe" to "game", ".jsdos/controls.json" to "touch",
                ".jsdos/dosbox.conf" to "[mixer]\nrate=44100\n[midi]\nmpu401=uart\nmididevice=default\n[autoexec]\ngame.exe"
            )) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        val original = File(folder.root, "game.jsdos").apply { writeBytes(bytes.toByteArray()) }
        val staging = SessionBundleStaging(folder.newFolder("session"))
        val output = staging.stageExisting(original, "session-1.jsdos", store.get("game"))
        ZipFile(output).use { zip ->
            assertArrayEquals(bank(), zip.getInputStream(zip.getEntry(SoundFontStore.SESSION_PATH)).readBytes())
            assertEquals("touch", zip.getInputStream(zip.getEntry(".jsdos/controls.json")).readBytes().toString(Charsets.UTF_8))
            val conf = zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).readBytes().toString(Charsets.UTF_8)
            assertTrue(conf.contains("[mixer]\nrate=44100"))
            assertTrue(conf.contains("mpu401=uart"))
            assertTrue(conf.contains("mididevice=fluidsynth\nmidiconfig=.jsdos/dos4all-selected.sf2"))
            assertTrue(conf.contains("[autoexec]\ngame.exe"))
            assertFalse(conf.contains("mididevice=default"))
        }
        ZipFile(original).use { assertNull(it.getEntry(SoundFontStore.SESSION_PATH)) }
        val saved = ByteArrayOutputStream()
        JsDosBundleWriter.write(output.inputStream(), "[autoexec]\ngame.exe", saved, stripSelectedBank = true)
        val installed = File(folder.root, "installed.jsdos").apply { writeBytes(saved.toByteArray()) }
        ZipFile(installed).use { zip ->
            assertNull(zip.getEntry(SoundFontStore.SESSION_PATH))
            assertNotNull(zip.getEntry(".jsdos/controls.json"))
        }
    }

    @Test fun defaultIsUnchangedAndSourceRequirementsAreNotSilentlySubstituted() {
        val normal = "[midi]\nmididevice=default\n[autoexec]\ngame"
        assertEquals(normal, SoundFontConfiguration.apply(normal, false))
        val required = "[fluid]\nsoundfont=SoundCanvas.sf2\n[midi]\nmididevice=fluidsynth\n[autoexec]\ngame"
        val error = assertThrows(IOException::class.java) { SoundFontConfiguration.apply(required, false) }
        assertTrue(error.message!!.contains("Choose a local SF2"))
        assertTrue(error.message!!.contains("SoundCanvas.sf2"))
        assertFalse(SoundFontConfiguration.apply(required, true).contains("soundfont=SoundCanvas.sf2"))
        for (setting in listOf("[fluid]\ngain=0.8", "[midi]\nfluid.reverb=true")) {
            val unsupported = assertThrows(IOException::class.java) {
                SoundFontConfiguration.apply("$setting\n[autoexec]\ngame", true)
            }
            assertTrue(unsupported.message!!.contains("unsupported"))
        }
        for (selected in listOf(false, true)) {
            assertThrows(IOException::class.java) {
                SoundFontConfiguration.apply("[midi]\nmididevice=mt32\n[autoexec]\ngame", selected)
            }
            for (midi in listOf("mididevice=unknown", "midiconfig=unknown", "mididevice=default\nmididevice=default")) {
                assertThrows(IOException::class.java) {
                    SoundFontConfiguration.apply("[midi]\n$midi\n[autoexec]\ngame", true)
                }
            }
            assertThrows(IOException::class.java) {
                SoundFontConfiguration.apply("[mt32]\nromdir=roms\n[autoexec]\ngame", selected)
            }
            assertThrows(IOException::class.java) {
                SoundFontConfiguration.apply("[midi]\nmt32.romdir=roms\n[autoexec]\ngame", selected)
            }
        }
    }

    @Test fun approvedAdlibFallbackPersistsWithoutReactivatingAPreviouslySelectedBank() {
        val store = SoundFontStore(folder.newFolder("adlib-banks"))
        store.select("game", "Previous.sf2", ByteArrayInputStream(bank()))
        val configuration = SoundFontConfiguration.ADLIB_FALLBACK_NOTICE +
            "\n[midi]\nmididevice=none\nmpu401=none\n[sblaster]\nsbtype=sb16\noplmode=opl2\n[autoexec]\ngame.exe"
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { zip ->
            zip.putNextEntry(ZipEntry("game.exe"))
            zip.write("synthetic".toByteArray())
            zip.closeEntry()
        }
        val stage = SessionBundleStaging(folder.newFolder("adlib-session"))
        val first = stage.stage(archive.toByteArray(), configuration, "session-1.jsdos", store.get("game"))
        val installed = File(folder.root, "adlib-installed.jsdos").apply { writeBytes(first.readBytes()) }
        val relaunched = stage.stageExisting(installed, "session-2.jsdos", store.get("game"))
        ZipFile(relaunched).use { zip ->
            val actual = zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText()
            assertTrue(actual.contains("mididevice=none"))
            assertTrue(actual.contains("oplmode=opl2"))
            assertFalse(actual.contains("mididevice=fluidsynth"))
            assertNull(zip.getEntry(SoundFontStore.SESSION_PATH))
        }
        assertNotNull(store.get("game"))
    }

    @Test fun exodosMidiSoundfontPathIsNotAnMt32DeviceAndIsRemovedOnlyForOverride() {
        val source = "[midi]\nmpu401=intelligent\nfluid.soundfont=.\\mt32\\soundcanvas.sf2\n" +
            "midiconfig=.\\mt32\\soundcanvas.sf2\n[autoexec]\ngame"
        val error = assertThrows(IOException::class.java) { SoundFontConfiguration.apply(source, false) }
        assertTrue(error.message!!.contains(".\\mt32\\soundcanvas.sf2"))
        assertTrue(error.message!!.contains("Choose a local SF2"))
        val staged = SoundFontConfiguration.apply(source, true)
        assertTrue(staged.contains("midiconfig=.jsdos/dos4all-selected.sf2"))
        assertTrue(staged.contains("mpu401=intelligent"))
        assertFalse(staged.contains("fluid.soundfont"))
        assertFalse(staged.contains(".\\mt32\\soundcanvas.sf2"))
    }

    @Test fun defaultBankOnlyAppliesToRequestedMidiAndPerGameBankTakesPriority() {
        val store = SoundFontStore(folder.newFolder("default-banks"))
        store.select(SoundFontStore.DEFAULT_ID, "Default.sf2", ByteArrayInputStream(bank()))
        val midi = "[midi]\nmpu401=uart\nmididevice=default\n[autoexec]\ngame"
        assertEquals("Default.sf2", store.forConfiguration("game", midi)!!.name)
        assertEquals("Default.sf2", store.forConfiguration("game",
            "[midi]\nmididevice=default\n[autoexec]\ngame")!!.name)
        assertEquals("Default.sf2", store.forConfiguration("game",
            "[midi]\nfluid.soundfont=SoundCanvas.sf2\n[autoexec]\ngame")!!.name)
        for (configuration in listOf(
            "[midi]\nmpu401=none\nmididevice=none\n[autoexec]\ngame",
            "[midi]\nmididevice=mt32\n[autoexec]\ngame",
            SoundFontConfiguration.ADLIB_FALLBACK_NOTICE + "\n[midi]\nmpu401=uart"
        )) assertNull(store.forConfiguration("game", configuration))
        assertEquals("Default.sf2", store.forConfiguration("game", "[autoexec]\ngame")!!.name)
        store.select("game", "Game.sf2", ByteArrayInputStream(bank()))
        assertEquals("Game.sf2", store.forConfiguration("game", midi)!!.name)
    }

    @Test fun builtInBankIsUsedForMidiAfterUserAndEmbeddedChoicesWithoutReplacingMt32() {
        val builtin = SoundFontStore.Bank("built-in") { ByteArrayInputStream(bank()) }
        val store = SoundFontStore(folder.newFolder("built-in-banks"), builtin)
        val midi = "[midi]\nmpu401=uart\nmididevice=default\n[autoexec]\ngame"
        assertEquals("built-in", store.forConfiguration("game", midi)!!.name)
        for (configuration in listOf(
            "[midi]\nmpu401=none\nmididevice=none\n[autoexec]\ngame",
            "[midi]\nmpu401=none\n[autoexec]\ngame",
            "[midi]\nmpu401=intelligent\nmididevice=mt32\n[autoexec]\ngame",
            SoundFontConfiguration.ADLIB_FALLBACK_NOTICE + "\n[midi]\nmpu401=uart"
        )) assertNull(store.forConfiguration("game", configuration))
        assertEquals("built-in", store.forConfiguration("game", "[autoexec]\ngame")!!.name)
        store.select(SoundFontStore.DEFAULT_ID, "User default.sf2", ByteArrayInputStream(bank()))
        assertEquals("User default.sf2", store.forConfiguration("game", midi)!!.name)
        store.select("game", "Game bank.sf2", ByteArrayInputStream(bank()))
        assertEquals("Game bank.sf2", store.forConfiguration("game", midi)!!.name)
        assertNull(store.forConfiguration("game", "[midi]\nmididevice=none\n[autoexec]\ngame"))
        assertNull(store.forConfiguration("game", "[midi]\nmididevice=mt32\n[autoexec]\ngame"))
        store.remove("game")
        store.remove(SoundFontStore.DEFAULT_ID)
        assertEquals("built-in", store.forConfiguration("game", midi)!!.name)
    }

    @Test fun builtInBankStagesARequestedMidiGameWithoutChangingTheInstalledBundle() {
        val builtin = SoundFontStore.Bank("built-in") { ByteArrayInputStream(bank()) }
        val store = SoundFontStore(folder.newFolder("built-in-staging-banks"), builtin)
        val config = "[midi]\nmpu401=uart\nmididevice=default\n[autoexec]\ngame.exe"
        val source = File(folder.root, "built-in-source.jsdos")
        ZipOutputStream(source.outputStream()).use { zip ->
            for ((path, bytes) in listOf(".jsdos/dosbox.conf" to config.toByteArray(), "game.exe" to byteArrayOf(1))) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val staging = SessionBundleStaging(folder.newFolder("built-in-session"))
        val staged = staging.stageExisting(source, "session-1.jsdos", store.forConfiguration("game", config))
        ZipFile(staged).use { zip ->
            assertArrayEquals(bank(), zip.getInputStream(zip.getEntry(SoundFontStore.SESSION_PATH)).readBytes())
            val stagedConfig = zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText()
            assertTrue(stagedConfig.contains("mididevice=fluidsynth"))
            assertTrue(stagedConfig.contains("mpu401=uart"))
        }
        assertEquals(config, staging.readConfiguration(source))
        ZipFile(source).use { assertNull(it.getEntry(SoundFontStore.SESSION_PATH)) }
    }

    @Test fun defaultBankStagesMidiWithoutChangingTheInstalledConfiguration() {
        val store = SoundFontStore(folder.newFolder("shared-bank"))
        store.select(SoundFontStore.DEFAULT_ID, "Default.sf2", ByteArrayInputStream(bank()))
        val config = "[midi]\nmpu401=uart\nmididevice=fluidsynth\nmidiconfig=missing.sf2\n" +
            "[sblaster]\nsbtype=sbpro2\n[autoexec]\ngame.exe"
        val source = File(folder.root, "default-source.jsdos")
        ZipOutputStream(source.outputStream()).use { zip ->
            for ((path, bytes) in listOf(
                ".jsdos/dosbox.conf" to config.toByteArray(),
                "game.exe" to "synthetic".toByteArray()
            )) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        val staging = SessionBundleStaging(folder.newFolder("shared-session"))
        assertFalse(staging.hasEmbeddedSoundFont(source, config))
        val staged = staging.stageExisting(source, "session-1.jsdos", store.forConfiguration("game", config))
        ZipFile(staged).use { zip ->
            assertArrayEquals(bank(), zip.getInputStream(zip.getEntry(SoundFontStore.SESSION_PATH)).readBytes())
            val stagedConfig = zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText()
            assertTrue(stagedConfig.contains("mididevice=fluidsynth\nmidiconfig=${SoundFontStore.SESSION_PATH}"))
            assertTrue(stagedConfig.contains("mpu401=uart"))
            assertTrue(stagedConfig.contains("[sblaster]\nsbtype=sbpro2\n[autoexec]\ngame.exe"))
        }
        assertEquals(config, staging.readConfiguration(source))
    }

    @Test fun embeddedSoundFontPreservesOriginalConfigAndRejectsUnsafeOrMissingPaths() {
        val config = "[midi]\nmididevice=fluidsynth\nmidiconfig=.jsdos/original.sf2\n[autoexec]\ngame"
        val source = File(folder.root, "embedded.jsdos")
        ZipOutputStream(source.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(".jsdos/original.sf2"))
            zip.write(bank())
            zip.closeEntry()
        }
        val staging = SessionBundleStaging(folder.newFolder("embedded-session"))
        assertTrue(staging.hasEmbeddedSoundFont(source, config))
        assertEquals(config, SoundFontConfiguration.apply(config, false, true))
        for (path in listOf("../original.sf2", "/original.sf2", ".jsdos\\original.sf2",
            ".jsdos/missing.sf2", ".jsdos/original.sf2:bad")) {
            assertFalse(staging.hasEmbeddedSoundFont(source, config.replace(".jsdos/original.sf2", path)))
        }
        assertThrows(IOException::class.java) {
            staging.hasEmbeddedSoundFont(source, config.replace("mididevice=fluidsynth",
                "mididevice=fluidsynth\nmididevice=none"))
        }
        assertThrows(IOException::class.java) {
            SoundFontConfiguration.apply(config + "\n[mt32]\nromdir=roms", false, true)
        }
    }
}
