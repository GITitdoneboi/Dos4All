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

class Mt32Test {
    @Rule @JvmField val folder = TemporaryFolder()

    @Test fun romSelectionIsBoundedAndFailedReplacementPreservesExistingFiles() {
        val directory = folder.newFolder("roms")
        val store = Mt32RomStore(directory)
        assertEquals("control.rom", store.displayName(Mt32RomStore.Kind.CONTROL))
        File(directory, "control.rom.name").writeText("MT32_CONTROL.ROM")
        assertEquals("MT32_CONTROL.ROM", store.displayName(Mt32RomStore.Kind.CONTROL))
        File(directory, "control.rom").writeBytes(byteArrayOf(1, 2))
        assertNull(store.pair())
        File(directory, "pcm.rom").writeBytes(byteArrayOf(3, 4))
        assertArrayEquals(byteArrayOf(1, 2), store.pair()!!.control.readBytes())
        for (invalid in listOf(byteArrayOf(), byteArrayOf(5, 6), ByteArray(Mt32RomStore.MAX_BYTES.toInt() + 1))) {
            assertThrows(IOException::class.java) {
                store.select(Mt32RomStore.Kind.CONTROL, ByteArrayInputStream(invalid))
            }
            assertArrayEquals(byteArrayOf(1, 2), store.pair()!!.control.readBytes())
            assertFalse(File(directory, "control.rom.partial").exists())
        }
        File(directory, "pcm.rom.name").writeText("MT32_PCM.ROM")
        store.remove(Mt32RomStore.Kind.PCM)
        assertFalse(File(directory, "pcm.rom.name").exists())
        assertNull(store.pair())
    }

    @Test fun romIdentityRejectsWrongTypeAndMismatchedFamiliesWithActionableWarnings() {
        val mt32Pcm = Mt32RomValidation.identify(Mt32RomStore.Kind.PCM, "f6b1eebc4b2d200ec6d3d21d51325d5b48c60252")
        val cm32lPcm = Mt32RomValidation.identify(Mt32RomStore.Kind.PCM, "289cc298ad532b702461bfc738009d9ebe8025ea")
        for (hash in listOf("73683d585cd6948cc19547942ca0e14a0319456d",
            "a439fbb390da38cada95a7cbb1d6ca199cd66ef8", "dc1c5b1b90a4646d00f7daf3679733c7badc7077")) {
            val control = Mt32RomValidation.identify(Mt32RomStore.Kind.CONTROL, hash)
            Mt32RomValidation.requireMatching(control, cm32lPcm)
            val error = assertThrows(IOException::class.java) { Mt32RomValidation.requireMatching(control, mt32Pcm) }
            assertTrue(error.message!!.contains("1024 KiB CM-32L"))
            assertTrue(error.message!!.contains("MT-32 (512 KiB)"))
            assertTrue(error.message!!.contains("Settings > MT-32 ROMs"))
        }
        for (hash in listOf("b083518fffb7f66b03c23b7eb4f868e62dc5a987", "47b52adefedaec475c925e54340e37673c11707c")) {
            val control = Mt32RomValidation.identify(Mt32RomStore.Kind.CONTROL, hash)
            Mt32RomValidation.requireMatching(control, mt32Pcm)
            assertThrows(IOException::class.java) { Mt32RomValidation.requireMatching(control, cm32lPcm) }
        }
        val wrongType = assertThrows(IOException::class.java) {
            Mt32RomValidation.identify(Mt32RomStore.Kind.CONTROL, "f6b1eebc4b2d200ec6d3d21d51325d5b48c60252")
        }
        assertTrue(wrongType.message!!.contains("Wrong ROM type"))
        assertTrue(wrongType.message!!.contains("Choose PCM ROM"))
        assertThrows(IOException::class.java) {
            Mt32RomValidation.identify(Mt32RomStore.Kind.CONTROL, "13f06b38f0d9e0fc050b6503ab777bb938603260")
        }
    }

    @Test fun activeMt32RequiresRomsAndRejectsUnsupportedAudioSettings() {
        val source = "[midi]\nmpu401=intelligent\nmididevice=mt-32\nmt32.romdir=roms\n" +
            "[mt32]\nromdir=roms\n[sblaster]\nsbtype=sb16\n[autoexec]\ngame"
        val missing = assertThrows(IOException::class.java) { Mt32Configuration.apply(source, false) }
        assertTrue(missing.message!!.contains("kernel panic"))
        assertTrue(missing.message!!.contains("Control ROM and PCM ROM"))
        val result = Mt32Configuration.apply(source, true)
        assertTrue(result.contains("mpu401=intelligent\nmididevice=mt32"))
        assertTrue(result.contains("[sblaster]\nsbtype=sb16\n[autoexec]\ngame"))
        assertFalse(result.contains("romdir="))
        assertThrows(IOException::class.java) {
            Mt32Configuration.apply(source.replace("romdir=roms\n[sblaster]", "reverb=off\n[sblaster]"), true)
        }
        assertThrows(IOException::class.java) {
            Mt32Configuration.apply(source.replace("mpu401=intelligent", "midiconfig=custom"), true)
        }
        assertThrows(IOException::class.java) {
            Mt32Configuration.apply(source.replace("mpu401=intelligent", "mt32.reverb=off"), true)
        }
        assertThrows(IOException::class.java) {
            Mt32Configuration.apply(source.replace("mpu401=intelligent", "mididevice=none"), true)
        }
        val ordinary = "[midi]\nmididevice=fluidsynth\n[autoexec]\ngame"
        assertEquals(ordinary, Mt32Configuration.apply(ordinary, false))
    }

    @Test fun selectedRomsAreOnlyInTransientSessionAndDoNotAlterOriginal() {
        val control = folder.newFile("control.rom").apply { writeBytes(byteArrayOf(1)) }
        val pcm = folder.newFile("pcm.rom").apply { writeBytes(byteArrayOf(2)) }
        val pair = Mt32RomStore.Pair(control, pcm)
        val config = "[midi]\nmpu401=uart\nmididevice=mt32\n[autoexec]\ngame.exe"
        val source = File(folder.root, "game.jsdos")
        ZipOutputStream(source.outputStream()).use { zip ->
            for ((path, text) in listOf(".jsdos/dosbox.conf" to config, "game.exe" to "game",
                ".jsdos/controls.json" to "touch")) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        val staging = SessionBundleStaging(folder.newFolder("sessions"))
        assertThrows(IOException::class.java) { staging.stageExisting(source, "session-1.jsdos", null) }
        assertThrows(IOException::class.java) { staging.stageExisting(source, "session-1.jsdos", null, pair) }
        val ordinaryConfig = "[midi]\nmididevice=default\n[autoexec]\ngame.exe"
        val ordinary = staging.stage(source, ordinaryConfig, "ordinary.jsdos", mt32 = pair)
        ZipFile(ordinary).use { zip ->
            assertNotNull(zip.getEntry(Mt32RomStore.Kind.CONTROL.sessionPath))
            assertNotNull(zip.getEntry(Mt32RomStore.Kind.PCM.sessionPath))
            assertEquals(ordinaryConfig, zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText())
        }
        val bank = SoundFontStore.Bank("Synthetic") { ByteArrayInputStream(byteArrayOf(3)) }
        val switchable = staging.stage(source, ordinaryConfig, "switchable.jsdos", bank, mt32 = pair)
        ZipFile(switchable).use { zip ->
            assertNotNull(zip.getEntry(Mt32RomStore.Kind.CONTROL.sessionPath))
            assertNotNull(zip.getEntry(Mt32RomStore.Kind.PCM.sessionPath))
            assertNotNull(zip.getEntry(SoundFontStore.SESSION_PATH))
            val configuration = zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText()
            assertTrue(configuration.contains("mididevice=fluidsynth"))
            assertTrue(configuration.contains("midiconfig=${SoundFontStore.SESSION_PATH}"))
        }
        val fallback = staging.stage(source, SoundFontConfiguration.ADLIB_FALLBACK_NOTICE + "\n" + ordinaryConfig,
            "fallback.jsdos", bank, mt32 = pair)
        ZipFile(fallback).use { zip ->
            assertNull(zip.getEntry(Mt32RomStore.Kind.CONTROL.sessionPath))
            assertNull(zip.getEntry(Mt32RomStore.Kind.PCM.sessionPath))
            assertNull(zip.getEntry(SoundFontStore.SESSION_PATH))
        }
        val staged = File(folder.root, "synthetic-session.jsdos")
        staged.outputStream().use { JsDosBundleWriter.write(source.inputStream(), config, it, preserveConfiguration = true, mt32 = pair) }
        ZipFile(staged).use { zip ->
            assertArrayEquals(byteArrayOf(1), zip.getInputStream(zip.getEntry(Mt32RomStore.Kind.CONTROL.sessionPath)).readBytes())
            assertArrayEquals(byteArrayOf(2), zip.getInputStream(zip.getEntry(Mt32RomStore.Kind.PCM.sessionPath)).readBytes())
            assertEquals(config, zip.getInputStream(zip.getEntry(".jsdos/dosbox.conf")).reader().readText())
            assertNotNull(zip.getEntry(".jsdos/controls.json"))
        }
        assertEquals(config, staging.readConfiguration(source))
        val saved = ByteArrayOutputStream()
        JsDosBundleWriter.write(staged.inputStream(), config, saved, stripSelectedBank = true)
        val installed = File(folder.root, "installed.jsdos").apply { writeBytes(saved.toByteArray()) }
        ZipFile(installed).use { zip ->
            assertNull(zip.getEntry(Mt32RomStore.Kind.CONTROL.sessionPath))
            assertNull(zip.getEntry(Mt32RomStore.Kind.PCM.sessionPath))
            assertNotNull(zip.getEntry(".jsdos/controls.json"))
        }
    }
}
