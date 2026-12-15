package com.dos4all.providers

import com.dos4all.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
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
        artwork = false,
        externalPlay = true,
        cleanPlayerLaunch = true,
        bundleAcquisition = true,
        offlineLaunch = false,
        bundleCache = true,
        verifiedReleaseRights = true
    )

    override fun search(query: String, page: Int, pageSize: Int, year: Int?): CatalogPage {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) throw IllegalArgumentException("Enter a game title to search")
        if (normalizedQuery.length > MAX_QUERY_LENGTH) {
            throw IllegalArgumentException("Search text must be $MAX_QUERY_LENGTH characters or fewer")
        }
        return request(normalizedQuery, page, pageSize, year, hostedOnly = false)
    }

    fun browseHosted(page: Int, pageSize: Int): CatalogPage =
        request("", page, pageSize, year = null, hostedOnly = true)

    fun inspect(identifier: String): ArchiveCompatibility {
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
            return ArchiveReleaseResolver.resolve(identifier, connection.inputStream.use(::readBoundedResponse))
        } finally {
            connection.disconnect()
        }
    }

    private fun request(query: String, page: Int, pageSize: Int, year: Int?, hostedOnly: Boolean): CatalogPage {
        require(page >= 1) { "Page must be at least 1" }
        require(pageSize in 1..MAX_PAGE_SIZE) { "Page size must be between 1 and $MAX_PAGE_SIZE" }
        require(year == null || year in 1..MAX_YEAR) { "Year must be between 1 and $MAX_YEAR" }

        val url = searchUrl(query, page, pageSize, year, hostedOnly)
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

    private fun searchUrl(query: String, page: Int, pageSize: Int, year: Int?, hostedOnly: Boolean): URL {
        val escapedQuery = query.replace("\\", "\\\\").replace("\"", "\\\"")
        val yearClause = year?.let { " AND year:$it" }.orEmpty()
        val titleClause = if (query.isEmpty()) "" else " AND title:\"$escapedQuery\""
        val hostedClause = if (hostedOnly) " AND emulator:dosbox" else ""
        val criteria = "(collection:$MSDOS_COLLECTION OR collection:emulation) AND mediatype:software" +
            "$titleClause$yearClause$hostedClause"
        val parameters = mutableListOf(
            "q=${encode(criteria)}",
            "rows=$pageSize",
            "page=$page",
            "output=json"
        )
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
                hostedDosPlayer = document.textValue("emulator") == "dosbox"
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

    companion object {
        private const val SEARCH_ENDPOINT = "https://archive.org/advancedsearch.php"
        private const val DETAILS_BASE_URL = "https://archive.org/details"
        private const val MSDOS_COLLECTION = "softwarelibrary_msdos_games"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_QUERY_LENGTH = 120
        private const val MAX_PAGE_SIZE = 50
        private const val MAX_YEAR = 9999
        private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
        private val SEARCH_FIELDS = listOf(
            "identifier",
            "title",
            "year",
            "creator",
            "description",
            "mediatype",
            "emulator",
            "rights",
            "licenseurl"
        )
        private val IDENTIFIER_PATTERN = Regex("[A-Za-z0-9._-]+")
    }
}
