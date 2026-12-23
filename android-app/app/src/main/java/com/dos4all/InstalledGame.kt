package com.dos4all

import android.content.Context
import com.dos4all.providers.ArchiveReleaseResolver
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject

internal data class InstalledGame(
    val id: String,
    val title: String,
    val sourceLabel: String,
    val fileName: String,
    val bytes: Long
)

internal interface InstalledGameCatalog {
    fun all(): List<InstalledGame>
    fun find(id: String): InstalledGame?
    fun add(game: InstalledGame)
    fun remove(id: String)
}

internal class InstalledGameLibrary(
    private val loadSerialized: () -> String,
    private val saveSerialized: (String) -> Unit
) : InstalledGameCatalog {
    constructor(context: Context) : this(
        loadSerialized = {
            context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .getString(KEY_GAMES, "[]") ?: "[]"
        },
        saveSerialized = { serialized ->
            check(
                context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_GAMES, serialized)
                    .commit()
            ) {
                "Could not save the installed game library"
            }
        }
    )

    override fun all(): List<InstalledGame> {
        val json = JSONArray(loadSerialized())
        return (0 until json.length()).map { index ->
            val row = json.getJSONObject(index)
            InstalledGame(
                id = row.getString("id"),
                title = row.getString("title"),
                sourceLabel = row.getString("sourceLabel"),
                fileName = row.getString("fileName"),
                bytes = row.getLong("bytes")
            )
        }
    }

    override fun find(id: String): InstalledGame? = all().firstOrNull { it.id == id }

    override fun add(game: InstalledGame) {
        save(all().filterNot { it.id == game.id } + game)
    }

    override fun remove(id: String) {
        save(all().filterNot { it.id == id })
    }

    private fun save(games: List<InstalledGame>) {
        val json = JSONArray()
        games.forEach { item ->
            json.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("sourceLabel", item.sourceLabel)
                    .put("fileName", item.fileName)
                    .put("bytes", item.bytes)
            )
        }
        saveSerialized(json.toString())
    }

    companion object {
        private const val PREFERENCES_NAME = "dos4all-installed"
        private const val KEY_GAMES = "games"
    }
}

internal class InstalledGameInstaller(
    private val directory: File,
    private val catalog: InstalledGameCatalog
) {
    @Synchronized
    fun prepareForLaunch(game: InstalledGame): InstalledGame {
        if (!isComplete(game)) return game
        val file = File(directory, game.fileName)
        val repair = ZipFile(file).use { zip ->
            val entry = zip.getEntry(JsDosBundleWriter.CONFIG_PATH)
                ?: throw IOException("The installed game is missing its startup configuration.")
            if (entry.size !in 1L..65536L) throw IOException("The installed startup configuration is invalid.")
            val configuration = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val legacy = if (game.id.startsWith("internet-archive:"))
                ArchiveReleaseResolver.repairLegacyStartup(configuration) else null
            if (legacy != null) return@use legacy
            if (Regex("(?im)^\\s*imgmount\\s+[d-z]\\b").containsMatchIn(configuration)) return@use null
            val cue = zip.entries().asSequence().filter { !it.isDirectory && it.name.endsWith(".cue", true) }
                .map { it.name }.sortedBy { it.lowercase() }.firstOrNull() ?: return@use null
            val lines = configuration.replace("\r\n", "\n").replace('\r', '\n').lines()
            val autoexec = lines.indexOfFirst { it.trim().equals("[autoexec]", true) }
            if (autoexec < 0) return@use null
            val mount = lines.indexOfFirst { it.trim().matches(Regex("(?i)^mount\\s+c\\s+\\.?$")) }
            if (mount < 0) return@use null
            val activeDrive = (mount + 1 until lines.size).firstOrNull {
                lines[it].trim().matches(Regex("(?i)^c:\\s*$"))
            } ?: return@use null
            lines.toMutableList().apply { add(activeDrive + 1, "imgmount d \"$cue\" -t cdrom") }.joinToString("\n")
        } ?: return game
        return install(game.id, game.title, game.sourceLabel, file, repair)
    }

    @Synchronized
    fun install(
        id: String,
        title: String,
        sourceLabel: String,
        zip: ByteArray,
        dosboxConf: String,
        stripSelectedBank: Boolean = false
    ): InstalledGame = installInput(id, title, sourceLabel, dosboxConf, stripSelectedBank, { false }) { ByteArrayInputStream(zip) }

    @Synchronized
    fun install(
        id: String,
        title: String,
        sourceLabel: String,
        zip: File,
        dosboxConf: String,
        stripSelectedBank: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): InstalledGame = installInput(id, title, sourceLabel, dosboxConf, stripSelectedBank, isCancelled) { zip.inputStream() }

    private fun installInput(
        id: String,
        title: String,
        sourceLabel: String,
        dosboxConf: String,
        stripSelectedBank: Boolean,
        isCancelled: () -> Boolean,
        source: () -> java.io.InputStream
    ): InstalledGame {
        if (id.isBlank() || id.indexOf('/') >= 0 || id.indexOf('\\') >= 0) {
            throw IOException("The game identity is invalid.")
        }
        if (title.isBlank() || sourceLabel.isBlank()) {
            throw IOException("The installed game is missing its title or source.")
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create installed game storage.")
        }
        val fileName = fileNameFor(id)
        val target = File(directory, fileName)
        val partial = File(directory, "$fileName.partial")
        if (partial.exists() && !partial.delete()) {
            throw IOException("Could not replace an incomplete install.")
        }
        val previous = catalog.find(id)
        try {
            FileOutputStream(partial).use { output ->
                source().use { input ->
                    JsDosBundleWriter.write(input, dosboxConf, output, stripSelectedBank = stripSelectedBank,
                        isCancelled = isCancelled)
                }
                output.fd.sync()
            }
            if (isCancelled()) throw java.io.InterruptedIOException("The operation was cancelled.")
            moveIntoPlace(partial, target)
            val game = InstalledGame(id, title, sourceLabel, fileName, target.length())
            catalog.add(game)
            return game
        } catch (error: Exception) {
            partial.delete()
            if (previous == null) target.delete()
            throw if (error is IOException) error else IOException("Could not install the game.", error)
        }
    }

    @Synchronized
    fun remove(id: String) {
        val game = catalog.find(id) ?: return
        val file = File(directory, game.fileName)
        if (file.exists() && !file.delete()) {
            throw IOException("Could not remove the installed game files.")
        }
        val artwork = artworkFileFor(id)
        if (artwork.exists() && !artwork.delete()) {
            throw IOException("Could not remove the installed game artwork.")
        }
        File(directory, "${game.fileName}.partial").delete()
        catalog.remove(id)
    }

    @Synchronized
    fun readArtwork(game: InstalledGame, now: Long = System.currentTimeMillis()): CachedThumbnail? {
        val file = artworkFileFor(game.id)
        if (!file.isFile) return null
        if (file.length() !in 9L..(MAX_ARTWORK_BYTES.toLong() + 8)) {
            throw IOException("Installed artwork has an invalid size.")
        }
        DataInputStream(file.inputStream().buffered()).use { input ->
            val expiresAt = input.readLong()
            if (expiresAt <= now) return null
            return CachedThumbnail(input.readBytes(), expiresAt)
        }
    }

    @Synchronized
    fun saveArtwork(
        game: InstalledGame,
        bytes: ByteArray,
        expiresAt: Long,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        if (catalog.find(game.id) != game || !isComplete(game)) return false
        if (bytes.isEmpty() || bytes.size > MAX_ARTWORK_BYTES || expiresAt <= now) {
            throw IOException("Installed artwork is invalid or expired.")
        }
        val target = artworkFileFor(game.id)
        val partial = File.createTempFile("installed-art-", ".partial", directory)
        try {
            FileOutputStream(partial).use { output ->
                val data = DataOutputStream(output)
                data.writeLong(expiresAt)
                data.write(bytes)
                data.flush()
                output.fd.sync()
            }
            moveIntoPlace(partial, target)
        } finally {
            Files.deleteIfExists(partial.toPath())
        }
        return true
    }

    private fun artworkFileFor(id: String): File =
        File(directory, fileNameFor(id).removeSuffix(".jsdos") + ".art")

    fun isComplete(game: InstalledGame): Boolean {
        val file = File(directory, game.fileName)
        return file.isFile && file.length() > 0 && file.name == game.fileName
    }

    companion object {
        private const val MAX_ARTWORK_BYTES = 2 * 1024 * 1024
        fun fileNameFor(id: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) } + ".jsdos"
        }
    }
}

internal class SessionBundleStaging(private val directory: File) {
    fun stage(zip: ByteArray, dosboxConf: String, fileName: String, bank: SoundFontStore.Bank? = null): File =
        stageInput(ByteArrayInputStream(zip), dosboxConf, fileName, bank, JsdosBundleValidator.MAX_EXPANDED_BYTES)

    fun stage(zip: File, dosboxConf: String, fileName: String, bank: SoundFontStore.Bank? = null,
              isCancelled: () -> Boolean = { false }, mt32: Mt32RomStore.Pair? = null): File =
        stageZipFile(zip, dosboxConf, fileName, bank, JsdosBundleValidator.MAX_EXPANDED_BYTES, isCancelled, mt32)

    fun readConfiguration(source: File): String =
        ZipFile(source).use { zip ->
            val entries = zip.entries().asSequence().filter {
                !it.isDirectory && it.name == JsDosBundleWriter.CONFIG_PATH
            }.toList()
            if (entries.size != 1 || entries.single().size !in 1L..65536L) {
                throw IOException("The bundle startup configuration is missing or ambiguous.")
            }
            zip.getInputStream(entries.single()).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }

    fun hasEmbeddedSoundFont(source: File, configuration: String): Boolean {
        var section = ""
        var device: String? = null
        var path: String? = null
        var midiSections = 0
        var otherSynthSettings = false
        val keys = mutableSetOf<String>()
        configuration.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("#") || line.startsWith(";")) return@forEach
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                if (section == "midi") midiSections++
            } else if ('=' in line) {
                val key = line.substringBefore('=').trim().lowercase()
                if (section == "fluid" || (section == "midi" && key.startsWith("fluid."))) {
                    otherSynthSettings = true
                }
                if (section == "midi" && key in setOf("mididevice", "midiconfig")) {
                    if (!keys.add(key)) throw IOException("Duplicate MIDI settings cannot be safely used.")
                    val value = line.substringAfter('=').trim()
                    if (key == "mididevice") device = value.lowercase() else path = value
                }
            }
        }
        if (midiSections > 1) throw IOException("Multiple MIDI sections cannot be safely used.")
        if (device != "fluidsynth" || path.isNullOrEmpty() || otherSynthSettings) return false
        val name = requireNotNull(path)
        if (!name.endsWith(".sf2", true) || name.contains('\\') ||
            name.split('/').any { it.isEmpty() || it == "." || it == ".." || ':' in it }) {
            return false
        }
        return ZipFile(source).use { zip ->
            val entries = zip.entries().asSequence().filter { !it.isDirectory && it.name == name }.toList()
            entries.size == 1 && entries.single().size in 1..SoundFontStore.MAX_BYTES
        }
    }

    fun stageExisting(source: File, fileName: String, bank: SoundFontStore.Bank?, mt32: Mt32RomStore.Pair? = null): File {
        val configuration = readConfiguration(source)
        return stageZipFile(source, configuration, fileName, bank, JsdosBundleValidator.MAX_EXPANDED_BYTES, mt32 = mt32)
    }

    private fun stageZipFile(source: File, dosboxConf: String, fileName: String,
                             bank: SoundFontStore.Bank?, maxBytes: Long,
                             isCancelled: () -> Boolean = { false }, mt32: Mt32RomStore.Pair? = null): File {
        if (!fileName.matches(Regex("^[a-z0-9-]{1,64}\\.jsdos$"))) {
            throw IOException("The session bundle name is invalid.")
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create session storage.")
        }
        val target = File(directory, fileName)
        val partial = File(directory, "$fileName.partial")
        val sidecarName = "$fileName.large"
        val sidecarPartial = File(directory, "$sidecarName.partial")
        val sidecarTarget = File(directory, sidecarName)
        val manifestTarget = File(directory, "$fileName.large-files.json")
        val manifestPartial = File(directory, "${manifestTarget.name}.partial")
        partial.delete()
        sidecarPartial.deleteRecursively()
        manifestPartial.delete()

        val requestsMt32 = Mt32Configuration.requests(dosboxConf)
        val selectedBank = bank.takeUnless { requestsMt32 || dosboxConf.startsWith(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE) }
        val selectedMt32 = mt32.takeUnless { dosboxConf.startsWith(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE) }
        val configuration = if (requestsMt32) Mt32Configuration.apply(dosboxConf, selectedMt32 != null)
            else SoundFontConfiguration.apply(dosboxConf, selectedBank != null)

        try {
            if (requestsMt32) selectedMt32?.validate()
            val largeFiles = ZipFile(source).use { zip ->
                FileOutputStream(partial).use { output ->
                    val staged = JsDosBundleWriter.write(zip, configuration, output, sidecarPartial,
                        selectedBank, maxUncompressedBytes = maxBytes,
                        preserveConfiguration = selectedBank != null || selectedMt32 != null,
                        isCancelled = isCancelled, mt32 = selectedMt32)
                    output.fd.sync()
                    staged
                }
            }
            if (isCancelled()) throw java.io.InterruptedIOException("The operation was cancelled.")
            if (largeFiles.isNotEmpty()) {
                if (sidecarTarget.exists() && !sidecarTarget.deleteRecursively()) {
                    throw IOException("Could not replace previous file-backed bundle data.")
                }
                moveIntoPlace(sidecarPartial, sidecarTarget)
                val manifest = JSONArray()
                largeFiles.forEach { large ->
                    manifest.put(JSONObject()
                        .put("path", large.path)
                        .put("url", "./$sidecarName/${large.fileName}")
                        .put("size", large.size))
                }
                FileOutputStream(manifestPartial).use { output ->
                    output.write(manifest.toString().toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
                moveIntoPlace(manifestPartial, manifestTarget)
            } else {
                sidecarPartial.deleteRecursively()
                sidecarTarget.deleteRecursively()
                manifestPartial.delete()
                manifestTarget.delete()
            }
            moveIntoPlace(partial, target)
        } catch (error: Exception) {
            partial.delete()
            sidecarPartial.deleteRecursively()
            manifestPartial.delete()
            throw if (error is IOException) error else IOException("Could not stage the session bundle.", error)
        }

        directory.listFiles()?.forEach { file ->
            if (file != target && file != sidecarTarget && file != manifestTarget && !file.deleteRecursively()) {
                file.deleteOnExit()
            }
        }
        return target
    }

    private fun stageInput(source: java.io.InputStream, dosboxConf: String, fileName: String, bank: SoundFontStore.Bank?, maxBytes: Long,
                           isCancelled: () -> Boolean = { false }, mt32: Mt32RomStore.Pair? = null): File {
        if (!fileName.matches(Regex("^[a-z0-9-]{1,64}\\.jsdos$"))) {
            throw IOException("The session bundle name is invalid.")
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create session storage.")
        }
        val target = File(directory, fileName)
        val partial = File(directory, "$fileName.partial")
        partial.delete()
        val requestsMt32 = Mt32Configuration.requests(dosboxConf)
        val selectedBank = bank.takeUnless { requestsMt32 || dosboxConf.startsWith(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE) }
        val selectedMt32 = mt32.takeUnless { dosboxConf.startsWith(SoundFontConfiguration.ADLIB_FALLBACK_NOTICE) }
        val configuration = if (requestsMt32) Mt32Configuration.apply(dosboxConf, selectedMt32 != null)
            else SoundFontConfiguration.apply(dosboxConf, selectedBank != null)
        try {
            source.use { input ->
                if (requestsMt32) selectedMt32?.validate()
                FileOutputStream(partial).use { output ->
                    JsDosBundleWriter.write(input, configuration, output, selectedBank,
                        maxUncompressedBytes = maxBytes, preserveConfiguration = selectedBank != null || selectedMt32 != null,
                        isCancelled = isCancelled, mt32 = selectedMt32)
                    output.fd.sync()
                }
            }
            if (isCancelled()) throw java.io.InterruptedIOException("The operation was cancelled.")
            moveIntoPlace(partial, target)
        } catch (error: Exception) {
            partial.delete()
            throw if (error is IOException) error else IOException("Could not stage the session bundle.", error)
        }
        directory.listFiles()?.forEach { file ->
            if (file != target && !file.deleteRecursively()) {
                file.deleteOnExit()
            }
        }
        return target
    }
}

internal fun moveIntoPlace(partial: File, target: File) {
    try {
        Files.move(
            partial.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(partial.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
