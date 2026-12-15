package com.dos4all.providers

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URL

data class ClassicDosGame(
    val id: String,
    val title: String,
    val licenseClass: String,
    val gamePageUrl: String,
    val thumbnailUrl: String?,
    val playerPageUrl: String
)

data class ClassicDosLaunch(
    val archiveUrl: String,
    val dosboxConf: String,
    val batchStartup: Boolean
)

internal data class ThumbnailDownload(val bytes: ByteArray, val expiresAt: Long?)

class UnsupportedOnlineGameException(message: String) : IOException(message)

/** Reads the published online-game list and js-dos 6 player pages from RGB Classic Games. */
internal class ClassicDosGamesCatalog(
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    },
    private val userAgent: String = "Dos4All"
) {
    fun fetchGames(onProgress: (loaded: Long, total: Long) -> Unit = { _, _ -> }): List<ClassicDosGame> =
        parseOnlineCatalog(fetch(ClassicDosGamesProvider.onlineCatalogUrl, MAX_PAGE_BYTES, onProgress).decodeToString())

    fun fetchLaunch(game: ClassicDosGame): ClassicDosLaunch =
        parsePlayerPage(game.playerPageUrl, fetch(game.playerPageUrl, MAX_PAGE_BYTES).decodeToString())

    fun fetchThumbnail(url: String): ThumbnailDownload {
        var expiresAt: Long? = null
        val bytes = fetch(url, MAX_THUMBNAIL_BYTES, onHeaders = { connection ->
            val now = System.currentTimeMillis()
            val expiresHeader = connection.getHeaderFieldDate("Expires", -1)
            val dateHeader = connection.getHeaderFieldDate("Date", now)
            val lifetime = thumbnailCacheLifetime(
                connection.getHeaderField("Cache-Control"),
                connection.getHeaderField("Pragma"),
                connection.getHeaderField("Age"),
                expiresHeader,
                dateHeader,
                now
            )
            expiresAt = lifetime?.let { now + it }
        })
        return ThumbnailDownload(bytes, expiresAt)
    }

    private fun fetch(
        url: String,
        maxBytes: Int,
        onProgress: (loaded: Long, total: Long) -> Unit = { _, _ -> },
        onHeaders: (HttpURLConnection) -> Unit = {}
    ): ByteArray {
        if (!ClassicDosGamesProvider.isAllowedPageUrl(url)) throw IOException("Blocked non-provider URL")
        val connection = connectionFactory(URL(url)).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            requestMethod = "GET"
            setRequestProperty("User-Agent", userAgent)
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IOException("RGB Classic Games returned HTTP ${connection.responseCode}")
            }
            onHeaders(connection)
            val total = connection.contentLengthLong
            val output = ByteArrayOutputStream()
            onProgress(0, total)
            connection.inputStream.use { input ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > maxBytes - output.size()) throw IOException("Provider response is too large")
                    output.write(buffer, 0, count)
                    onProgress(output.size().toLong(), total)
                }
            }
            return output.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val MAX_THUMBNAIL_AGE_MS = 7L * 24 * 60 * 60 * 1000
        private const val MAX_PAGE_BYTES = 2 * 1024 * 1024
        private const val MAX_THUMBNAIL_BYTES = 1024 * 1024

        internal fun thumbnailCacheLifetime(
            cacheControl: String?, pragma: String?, age: String?,
            expires: Long, date: Long, now: Long
        ): Long? {
            val directives = cacheControl?.split(',')?.map { it.trim().lowercase() } ?: emptyList()
            if (directives.any { it.substringBefore('=').trim() in setOf("no-store", "no-cache") } ||
                (cacheControl == null && pragma?.contains("no-cache", ignoreCase = true) == true)) return null
            val maxAge = directives.firstOrNull { it.substringBefore('=').trim() == "max-age" }
            val freshness = if (maxAge != null) {
                val seconds = maxAge.substringAfter('=', "").trim().trim('"').toLongOrNull() ?: return null
                if (seconds <= 0) return null
                seconds.coerceAtMost(MAX_THUMBNAIL_AGE_MS / 1000) * 1000
            } else {
                if (expires < 0 || expires <= date) return null
                (expires - date).coerceAtMost(MAX_THUMBNAIL_AGE_MS)
            }
            val ageSeconds = age?.trim()?.toLongOrNull() ?: 0
            if (ageSeconds < 0) return null
            val apparentAge = (now - date).coerceAtLeast(0)
            val currentAge = maxOf(apparentAge, ageSeconds.coerceAtMost(MAX_THUMBNAIL_AGE_MS / 1000) * 1000)
            return (freshness - currentAge).takeIf { it > 0 }
        }
        private val figurePattern = Regex("""<figure class="thumbnail">([\s\S]*?)</figure>""")
        private val gameLinkPattern = Regex("""<a href="([^"]+)" class="([^"]*)">\s*<img src="([^"]+)"""")
        private val captionPattern = Regex("""<figcaption>\s*<a [^>]*>([^<]+)</a>""")
        private val onlineLinkPattern = Regex("""<a href="(/online/[^"]+\.html)">""")
        private val extractPattern = Regex("""fs\.extract\(\s*"([^"]+)"\s*\)""")
        private val cyclesOptionPattern = Regex("""\bcycles\s*:\s*["']([^"']*)["']""")
        private val cyclesLinePattern = Regex("""(?im)^\s*cycles\s*=""")
        /** js-dos 6 `DosBoxConfigDefaults.cycles`, used when a player page omits `cycles`. */
        private const val JSDOS6_DEFAULT_CYCLES = "max"
        private val confPattern =
            Regex("""fs\.createFile\(\s*"dosbox\.conf"\s*,\s*`((?:[^`\\]|\\[\s\S])*)`\s*\)""")
        private val mainPattern = Regex(
            """main\(\s*\[\s*"-conf"\s*,\s*"dosbox\.conf"\s*,\s*"-c"\s*,\s*"((?:[^"\\]|\\[\s\S])*)"\s*]\s*\)"""
        )

        fun parseOnlineCatalog(html: String): List<ClassicDosGame> {
            val start = html.indexOf("id=\"thumbnail_view\"")
            if (start < 0) throw IOException("The online game list format was not recognised")
            val games = figurePattern.findAll(html.substring(start)).mapNotNull { figure ->
                val body = figure.groupValues[1]
                val link = gameLinkPattern.find(body) ?: return@mapNotNull null
                val title = captionPattern.find(body)?.groupValues?.get(1)?.let(::decodeEntities)?.trim()
                    ?: return@mapNotNull null
                val online = onlineLinkPattern.find(body)?.groupValues?.get(1) ?: return@mapNotNull null
                val playerUrl = resolve(ClassicDosGamesProvider.onlineCatalogUrl, online) ?: return@mapNotNull null
                ClassicDosGame(
                    id = online.substringAfterLast('/').removeSuffix(".html"),
                    title = title,
                    licenseClass = link.groupValues[2],
                    gamePageUrl = resolve(ClassicDosGamesProvider.onlineCatalogUrl, link.groupValues[1])
                        ?: return@mapNotNull null,
                    thumbnailUrl = resolve(ClassicDosGamesProvider.onlineCatalogUrl, link.groupValues[3]),
                    playerPageUrl = playerUrl
                )
            }.distinctBy { it.id }.toList()
            if (games.isEmpty()) throw IOException("No online games were found in the provider list")
            return games
        }

        fun parsePlayerPage(playerUrl: String, html: String): ClassicDosLaunch {
            if (html.contains("boxedwine", ignoreCase = true)) {
                throw UnsupportedOnlineGameException(
                    "This game uses the site's Boxedwine Windows player, which Dos4All does not support."
                )
            }
            val script = html.substringAfter("Dos(document.getElementById(\"jsdos\")", "")
                .substringBefore("</script>")
            if (script.isEmpty()) {
                throw UnsupportedOnlineGameException("No js-dos player was found on this game's page.")
            }
            val archives = extractPattern.findAll(script).toList()
            if (archives.size != 1) {
                throw UnsupportedOnlineGameException("The player page must load exactly one ZIP archive.")
            }
            val archiveUrl = resolve(playerUrl, archives.single().groupValues[1])
                ?.takeIf(::isOnlineArchiveUrl)
                ?: throw UnsupportedOnlineGameException("The player page references an unsupported archive URL.")
            val conf = confPattern.find(script)?.groupValues?.get(1)?.let(::unescapeJs)
                ?: throw UnsupportedOnlineGameException("The player page has no DOSBox configuration.")
            val command = mainPattern.find(script)?.groupValues?.get(1)?.let(::unescapeJs)
                ?: throw UnsupportedOnlineGameException("The player page has no supported startup command.")
            if ('<' in conf || '<' in command) {
                throw UnsupportedOnlineGameException("The player page contains a server error instead of startup data.")
            }
            val commandLines = command.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (commandLines.isEmpty()) {
                throw UnsupportedOnlineGameException("The player page has an empty startup command.")
            }
            val options = script.substringBefore(".ready(")
            val cycles = cyclesOptionPattern.find(options)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotEmpty() && '\n' !in it }
                ?: JSDOS6_DEFAULT_CYCLES
            return ClassicDosLaunch(
                archiveUrl = archiveUrl,
                dosboxConf = buildDosboxConf(conf, commandLines, cycles),
                batchStartup = commandLines.size > 1
            )
        }

        /**
         * Converts js-dos 6 `-conf` plus `-c` arguments into a js-dos 8 configuration.
         *
         * js-dos 6 writes its `cycles` option (default `max`) into a base user config
         * that the page's own `-conf` file overrides, so [cycles] is only applied when
         * the page configuration does not already set `cycles`.
         */
        fun buildDosboxConf(conf: String, commandLines: List<String>, cycles: String? = null): String {
            val normalized = applyBaseCycles(
                conf.replace("\r\n", "\n").replace('\r', '\n'),
                cycles
            )
            val autoexecIndex = normalized.indexOf("[autoexec]", ignoreCase = true)
            val head = if (autoexecIndex < 0) normalized else normalized.substring(0, autoexecIndex)
            val existing = if (autoexecIndex < 0) {
                emptyList()
            } else {
                normalized.substring(autoexecIndex + "[autoexec]".length).lines()
                    .map { it.trimEnd() }.filter { it.isNotBlank() }
            }
            return buildString {
                head.trim().takeIf { it.isNotEmpty() }?.let { append(it).append("\n\n") }
                append("[autoexec]\n")
                (existing + listOf("mount c .", "c:") + commandLines).forEach { append(it).append('\n') }
            }.trimEnd()
        }

        private fun applyBaseCycles(conf: String, cycles: String?): String {
            if (cycles == null || cyclesLinePattern.containsMatchIn(conf)) return conf
            val lines = conf.lines().toMutableList()
            val cpuIndex = lines.indexOfFirst { it.trim().equals("[cpu]", ignoreCase = true) }
            if (cpuIndex >= 0) {
                lines.add(cpuIndex + 1, "cycles=$cycles")
                return lines.joinToString("\n")
            }
            return "[cpu]\ncycles=$cycles\n\n$conf"
        }

        private fun isOnlineArchiveUrl(url: String): Boolean {
            if (!ClassicDosGamesProvider.isAllowedPageUrl(url)) return false
            val path = URI(url).path ?: return false
            return path.startsWith("/online/zip/") && path.endsWith(".zip", ignoreCase = true) &&
                ".." !in path
        }

        internal fun resolve(base: String, href: String): String? = try {
            val resolved = URI(base).resolve(URI(encodeHref(href))).toString()
            resolved.takeIf(ClassicDosGamesProvider::isAllowedPageUrl)
        } catch (_: URISyntaxException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        private fun encodeHref(href: String): String = buildString {
            decodeEntities(href).forEach { c ->
                if (c.code < 0x80 && (c.isLetterOrDigit() || c in "-._~:/?#[]@!$&'()*+,;=%")) {
                    append(c)
                } else {
                    c.toString().toByteArray().forEach { append("%%%02X".format(it.toInt() and 0xFF)) }
                }
            }
        }

        private fun unescapeJs(value: String): String = buildString {
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c == '\\' && i + 1 < value.length) {
                    when (val next = value[i + 1]) {
                        'n' -> append('\n')
                        'r' -> append('\r')
                        't' -> append('\t')
                        '\\', '"', '\'', '`' -> append(next)
                        // A backslash before a raw line break is a DOS path separator on these pages.
                        '\r', '\n' -> append('\\').append(next)
                        else -> append('\\').append(next)
                    }
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }

        private fun decodeEntities(value: String): String =
            Regex("&(#\\d+|#x[0-9a-fA-F]+|amp|lt|gt|quot|apos);").replace(value) { match ->
                when (val entity = match.groupValues[1]) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    else -> {
                        val code = if (entity.startsWith("#x")) entity.substring(2).toInt(16)
                        else entity.substring(1).toInt()
                        String(Character.toChars(code))
                    }
                }
            }
    }
}
