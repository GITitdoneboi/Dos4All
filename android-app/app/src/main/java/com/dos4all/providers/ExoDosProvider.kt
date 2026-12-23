package com.dos4all.providers

import com.dos4all.ArchiveReleaseLoader
import com.dos4all.BuildConfig
import com.dos4all.HostedArchiveLoader
import com.dos4all.moveIntoPlace
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import org.json.JSONObject

private val releaseYearSuffix = Regex("(?:\\([^()]*\\))+\\s*$")
private val releaseYearGroup = Regex("\\((19\\d{2}|20\\d{2})\\)")

internal data class ExoDosEntry(
    val title: String,
    val fileName: String,
    val sha1: String,
    val size: Long,
    val unavailable: String? = null
) {
    val year: Int? = releaseYearSuffix.find(title)?.value?.let { suffix ->
        releaseYearGroup.findAll(suffix).map { it.groupValues[1].toInt() }.toList()
            .singleOrNull()
    }

    fun matchesYearRange(minimum: Int?, maximum: Int?): Boolean =
        if (minimum == null && maximum == null) true
        else year?.let { (minimum == null || it >= minimum) && (maximum == null || it <= maximum) } == true

    val id: String = "exodos:" + MessageDigest.getInstance("SHA-256")
        .digest(fileName.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal data class ExoDosIndex(
    val entries: List<ExoDosEntry>, val metadataArchive: ArchiveRelease,
    val artworkArchive: ArchiveRelease? = null
)
internal data class ExoDosPrepared(val bytes: ByteArray, val configuration: String)
internal data class ExoDosPreparedFile(val file: File, val configuration: String)

internal class ExoDosProvider(private val cacheDir: File) {
    val capabilities = ProviderCapabilities(
        search = true, metadata = true, artwork = true, externalPlay = true,
        cleanPlayerLaunch = true, bundleAcquisition = true, offlineLaunch = false,
        bundleCache = true, verifiedReleaseRights = false
    )
    @Volatile private var cachedIndex: ExoDosIndex? = null
    private var cachedIndexTime = 0L
    @Volatile private var cachedArtworkTitles: Map<String, String>? = null
    @Volatile private var cachedArtworkExpiry = 0L
    private var cachedArtworkArchiveSha1: String? = null
    private val artworkLock = Any()
    private var cachedArtworkMembers: Map<String, String>? = null
    private var cachedArtworkMembersExpiry = 0L
    private var cachedArtworkMembersSha1: String? = null

    @Synchronized
    fun index(
        forceRefresh: Boolean = false,
        now: Long = System.currentTimeMillis(),
        fetch: () -> ByteArray = { download("https://archive.org/metadata/exodos-full", MAX_INDEX_BYTES) }
    ): ExoDosIndex {
        fun fresh(timestamp: Long) = now - timestamp in 0 until INDEX_CACHE_MAX_AGE_MS
        if (!forceRefresh && fresh(cachedIndexTime)) cachedIndex?.let { return it }
        val file = File(cacheDir, INDEX_CACHE_FILE)
        if (!forceRefresh && file.isFile && fresh(file.lastModified())) {
            val timestamp = file.lastModified()
            val parsed = try {
                if (file.length() !in 1L..MAX_INDEX_BYTES.toLong()) {
                    throw IOException("The cached file index exceeds the size limit or is empty.")
                }
                decodeIndex(file.readBytes())
            } catch (error: IOException) {
                throw IOException("Could not read the cached eXoDOS file index. Tap Refresh index to download it again.", error)
            }
            cachedIndexTime = timestamp
            cachedIndex = parsed
            return parsed
        }
        val payload = fetch()
        val parsed = decodeIndex(payload)
        if (!cacheDir.isDirectory && !cacheDir.mkdirs()) throw IOException("Could not create the eXoDOS cache directory.")
        val temporary = File.createTempFile("exodos-index-", ".part", cacheDir)
        try {
            temporary.outputStream().use { output ->
                output.write(payload)
                output.fd.sync()
            }
            if (!temporary.setLastModified(now)) throw IOException("Could not timestamp the eXoDOS file index cache.")
            moveIntoPlace(temporary, file)
        } finally {
            Files.deleteIfExists(temporary.toPath())
        }
        cachedIndexTime = now
        cachedIndex = parsed
        return parsed
    }

    private fun decodeIndex(payload: ByteArray): ExoDosIndex {
        if (payload.size !in 1..MAX_INDEX_BYTES) throw IOException("eXoDOS file index exceeds the size limit or is empty.")
        return try {
            parseIndex(payload.toString(Charsets.UTF_8))
        } catch (error: org.json.JSONException) {
            throw IOException("The eXoDOS file index is not valid metadata.", error)
        }
    }

    fun prepare(index: ExoDosIndex, selected: ExoDosEntry, selectedSoundFont: Boolean = false, progress: (Long, Long) -> Unit): ExoDosPrepared {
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
            val translated = ZipFile(temp).use {
                ExoDosConfig.translate(config.first, config.second, it, selectedSoundFont, bestEffort = true)
            }
            return ExoDosPrepared(bytes, ExoDosMouseConfiguration.apply(selected.title, translated))
        } finally {
            if (!temp.delete()) throw IOException("Could not remove temporary eXoDOS archive.")
        }
    }

    fun prepareToFile(
        index: ExoDosIndex,
        selected: ExoDosEntry,
        selectedSoundFont: Boolean = false,
        approveLargeDownload: (HostedArchiveLoader.LargeDownloadWarning) -> Boolean,
        progress: (Long, Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
        selectedMt32: Boolean = false,
        approveBuiltInAudio: () -> Boolean = { false },
        approveMcbCompatibility: () -> Boolean = { false }
    ): ExoDosPreparedFile {
        if (selected !in index.entries) throw IOException("The selected eXoDOS file is not in this index.")
        selected.unavailable?.let { throw IOException(it) }
        val config = findConfiguration(metadataZip(index.metadataArchive), selected.title)
        val configuration = ExoDosConfig.prepareAudio(
            config.second, selectedSoundFont, selectedMt32,
            bestEffort = true, approveBuiltInAudio = approveBuiltInAudio
        )
        val release = ArchiveRelease("exodos-full", selected.fileName, selected.sha1, "", SOURCE_URL,
            selected.size.takeIf { it > 0 })
        val file = ArchiveReleaseLoader(cacheDir).loadToFile(release, approveLargeDownload, progress, isCancelled)
        val translated = ZipFile(file).use {
            ExoDosConfig.translate(
                config.first, configuration, it, selectedSoundFont, selectedMt32,
                approveMcbCompatibility = { true }, bestEffort = true
            )
        }.let {
            if (configuration.startsWith(com.dos4all.SoundFontConfiguration.ADLIB_FALLBACK_NOTICE)) {
                "${com.dos4all.SoundFontConfiguration.ADLIB_FALLBACK_NOTICE}\n$it"
            } else it
        }
        return ExoDosPreparedFile(file, ExoDosMouseConfiguration.apply(selected.title, translated))
    }

    @Volatile private var cachedGameDetails: Map<String, ExoDosArtwork.GameDetails>? = null
    @Volatile private var cachedGameDetailsSha1: String? = null
    private val gameDetailsLock = Any()

    fun fetchDetailsIndex(): Map<String, ExoDosArtwork.GameDetails> = synchronized(gameDetailsLock) {
        val archive = index().artworkArchive ?: return@synchronized emptyMap()
        if (cachedGameDetailsSha1 == archive.sha1) {
            cachedGameDetails?.let { return@synchronized it }
        }
        val file = File(cacheDir, "exodos-game-details-" + archive.sha1 + ".xml")
        if (!file.isFile || file.length() !in 1L..(48L * 1024 * 1024)) {
            val download = fetchArtworkMember(memberUrl(archive, "xml/all/MS-DOS.xml"), 48 * 1024 * 1024)
                ?: throw IOException("The eXoDOS game description catalogue is unavailable.")
            val temporary = File.createTempFile("exodos-game-details-", ".part", cacheDir)
            try {
                temporary.writeBytes(download.bytes)
                moveIntoPlace(temporary, file)
            } finally {
                if (temporary.exists() && !temporary.delete()) {
                    throw IOException("Could not remove temporary eXoDOS descriptions.")
                }
            }
        }
        ExoDosArtwork.details(file.readBytes()).also {
            cachedGameDetails = it
            cachedGameDetailsSha1 = archive.sha1
        }
    }

    fun fetchDetails(entry: ExoDosEntry): ExoDosArtwork.GameDetails? {
        val key = entry.fileName.substringAfterLast('/').removeSuffix(".zip").lowercase()
        return fetchDetailsIndex()[key]
    }

    fun fetchArtwork(id: String): ThumbnailDownload? {
        val index = index()
        val entry = index.entries.singleOrNull { it.id == id } ?: return null
        val archive = index.artworkArchive ?: return null
        val title = artworkTitles(archive)[entry.title.lowercase()] ?: return null
        val member = artworkMembers(archive)[title.lowercase()] ?: return null
        return fetchArtworkMember(memberUrl(archive, member))
    }

    private fun artworkMembers(archive: ArchiveRelease): Map<String, String> = synchronized(artworkLock) {
        val now = System.currentTimeMillis()
        if (cachedArtworkMembersExpiry > now && cachedArtworkMembersSha1 == archive.sha1) {
            cachedArtworkMembers?.let { return@synchronized it }
        }
        val file = File(cacheDir, "exodos-art-members-${archive.sha1}.json")
        val cache = if (file.isFile) try {
            JSONObject(file.readText())
        } catch (error: org.json.JSONException) {
            throw IOException("Could not read cached eXoDOS artwork members.", error)
        } else null
        val cached = cache?.optJSONObject("members")
        if (cache != null && cached != null && cache.optLong("expiresAt") > now) {
            val members = cached.keys().asSequence().associateWith { cached.getString(it) }
            cachedArtworkMembers = members
            cachedArtworkMembersExpiry = cache.getLong("expiresAt")
            cachedArtworkMembersSha1 = archive.sha1
            return@synchronized members
        }
        val listing = fetchArtworkMember(archive.downloadUrl + "/", 16 * 1024 * 1024)
            ?: throw IOException("The eXoDOS artwork member listing is missing.")
        val members = ExoDosArtwork.members(listing.bytes.toString(Charsets.UTF_8))
        if (members.isEmpty()) throw IOException("The eXoDOS artwork listing contains no title screenshots.")
        listing.expiresAt?.takeIf { it > now }?.let { expiresAt ->
            val temporary = File.createTempFile("exodos-art-members-", ".part", cacheDir)
            try {
                temporary.writeText(JSONObject().put("expiresAt", expiresAt)
                    .put("members", JSONObject(members)).toString())
                moveIntoPlace(temporary, file)
            } finally {
                if (temporary.exists() && !temporary.delete()) throw IOException("Could not remove temporary artwork listing.")
            }
            cachedArtworkMembers = members
            cachedArtworkMembersExpiry = expiresAt
            cachedArtworkMembersSha1 = archive.sha1
        }
        members
    }

    private fun artworkTitles(archive: ArchiveRelease): Map<String, String> = synchronized(artworkLock) {
        val now = System.currentTimeMillis()
        if (cachedArtworkExpiry > now && cachedArtworkArchiveSha1 == archive.sha1) {
            cachedArtworkTitles?.let { return@synchronized it }
        }
        val file = File(cacheDir, "exodos-art-titles-${archive.sha1}.json")
        val cache = if (file.isFile) try {
            JSONObject(file.readText())
        } catch (error: org.json.JSONException) {
            throw IOException("Could not read cached eXoDOS artwork metadata.", error)
        } else null
        val cachedTitles = cache?.optJSONObject("titles")
        if (cache != null && cachedTitles != null && cache.optLong("expiresAt") > now) {
            val titles = cachedTitles.keys().asSequence().associateWith { cachedTitles.getString(it) }
            cachedArtworkExpiry = cache.getLong("expiresAt")
            cachedArtworkArchiveSha1 = archive.sha1
            cachedArtworkTitles = titles
            return@synchronized titles
        }
        val download = fetchArtworkMember(
            memberUrl(archive, "xml/all/MS-DOS.xml"), 48 * 1024 * 1024
        ) ?: throw IOException("The eXoDOS artwork metadata is missing.")
        val titles = ExoDosArtwork.titles(download.bytes)
        if (download.expiresAt == null && file.exists() && !file.delete()) {
            throw IOException("Could not remove expired artwork metadata.")
        }
        download.expiresAt?.takeIf { it > now }?.let { expiresAt ->
            val data = JSONObject().put("expiresAt", expiresAt).put("titles", JSONObject(titles))
            val temporary = File.createTempFile("exodos-art-", ".part", cacheDir)
            try {
                temporary.writeText(data.toString())
                if (file.exists() && !file.delete()) throw IOException("Could not replace artwork metadata.")
                if (!temporary.renameTo(file)) throw IOException("Could not save eXoDOS artwork metadata.")
            } finally {
                if (temporary.exists() && !temporary.delete()) throw IOException("Could not remove temporary artwork metadata.")
            }
            cachedArtworkExpiry = expiresAt
            cachedArtworkArchiveSha1 = archive.sha1
            cachedArtworkTitles = titles
        }
        titles
    }

    private fun memberUrl(archive: ArchiveRelease, member: String): String =
        archive.downloadUrl + "/" + URLEncoder.encode(member, "UTF-8").replace("+", "%20")

    private fun fetchArtworkMember(url: String, limit: Int = 2 * 1024 * 1024): ThumbnailDownload? {
        var current = URL(url)
        var redirects = 0
        while (true) {
            if (!ArchiveReleaseLoader.isArchiveUrl(current)) throw IOException("Invalid Archive artwork URL.")
            val connection = (current.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
            }
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    if (++redirects > 5) throw IOException("Too many Archive artwork redirects.")
                    current = URL(current, connection.getHeaderField("Location")
                        ?: throw IOException("Archive artwork redirect has no destination."))
                    continue
                }
                if (status == 404) return null
                if (status !in 200..299) throw IOException("Internet Archive artwork returned HTTP $status.")
                val now = System.currentTimeMillis()
                val cacheControl = connection.getHeaderField("Cache-Control")
                val pragma = connection.getHeaderField("Pragma")
                val lifetime = ClassicDosGamesCatalog.thumbnailCacheLifetime(
                    cacheControl, pragma, connection.getHeaderField("Age"),
                    connection.getHeaderFieldDate("Expires", -1), connection.getHeaderFieldDate("Date", now), now
                ) ?: if (cacheControl == null && pragma == null &&
                    connection.getHeaderField("Expires") == null) 24L * 60 * 60 * 1000 else null
                if (connection.contentLengthLong > limit) throw IOException("Artwork exceeds the size limit.")
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count > limit - output.size()) throw IOException("Artwork exceeds the size limit.")
                        output.write(buffer, 0, count)
                    }
                }
                return ThumbnailDownload(output.toByteArray(), lifetime?.let { now + it })
            } finally {
                connection.disconnect()
            }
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
        internal const val INDEX_CACHE_FILE = "exodos-file-index-v1.json"
        internal const val INDEX_CACHE_MAX_AGE_MS = 24L * 60 * 60 * 1000
        private const val MAX_INDEX_BYTES = 16 * 1024 * 1024
        private const val PREFIX = "eXoDOS/eXo/eXoDOS/"
        private const val CONFIG = "eXoDOS/Content/!DOSmetadata.zip"
        private const val ARTWORK = "eXoDOS/Content/XODOSMetadata.zip"
        private const val META_PREFIX = "eXo/eXoDOS/!dos/"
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
            var artwork: ArchiveRelease? = null
            var artworkSeen = false
            val entries = mutableListOf<ExoDosEntry>()
            val names = mutableSetOf<String>()
            for (i in 0 until files.length()) {
                val file = files.optJSONObject(i) ?: continue
                val name = file.optString("name")
                val sizeText = file.optString("size").trim()
                val parsedSize = sizeText.toLongOrNull()
                val invalidSize = sizeText.isNotEmpty() && (parsedSize == null || parsedSize < 0)
                val size = parsedSize ?: -1
                val sha1 = file.optString("sha1").lowercase()
                val restricted = file.flag("private") || file.flag("restricted")
                if (name == ARTWORK) {
                    if (artworkSeen) throw IOException("Duplicate eXoDOS artwork archive.")
                    artworkSeen = true
                    if (!restricted && size > 0 && hashPattern.matches(sha1)) {
                        artwork = ArchiveRelease("exodos-full", name, sha1, "", SOURCE_URL, size)
                    }
                    continue
                }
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
                    invalidSize -> "The game archive size is invalid."
                    size == 0L -> "The game archive is empty."
                    !hashPattern.matches(sha1) -> "The game archive checksum is missing."
                    else -> null
                }
                entries += ExoDosEntry(base.dropLast(4), name, sha1, size, reason)
            }
            if (entries.isEmpty()) throw IOException("No eXoDOS game archives were found.")
            return ExoDosIndex(entries.sortedBy { it.title.lowercase() },
                config ?: throw IOException("The eXoDOS configuration archive is missing."), artwork)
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
                val entry = variants.firstOrNull { it.name.equals("${prefix}dosbox.conf", ignoreCase = true) }
                    ?: variants.sortedBy { it.name.lowercase() }.firstOrNull()
                if (entry == null) {
                    return directory to """
                        [cpu]
                        core=auto
                        cycles=auto
                        [autoexec]
                        mount c .\eXoDOS\$directory
                        c:
                        cd $directory
                    """.trimIndent()
                }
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
            null -> false
            else -> false
        }

        private fun sha1(bytes: ByteArray): String = MessageDigest.getInstance("SHA-1")
            .digest(bytes).joinToString("") { "%02x".format(it) }

        fun translateConfig(
            directory: String, configuration: String, zip: ZipFile, selectedSoundFont: Boolean = false,
            approveMcbCompatibility: () -> Boolean
        ): String = ExoDosConfig.translate(
            directory, configuration, zip, selectedSoundFont, false, approveMcbCompatibility
        )

        fun translateConfig(
            directory: String, configuration: String, zip: ZipFile, selectedSoundFont: Boolean = false,
            selectedMt32: Boolean = false,
            approveMcbCompatibility: () -> Boolean = { false }
        ): String {
            return ExoDosConfig.translate(
                directory, configuration, zip, selectedSoundFont, selectedMt32, approveMcbCompatibility
            )
        }
    }
}
