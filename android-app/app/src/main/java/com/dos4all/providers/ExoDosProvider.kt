package com.dos4all.providers

import com.dos4all.ArchiveReleaseLoader
import com.dos4all.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.json.JSONObject

internal data class ExoDosEntry(
    val title: String,
    val fileName: String,
    val sha1: String,
    val size: Long,
    val unavailable: String? = null
) {
    val id: String get() = "exodos:" + MessageDigest.getInstance("SHA-256")
        .digest(fileName.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal data class ExoDosIndex(val entries: List<ExoDosEntry>, val metadataArchive: ArchiveRelease)
internal data class ExoDosPrepared(val bytes: ByteArray, val configuration: String)

internal class ExoDosProvider(private val cacheDir: File) {
    val capabilities = ProviderCapabilities(
        search = true, metadata = true, artwork = false, externalPlay = true,
        cleanPlayerLaunch = true, bundleAcquisition = true, offlineLaunch = false,
        bundleCache = true, verifiedReleaseRights = false
    )
    @Volatile private var cachedIndex: ExoDosIndex? = null

    @Synchronized
    fun index(): ExoDosIndex {
        cachedIndex?.let { return it }
        val payload = download("https://archive.org/metadata/exodos-full", 16 * 1024 * 1024)
        return parseIndex(payload.toString(Charsets.UTF_8)).also { cachedIndex = it }
    }

    fun prepare(index: ExoDosIndex, selected: ExoDosEntry, progress: (Long, Long) -> Unit): ExoDosPrepared {
        if (selected !in index.entries) throw IOException("The selected eXoDOS file is not in this index.")
        selected.unavailable?.let { throw IOException(it) }
        val configArchive = metadataZip(index.metadataArchive)
        val config = findConfiguration(configArchive, selected.title)
        val release = ArchiveRelease("exodos-full", selected.fileName, selected.sha1, "",
            SOURCE_URL, selected.size)
        val bytes = ArchiveReleaseLoader(cacheDir).load(release, progress)
        val temp = File.createTempFile("exodos-selected-", ".zip", cacheDir)
        try {
            temp.writeBytes(bytes)
            val translated = ZipFile(temp).use { translateConfig(config.first, config.second, it) }
            return ExoDosPrepared(bytes, translated)
        } finally {
            if (!temp.delete()) throw IOException("Could not remove temporary eXoDOS archive.")
        }
    }

    @Synchronized
    private fun metadataZip(release: ArchiveRelease): File {
        val file = File(cacheDir, "exodos-metadata-${release.sha1}.zip")
        if (file.isFile && file.length() == release.sizeBytes && sha1(file.readBytes()) == release.sha1) {
            return file
        }
        val bytes = download(release.downloadUrl, 32 * 1024 * 1024)
        if (bytes.size.toLong() != release.sizeBytes || sha1(bytes) != release.sha1) {
            throw IOException("eXoDOS configuration archive does not match the Archive checksum.")
        }
        val temporary = File.createTempFile("exodos-metadata-", ".part", cacheDir)
        try {
            temporary.writeBytes(bytes)
            if (file.exists() && !file.delete()) throw IOException("Could not replace the eXoDOS metadata cache.")
            if (!temporary.renameTo(file)) throw IOException("Could not save eXoDOS metadata.")
        } finally {
            if (temporary.exists() && !temporary.delete()) throw IOException("Could not remove temporary metadata.")
        }
        return file
    }

    private fun download(url: String, limit: Int): ByteArray {
        var current = URL(url)
        var redirects = 0
        while (true) {
            if (!ArchiveReleaseLoader.isArchiveUrl(current)) throw IOException("Invalid Archive download URL.")
            val connection = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
            }
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    if (++redirects > 5) throw IOException("Too many Archive redirects.")
                    current = URL(current, connection.getHeaderField("Location")
                        ?: throw IOException("Archive redirect has no destination."))
                    continue
                }
                if (status !in 200..299) throw IOException("Internet Archive returned HTTP $status.")
                if (connection.contentLengthLong > limit) throw IOException("eXoDOS metadata exceeds the size limit.")
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > limit - output.size()) throw IOException("eXoDOS metadata exceeds the size limit.")
                        output.write(buffer, 0, count)
                    }
                }
                return output.toByteArray()
            } finally {
                connection.disconnect()
            }
        }
    }

    companion object {
        const val SOURCE_URL = "https://archive.org/details/exodos-full"
        private const val PREFIX = "eXoDOS/eXo/eXoDOS/"
        private const val CONFIG = "eXoDOS/Content/!DOSmetadata.zip"
        private const val META_PREFIX = "eXo/eXoDOS/!dos/"
        private const val MAX_GAME_BYTES = 64L * 1024 * 1024
        private val hashPattern = Regex("^[0-9a-fA-F]{40}$")

        fun parseIndex(payload: String): ExoDosIndex {
            val root = JSONObject(payload)
            if (root.flag("is_dark") || root.flag("nodownload") || root.flag("is_restricted")) {
                throw IOException("The eXoDOS item is restricted or unavailable.")
            }
            val meta = root.optJSONObject("metadata") ?: throw IOException("eXoDOS item metadata is missing.")
            if (meta.optString("identifier") != "exodos-full" || meta.flag("access-restricted-item")) {
                throw IOException("The eXoDOS item is restricted or its identity does not match.")
            }
            val files = root.optJSONArray("files") ?: throw IOException("eXoDOS file index is missing.")
            var config: ArchiveRelease? = null
            val entries = mutableListOf<ExoDosEntry>()
            val names = mutableSetOf<String>()
            for (i in 0 until files.length()) {
                val file = files.optJSONObject(i) ?: continue
                val name = file.optString("name")
                val size = file.optString("size").toLongOrNull() ?: -1
                val sha1 = file.optString("sha1").lowercase()
                val restricted = file.flag("private") || file.flag("restricted")
                if (name == CONFIG) {
                    if (config != null) throw IOException("Duplicate eXoDOS configuration archive.")
                    if (restricted || size !in 1..(32L * 1024 * 1024) || !hashPattern.matches(sha1)) {
                        throw IOException("The eXoDOS configuration archive is restricted, missing a checksum, or too large.")
                    }
                    config = ArchiveRelease("exodos-full", name, sha1, "", SOURCE_URL, size)
                    continue
                }
                if (!name.startsWith(PREFIX) || !name.endsWith(".zip", ignoreCase = true)) continue
                val base = name.removePrefix(PREFIX)
                if ('/' in base || '\\' in base || base.length <= 4) continue
                if (!names.add(name.lowercase())) throw IOException("Duplicate eXoDOS game archive identity.")
                val reason = when {
                    restricted -> "This game archive is restricted."
                    size <= 0 -> "The game archive size is missing."
                    size > MAX_GAME_BYTES -> "The game archive exceeds the 64 MiB limit."
                    !hashPattern.matches(sha1) -> "The game archive checksum is missing."
                    else -> null
                }
                entries += ExoDosEntry(base.dropLast(4), name, sha1, size, reason)
            }
            if (entries.isEmpty()) throw IOException("No eXoDOS game archives were found.")
            return ExoDosIndex(entries.sortedBy { it.title.lowercase() },
                config ?: throw IOException("The eXoDOS configuration archive is missing."))
        }

        fun findConfiguration(file: File, title: String): Pair<String, String> {
            ZipFile(file).use { zip ->
                val matching = zip.entries().asSequence().filter { entry ->
                    val name = entry.name
                    if (entry.isDirectory || !name.startsWith(META_PREFIX)) return@filter false
                    val relative = name.removePrefix(META_PREFIX).split('/')
                    relative.size == 2 && relative[1] == "$title.bat" &&
                        relative[0].matches(Regex("[A-Za-z0-9_+\\$~-]{1,8}"))
                }.toList()
                if (matching.size != 1) throw IOException("Game configuration is missing or ambiguous.")
                val directory = matching.single().name.removePrefix(META_PREFIX).substringBefore('/')
                val prefix = "$META_PREFIX$directory/"
                val variants = zip.entries().asSequence().filter {
                    it.name.startsWith(prefix) && '/' !in it.name.removePrefix(prefix) &&
                        it.name.substringAfterLast('/').startsWith("dosbox", ignoreCase = true) &&
                        it.name.endsWith(".conf", ignoreCase = true)
                }.toList()
                if (variants.size != 1 || variants.single().name != "${prefix}dosbox.conf") {
                    throw IOException("This game has missing or multiple DOSBox configurations.")
                }
                val entry = variants.single()
                if (entry.size !in 1..65536) throw IOException("Game configuration size is invalid.")
                val data = zip.getInputStream(entry).use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > 65536 - output.size()) throw IOException("Game configuration exceeds the size limit.")
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                if (data.size.toLong() != entry.size) throw IOException("Game configuration size does not match its ZIP entry.")
                val text = data.toString(Charsets.ISO_8859_1)
                return directory to text
            }
        }

        private fun JSONObject.flag(key: String): Boolean = when (val value = opt(key)) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value == "1" || value.equals("true", true)
            else -> false
        }

        private fun sha1(bytes: ByteArray): String = MessageDigest.getInstance("SHA-1")
            .digest(bytes).joinToString("") { "%02x".format(it) }

        fun translateConfig(directory: String, configuration: String, zip: ZipFile): String {
            return ExoDosConfig.translate(directory, configuration, zip)
        }
    }
}
