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
        val store = Mt32RomStore(folder.newFolder("roms"))
        store.select(Mt32RomStore.Kind.CONTROL, ByteArrayInputStream(byteArrayOf(1, 2)))
        assertNull(store.pair())
        store.select(Mt32RomStore.Kind.PCM, ByteArrayInputStream(byteArrayOf(3, 4)))
        assertArrayEquals(byteArrayOf(1, 2), store.pair()!!.control.readBytes())
        for (invalid in listOf(byteArrayOf(), ByteArray(Mt32RomStore.MAX_BYTES.toInt() + 1))) {
            assertThrows(IOException::class.java) {
                store.select(Mt32RomStore.Kind.CONTROL, ByteArrayInputStream(invalid))
            }
            assertArrayEquals(byteArrayOf(1, 2), store.pair()!!.control.readBytes())
        }
        store.remove(Mt32RomStore.Kind.PCM)
        assertNull(store.pair())
    }

    @Test fun activeMt32RequiresRomsAndRejectsUnsupportedAudioSettings() {
        val source = "[midi]\nmpu401=intelligent\nmididevice=mt-32\nmt32.romdir=roms\n" +
            "[mt32]\nromdir=roms\n[sblaster]\nsbtype=sb16\n[autoexec]\ngame"
        assertThrows(IOException::class.java) { Mt32Configuration.apply(source, false) }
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
        val roms = Mt32RomStore(folder.newFolder("selected"))
        roms.select(Mt32RomStore.Kind.CONTROL, ByteArrayInputStream(byteArrayOf(1)))
        roms.select(Mt32RomStore.Kind.PCM, ByteArrayInputStream(byteArrayOf(2)))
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
        val staged = staging.stageExisting(source, "session-1.jsdos", null, roms.pair())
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
