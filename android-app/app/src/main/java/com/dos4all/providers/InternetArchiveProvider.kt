package com.dos4all.providers

import com.dos4all.BuildConfig
import com.dos4all.ArchiveReleaseLoader
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class InternetArchiveProvider(
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    }
) : CatalogProvider {
    override val id = "internet-archive"
    override val displayName = "Internet Archive"
    override val capabilities = ProviderCapabilities(
        search = true,
        metadata = true,
        artwork = true,
        externalPlay = true,
        cleanPlayerLaunch = true,
        bundleAcquisition = true,
        offlineLaunch = false,
        bundleCache = true,
        verifiedReleaseRights = false
    )

    override fun search(query: String, page: Int, pageSize: Int, year: Int?): CatalogPage {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) throw IllegalArgumentException("Enter a game title to search")
        if (normalizedQuery.length > MAX_QUERY_LENGTH) {
            throw IllegalArgumentException("Search text must be $MAX_QUERY_LENGTH characters or fewer")
        }
        return request(
            normalizedQuery, page, pageSize, year,
            hostedOnly = false, collection = null, sort = ArchiveSort.DOWNLOADS
        )
    }

    fun browseHosted(page: Int, pageSize: Int): CatalogPage =
        request(
            "", page, pageSize, year = null,
            hostedOnly = true, collection = null, sort = ArchiveSort.DOWNLOADS
        )

    fun browseCollection(
        collection: String?,
        query: String,
        page: Int,
        pageSize: Int,
        year: Int?,
        sort: ArchiveSort = ArchiveSort.DOWNLOADS,
        maximumYear: Int? = null,
        randomSeed: Long = 0,
        randomTotal: Int? = null
    ): CatalogPage {
        if (collection != null) {
            require(IDENTIFIER_PATTERN.matches(collection)) { "Invalid Internet Archive collection identifier" }
        }
        val normalized = query.trim()
        require(normalized.length <= MAX_QUERY_LENGTH) { "Search text must be $MAX_QUERY_LENGTH characters or fewer" }
        require(page >= 1) { "Page must be at least 1" }
        require(pageSize in 1..MAX_PAGE_SIZE) { "Page size must be between 1 and $MAX_PAGE_SIZE" }
        require(randomTotal == null || randomTotal >= 0) { "Result count must not be negative" }
        if (sort != ArchiveSort.RANDOM) {
            return request(normalized, page, pageSize, year, hostedOnly = false, collection = collection, sort = sort,
                maximumYear = maximumYear)
        }
        val initial = if (randomTotal == null) {
            request(normalized, 1, pageSize, year, false, collection, sort, maximumYear)
        } else null
        val total = randomTotal ?: initial!!.totalResults
        val pages = maxOf(1, ((total.toLong() + pageSize - 1) / pageSize).toInt())
        require(page in 1..pages) { "Page is outside the result set" }
        val fullPages = total / pageSize
        val sourcePage = if (page > fullPages) page else randomPage(page, fullPages, randomSeed)
        val result = if (sourcePage == 1 && initial != null) initial else
            request(normalized, sourcePage, pageSize, year, false, collection, sort, maximumYear)
        if (result.totalResults != total) {
            throw IOException("The Archive catalogue changed during browsing. Start the search again.")
        }
        val entries = result.entries.toMutableList()
        java.util.Collections.shuffle(entries, java.util.Random(randomSeed xor sourcePage.toLong()))
        return result.copy(page = page, entries = entries)
    }

    private fun randomPage(page: Int, pages: Int, seed: Long): Int {
        if (pages == 1) return 1
        val random = java.util.Random(seed)
        var multiplier = random.nextInt(pages - 1) + 1
        fun gcd(a: Int, b: Int): Int {
            var x = a
            var y = b
            while (y != 0) {
                val remainder = x % y
                x = y
                y = remainder
            }
            return x
        }
        while (gcd(multiplier, pages) != 1) multiplier = multiplier % (pages - 1) + 1
        val offset = random.nextInt(pages)
        return ((multiplier.toLong() * (page - 1) + offset) % pages).toInt() + 1
    }

    fun collectionScope(input: String): String? {
        val value = input.trim()
        if (value.isEmpty() || value.equals("all", ignoreCase = true) ||
            value.equals("all collections", ignoreCase = true)
        ) {
            return null
        }
        return collectionIdentifier(value)
    }

    fun collectionIdentifier(input: String): String {
        val value = input.trim()
        if (IDENTIFIER_PATTERN.matches(value)) return value
        val uri = try { URI(value) } catch (_: java.net.URISyntaxException) { null }
        require(uri != null && uri.scheme == "https" && uri.host == "archive.org" &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
            uri.query == null && uri.fragment == null) { "Enter a collection identifier or an archive.org/details/ URL" }
        val segments = uri.path.trim('/').split('/')
        require(segments.size == 2 && segments[0] == "details" && IDENTIFIER_PATTERN.matches(segments[1])) {
            "Enter a collection identifier or an archive.org/details/ URL"
        }
        return segments[1]
    }

    fun inspect(identifier: String): ArchiveCompatibility {
        require(IDENTIFIER_PATTERN.matches(identifier)) { "Invalid Internet Archive identifier" }
        return ArchiveReleaseResolver.resolve(identifier, metadata(identifier), ::metadata)
    }

    private fun metadata(identifier: String): String {
        require(IDENTIFIER_PATTERN.matches(identifier)) { "Invalid Internet Archive identifier" }
        val connection = connectionFactory(URL("https://archive.org/metadata/${encodePathSegment(identifier)}")).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("Internet Archive metadata returned HTTP ${connection.responseCode}")
            }
            return connection.inputStream.use(::readBoundedResponse)
        } finally {
            connection.disconnect()
        }
    }

    fun fetchScreenshot(identifier: String): ThumbnailDownload? {
        val json = try { JSONObject(metadata(identifier)) } catch (e: JSONException) {
            throw IOException("Internet Archive returned invalid metadata JSON", e)
        }
        if (json.flag("is_dark") || json.flag("nodownload") || json.flag("is_restricted")) return null
        val metadata = json.optJSONObject("metadata")
        if (metadata != null && (metadata.flag("access-restricted-item") || metadata.flag("noindex"))) return null
        val files = json.optJSONArray("files") ?: return null
        val names = (0 until files.length()).mapNotNull { index ->
            val file = files.optJSONObject(index) ?: return@mapNotNull null
            val name = file.optString("name")
            if (file.flag("private") || file.flag("restricted") ||
                !SCREENSHOT_PATTERN.matches(name)) null else name
        }
        val name = names.sortedWith(compareBy<String>(
            { if (it.contains("coverscreenshot", ignoreCase = true)) 0 else 1 },
            { if (it.contains("_thumb.", ignoreCase = true)) 0 else 1 },
            { it.lowercase() }
        )).firstOrNull() ?: return null
        var current = URL("https://archive.org/download/${encodePathSegment(identifier)}/${encodePathSegment(name)}")
        var redirects = 0
        while (true) {
            val connection = connectionFactory(current).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
            }
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    if (++redirects > 5) throw IOException("Too many artwork redirects")
                    val location = connection.getHeaderField("Location") ?: throw IOException("Artwork redirect has no destination")
                    current = URL(current, location)
                    if (!ArchiveReleaseLoader.isArchiveUrl(current)) throw IOException("Artwork redirect is not allowed")
                    continue
                }
                if (status !in 200..299) throw IOException("Internet Archive artwork returned HTTP $status")
                val now = System.currentTimeMillis()
                val cacheControl = connection.getHeaderField("Cache-Control")
                val pragma = connection.getHeaderField("Pragma")
                val lifetime = ClassicDosGamesCatalog.thumbnailCacheLifetime(
                    cacheControl, pragma,
                    connection.getHeaderField("Age"), connection.getHeaderFieldDate("Expires", -1),
                    connection.getHeaderFieldDate("Date", now), now
                ) ?: if (cacheControl == null && pragma == null &&
                    connection.getHeaderField("Expires") == null) 24L * 60 * 60 * 1000 else null
                val output = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read > MAX_ART_BYTES - output.size()) throw IOException("Archive artwork is too large")
                        output.write(buffer, 0, read)
                    }
                }
                return ThumbnailDownload(output.toByteArray(), lifetime?.let { now + it })
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun request(
        query: String,
        page: Int,
        pageSize: Int,
        year: Int?,
        hostedOnly: Boolean,
        collection: String?,
        sort: ArchiveSort,
        maximumYear: Int? = null
    ): CatalogPage {
        require(page >= 1) { "Page must be at least 1" }
        require(pageSize in 1..MAX_PAGE_SIZE) { "Page size must be between 1 and $MAX_PAGE_SIZE" }
        require(year == null || year in 1..MAX_YEAR) { "Year must be between 1 and $MAX_YEAR" }
        require(maximumYear == null || maximumYear in 1..MAX_YEAR) { "Year must be between 1 and $MAX_YEAR" }
        require(year == null || maximumYear == null || year <= maximumYear) { "Minimum year must not exceed maximum year" }

        val url = searchUrl(query, page, pageSize, year, hostedOnly, collection, sort, maximumYear)
        val connection = connectionFactory(url).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Dos4All/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("Internet Archive search returned HTTP ${connection.responseCode}")
            }
            val payload = connection.inputStream.use(::readBoundedResponse)
            return parseSearchResponse(query, page, pageSize, year, payload)
        } finally {
            connection.disconnect()
        }
    }

    private fun searchUrl(
        query: String,
        page: Int,
        pageSize: Int,
        year: Int?,
        hostedOnly: Boolean,
        collection: String?,
        sort: ArchiveSort,
        maximumYear: Int?
    ): URL {
        val escapedQuery = query.replace("\\", "\\\\").replace("\"", "\\\"")
        val yearClause = if (maximumYear != null) {
            " AND year:[${year ?: "*"} TO $maximumYear]"
        } else year?.let { " AND year:$it" }.orEmpty()
        val titleClause = if (query.isEmpty()) "" else " AND title:\"$escapedQuery\""
        val hostedClause = if (hostedOnly) " AND emulator:dosbox" else ""
        val scope = collection?.let { "collection:$it AND " }.orEmpty()
        val criteria = "${scope}mediatype:software$titleClause$yearClause$hostedClause AND NOT (" +
            ACCESS_FLAGS.flatMap { field -> listOf("$field:true", "$field:1") }.joinToString(" OR ") + ")"
        val parameters = mutableListOf(
            "q=${encode(criteria)}",
            "rows=$pageSize",
            "page=$page",
            "output=json",
            "sort%5B%5D=${encode(sort.parameter)}"
        )
        if (sort != ArchiveSort.RANDOM) parameters += "sort%5B%5D=${encode("identifier asc")}"
        SEARCH_FIELDS.forEach { field -> parameters += "fl%5B%5D=${encode(field)}" }
        return URL("$SEARCH_ENDPOINT?${parameters.joinToString("&")}")
    }

    private fun parseSearchResponse(
        query: String,
        page: Int,
        pageSize: Int,
        year: Int?,
        payload: String
    ): CatalogPage {
        val response = try {
            JSONObject(payload).optJSONObject("response")
        } catch (e: JSONException) {
            throw IOException("Internet Archive returned invalid search JSON", e)
        } ?: throw IOException("Internet Archive response is missing search results")
        val docs = response.optJSONArray("docs") ?: JSONArray()
        val entries = (0 until docs.length()).mapNotNull { index ->
            val document = docs.optJSONObject(index) ?: return@mapNotNull null
            if (ACCESS_FLAGS.any { document.flag(it) }) {
                throw IOException("Internet Archive returned a restricted item despite the search filter. Please retry.")
            }
            val identifier = document.textValue("identifier")
                ?.takeIf(IDENTIFIER_PATTERN::matches) ?: return@mapNotNull null
            if (document.textValue("mediatype") != "software") return@mapNotNull null

            CatalogEntry(
                providerId = id,
                id = identifier,
                title = document.textValue("title")?.ifBlank { identifier } ?: identifier,
                creator = document.textValue("creator"),
                year = document.textValue("year"),
                description = document.textValue("description"),
                sourceUrl = "$DETAILS_BASE_URL/${encodePathSegment(identifier)}",
                rightsLabel = document.textValue("rights"),
                licenseUrl = document.textValue("licenseurl"),
                hostedDosPlayer = document.textValue("emulator") == "dosbox",
                downloadCount = document.opt("downloads")?.let { value ->
                    when (value) {
                        is Number -> value.toLong()
                        is String -> value.trim().toLongOrNull()
                        else -> null
                    }
                }?.takeIf { it >= 0 }
            )
        }.distinctBy(CatalogEntry::id)
        return CatalogPage(
            query = query,
            page = page,
            pageSize = pageSize,
            totalResults = response.optInt("numFound", entries.size).coerceAtLeast(0),
            entries = entries,
            yearFilter = year
        )
    }

    private fun readBoundedResponse(input: java.io.InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > MAX_RESPONSE_BYTES - total) {
                throw IOException("Internet Archive search response is too large")
            }
            output.write(buffer, 0, read)
            total += read
        }
        return output.toString(StandardCharsets.UTF_8.name())
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun encodePathSegment(value: String): String =
        encode(value).replace("+", "%20")

    private fun JSONObject.textValue(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return when (val value = opt(key)) {
            is String -> value.trim().takeIf(String::isNotEmpty)
            is Number -> value.toString()
            is JSONArray -> (0 until value.length())
                .mapNotNull { value.opt(it)?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                .joinToString(", ")
                .takeIf(String::isNotEmpty)
            null -> null
            else -> null
        }
    }

    private fun JSONObject.flag(key: String): Boolean = flagValue(opt(key))

    private fun flagValue(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> value == "1" || value.equals("true", ignoreCase = true)
        is JSONArray -> (0 until value.length()).any { flagValue(value.opt(it)) }
        else -> false
    }

    companion object {
        private const val SEARCH_ENDPOINT = "https://archive.org/advancedsearch.php"
        private const val DETAILS_BASE_URL = "https://archive.org/details"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_QUERY_LENGTH = 120
        private const val MAX_PAGE_SIZE = 100
        private const val MAX_YEAR = 9999
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private const val MAX_ART_BYTES = 2 * 1024 * 1024
        const val DEFAULT_COLLECTION = "softwarelibrary_msdos_games"
        private val ACCESS_FLAGS = listOf("access-restricted-item", "nodownload", "is_dark", "is_restricted")
        private val SEARCH_FIELDS = listOf(
            "identifier",
            "title",
            "year",
            "creator",
            "description",
            "mediatype",
            "emulator",
            "rights",
            "licenseurl",
            "downloads"
        ) + ACCESS_FLAGS
        private val IDENTIFIER_PATTERN = Regex("(?!(?:\\.{1,2})$)[A-Za-z0-9._-]+")
        private val SCREENSHOT_PATTERN = Regex("(?i)[^/\\\\]*screenshot[^/\\\\]*\\.(jpg|jpeg|png)")
    }
}
