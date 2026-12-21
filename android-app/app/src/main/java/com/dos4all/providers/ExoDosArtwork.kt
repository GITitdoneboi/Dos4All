package com.dos4all.providers

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CodingErrorAction
import java.net.URLDecoder
import java.net.URI
import javax.xml.parsers.SAXParserFactory
import javax.xml.parsers.ParserConfigurationException
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

internal object ExoDosArtwork {
    fun members(html: String): Map<String, String> {
        val prefix = "//archive.org/download/exodos-full/eXoDOS/Content/XODOSMetadata.zip/"
        val screenshots = mutableMapOf<String, MutableList<String>>()
        for (match in Regex("href=\"([^\"]+)\"").findAll(html)) {
            val href = match.groupValues[1]
            if (!href.startsWith(prefix)) continue
            val name = try {
                URLDecoder.decode(href.removePrefix(prefix), "UTF-8")
            } catch (error: IllegalArgumentException) {
                throw IOException("Invalid eXoDOS artwork member URL.", error)
            }
            val filename = name.removePrefix("Images/MS-DOS/Screenshot - Game Title/")
            if (filename == name || '/' in filename || '\\' in filename || filename.any { it.code < 32 }) continue
            val image = Regex("^(.+)-01\\.(jpg|png|gif)$", RegexOption.IGNORE_CASE).matchEntire(filename) ?: continue
            screenshots.getOrPut(image.groupValues[1].lowercase()) { mutableListOf() }.add(name)
        }
        return screenshots.mapValues { (_, names) ->
            names.distinct().sortedWith(compareBy<String>({
                when (it.substringAfterLast('.').lowercase()) { "png" -> 0; "jpg" -> 1; else -> 2 }
            }, { it })).first()
        }
    }

    fun titles(xml: ByteArray): Map<String, String> {
        val doctype = "<!DOCTYPE".toByteArray(Charsets.US_ASCII)
        if ((0..xml.size - doctype.size).any { offset ->
                doctype.indices.all { i ->
                    val byte = xml[offset + i].toInt() and 0xff
                    (if (byte in 97..122) byte - 32 else byte) == doctype[i].toInt()
                }
            }) throw IOException("eXoDOS artwork metadata contains a document type declaration.")
        val candidates = mutableMapOf<String, String>()
        val ambiguousGames = mutableSetOf<String>()
        val slugOwners = mutableMapOf<String, MutableSet<String>>()
        val handler = object : DefaultHandler() {
            var inGame = false
            var field = ""
            val value = StringBuilder()
            var applicationPath = ""
            var title = ""

            override fun startElement(uri: String?, local: String?, qName: String, attributes: Attributes?) {
                if (qName == "Game") {
                    inGame = true
                    applicationPath = ""
                    title = ""
                } else if (inGame && (qName == "ApplicationPath" || qName == "Title")) {
                    field = qName
                    value.setLength(0)
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (field.isNotEmpty()) {
                    if (value.length + length > 4096) throw IOException("eXoDOS artwork metadata field is too long.")
                    value.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, local: String?, qName: String) {
                if (field == qName) {
                    if (field == "ApplicationPath") applicationPath = value.toString()
                    if (field == "Title") title = value.toString().trim()
                    field = ""
                } else if (qName == "Game") {
                    inGame = false
                    val parts = applicationPath.replace('\\', '/').split('/')
                    if (parts.size == 5 && parts.take(3) == listOf("eXo", "eXoDOS", "!dos") &&
                        parts[3].matches(Regex("[A-Za-z0-9_+\\$~-]{1,8}")) &&
                        parts[4].endsWith(".bat", ignoreCase = true) && title.isNotEmpty()) {
                        val game = parts[4].dropLast(4)
                        val slug = title.map { if (it in "'<>:\"/\\|?*") '_' else it }.joinToString("")
                        if (slug.isNotBlank() && slug.length <= 255 && slug.none { it.code < 32 }) {
                            val key = game.lowercase()
                            if (candidates.putIfAbsent(key, slug) != null) ambiguousGames += key
                            slugOwners.getOrPut(slug.lowercase()) { mutableSetOf() }.add(key)
                        }
                    }
                }
            }
        }
        try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val input = InputSource(InputStreamReader(ByteArrayInputStream(xml), decoder))
            factory.newSAXParser().parse(input, handler)
        } catch (error: SAXException) {
            throw IOException("Could not parse eXoDOS artwork metadata.", error)
        } catch (error: ParserConfigurationException) {
            throw IOException("Could not configure the artwork metadata parser.", error)
        }
        return candidates.filter { (game, slug) ->
            game !in ambiguousGames && slugOwners[slug.lowercase()]?.size == 1
        }
    }
    data class GameDetails(
        val title: String,
        val developer: String?,
        val publisher: String?,
        val notes: String?,
        val genre: String?,
        val playMode: String?,
        val videoUrl: String?,
        val releaseDate: String?
    )

    fun videoUrl(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.length in 1..2048 } ?: return null
        val malformed = Regex("(?i)^(https?://(?:www\\.)?youtube\\.com/watch\\?v=)(?:https?://)?([A-Za-z0-9_-]{6,})(?:&.*)?$")
            .matchEntire(value)
        val candidate = malformed?.let { it.groupValues[1] + it.groupValues[2] } ?: value
        return try {
            val uri = URI(candidate)
            val host = uri.host?.lowercase() ?: return null
            if (uri.scheme?.lowercase() !in setOf("http", "https") ||
                host !in setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")) return null
            if (uri.scheme.equals("http", true)) URI("https", uri.userInfo, uri.host, -1,
                uri.path, uri.query, uri.fragment).toASCIIString() else uri.toASCIIString()
        } catch (_: Exception) { null }
    }
    fun details(xml: ByteArray): Map<String, GameDetails> {
        val doctype = "<!DOCTYPE".toByteArray(Charsets.US_ASCII)
        if ((0..xml.size - doctype.size).any { offset ->
                doctype.indices.all { i ->
                    val byte = xml[offset + i].toInt() and 0xff
                    (if (byte in 97..122) byte - 32 else byte) == doctype[i].toInt()
                }
            }) throw IOException("eXoDOS metadata contains a document type declaration.")
        val result = linkedMapOf<String, GameDetails>()
        val handler = object : DefaultHandler() {
            var inGame = false
            var field = ""
            val value = StringBuilder()
            val fields = mutableMapOf<String, String>()
            override fun startElement(uri: String?, local: String?, qName: String, attributes: Attributes?) {
                if (qName == "Game") { inGame = true; fields.clear() }
                else if (inGame && qName in setOf("ApplicationPath", "Title", "Developer", "Publisher", "Notes", "Genre", "PlayMode", "VideoUrl", "ReleaseDate")) {
                    field = qName; value.setLength(0)
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (field.isNotEmpty() && value.length + length <= 64 * 1024) value.append(ch, start, length)
            }
            override fun endElement(uri: String?, local: String?, qName: String) {
                if (field == qName) { fields[field] = value.toString().trim(); field = "" }
                else if (qName == "Game") {
                    inGame = false
                    val path = fields["ApplicationPath"].orEmpty().replace('\\', '/')
                    val name = path.substringAfterLast('/').substringBeforeLast('.', "").lowercase()
                    val title = fields["Title"].orEmpty()
                    if (name.isNotBlank() && title.isNotBlank()) {
                        fun optional(key: String) = fields[key]?.takeIf { it.isNotBlank() }
                        val date = optional("ReleaseDate")?.take(10)
                        result[name] = GameDetails(title, optional("Developer"), optional("Publisher"),
                            optional("Notes"), optional("Genre"), optional("PlayMode"), optional("VideoUrl"), date)
                    }
                }
            }
        }
        try {
            val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = false }
            val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            factory.newSAXParser().parse(InputSource(InputStreamReader(ByteArrayInputStream(xml), decoder)), handler)
        } catch (error: SAXException) {
            throw IOException("Could not parse eXoDOS game descriptions.", error)
        } catch (error: ParserConfigurationException) {
            throw IOException("Could not configure the eXoDOS description parser.", error)
        }
        return result
    }
}
