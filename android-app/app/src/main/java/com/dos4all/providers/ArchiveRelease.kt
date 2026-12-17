package com.dos4all.providers

import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class ArchiveRelease(
    val identifier: String,
    val fileName: String,
    val sha1: String,
    val dosboxConf: String,
    val sourceUrl: String,
    val sizeBytes: Long? = null,
    val additionalDrive: ArchiveDrive? = null
) {
    val downloadUrl: String
        get() = "https://archive.org/download/$identifier/" +
            URLEncoder.encode(fileName, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

internal data class ArchiveDrive(val identifier: String, val fileName: String, val sha1: String, val sizeBytes: Long?)

internal sealed interface ArchiveCompatibility {
    data class Playable(val release: ArchiveRelease) : ArchiveCompatibility
    data class ChooseZip(val choices: List<ArchiveRelease>, val omitted: Int) : ArchiveCompatibility
    data class Unavailable(val reason: String) : ArchiveCompatibility
}

internal object ArchiveReleaseResolver {
    private val sha1Pattern = Regex("^[0-9a-fA-F]{40}$")
    private val pathSegment = Regex("^[A-Za-z0-9][A-Za-z0-9_.~-]{0,80}$")
    private val argument = Regex("^-?[A-Za-z0-9][A-Za-z0-9_.~+/-]{0,80}$")
    private val programExtensions = setOf("exe", "com", "bat")

    fun resolve(identifier: String, payload: String, companionMetadata: (String) -> String = {
        throw IOException("The additional DOS drive metadata is unavailable.")
    }): ArchiveCompatibility {
        val root = try {
            JSONObject(payload)
        } catch (error: JSONException) {
            throw IOException("Internet Archive returned invalid item metadata", error)
        }
        root.optString("error").takeIf(String::isNotBlank)?.let {
            throw IOException("Internet Archive metadata: $it")
        }
        if (root.flag("is_dark") || root.flag("nodownload") || root.flag("is_restricted")) {
            return ArchiveCompatibility.Unavailable("This item is restricted or unavailable for download.")
        }
        val metadata = root.optJSONObject("metadata")
            ?: return ArchiveCompatibility.Unavailable("Item metadata is missing or unavailable.")
        if (metadata.flag("access-restricted-item")) {
            return ArchiveCompatibility.Unavailable("This item is restricted or unavailable for download.")
        }
        if (metadata.optString("identifier") != identifier) {
            return ArchiveCompatibility.Unavailable("Item identity does not match the requested release.")
        }
        if (metadata.optString("mediatype") != "software" ||
            metadata.optString("emulator").lowercase() != "dosbox"
        ) {
            return ArchiveCompatibility.Unavailable("Unsupported or unspecified emulator type.")
        }
        val driveKeys = metadata.keys().asSequence().filter { it.startsWith("dosbox_drive_", true) }.toList()
        if (driveKeys.any { !it.equals("dosbox_drive_d", true) } || driveKeys.size > 1) {
            return ArchiveCompatibility.Unavailable("This release requires unsupported additional DOS drives.")
        }
        val drive = if (driveKeys.isEmpty()) null else {
            val reference = metadata.opt(driveKeys.single())
            if (reference !is String) return ArchiveCompatibility.Unavailable("The additional DOS drive reference is ambiguous.")
            val pieces = reference.split('/')
            if (pieces.size != 2 || pieces.any { !pathSegment.matches(it) } ||
                !pieces[1].endsWith(".zip", true)) {
                return ArchiveCompatibility.Unavailable("The additional DOS drive reference is unsupported.")
            }
            val companion = try { JSONObject(companionMetadata(pieces[0])) } catch (error: JSONException) {
                throw IOException("Internet Archive returned invalid additional drive metadata", error)
            }
            val companionItem = companion.optJSONObject("metadata")
            if (companion.flag("is_dark") || companion.flag("nodownload") || companion.flag("is_restricted") ||
                companionItem == null || companionItem.flag("access-restricted-item") ||
                companionItem.optString("identifier") != pieces[0]) {
                return ArchiveCompatibility.Unavailable("The additional DOS drive is restricted or unavailable.")
            }
            val files = companion.optJSONArray("files") ?: JSONArray()
            val matches = (0 until files.length()).mapNotNull(files::optJSONObject)
                .filter { it.optString("name") == pieces[1] }
            if (matches.size != 1 || matches.single().flag("private") || matches.single().flag("restricted")) {
                return ArchiveCompatibility.Unavailable("The additional DOS drive archive is missing, ambiguous or restricted.")
            }
            val file = matches.single()
            val digest = file.optString("sha1")
            if (!sha1Pattern.matches(digest)) {
                return ArchiveCompatibility.Unavailable("The additional DOS drive checksum is missing.")
            }
            ArchiveDrive(pieces[0], pieces[1], digest.lowercase(), file.optString("size").toLongOrNull())
        }
        if (metadata.optString("emulator_ext").lowercase() != "zip") {
            return ArchiveCompatibility.Unavailable("Unsupported or unspecified archive format.")
        }
        val startup = startupCommand(metadata.optString("emulator_start"), drive != null)
            ?: return startupFailure(metadata.optString("emulator_start"))
        return selectPlayable(
            identifier,
            dosboxConf(startup, drive != null),
            drive,
            root.optJSONArray("files") ?: JSONArray()
        )
    }

    private fun startupFailure(raw: String): ArchiveCompatibility.Unavailable {
        val drive = Regex("^[A-Za-z]:").find(raw.trim())
        if (drive != null && !drive.value.equals("C:", ignoreCase = true)) {
            return ArchiveCompatibility.Unavailable("This release requires an additional DOS drive.")
        }
        return ArchiveCompatibility.Unavailable("The release startup settings are unsupported.")
    }

    private fun startupCommand(raw: String, allowDriveD: Boolean = false): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 240) return null
        if (trimmed.any { it.code < 32 || it in "\"'`&|><^" }) return null
        val driveD = trimmed.startsWith("D:", ignoreCase = true)
        val withoutDrive = if (':' in trimmed) {
            if (!trimmed.startsWith("C:", ignoreCase = true) && !(allowDriveD && driveD)) return null
            trimmed.drop(2).trimStart('\\', '/')
        } else {
            trimmed
        }
        if (withoutDrive.isEmpty() || ':' in withoutDrive) return null
        val tokens = withoutDrive.split(Regex("\\s+")).filter(String::isNotEmpty)
        if (tokens.isEmpty()) return null
        val segments = tokens[0].split('/', '\\').filter(String::isNotEmpty)
        if (segments.isEmpty() || segments.any { it == "." || it == ".." || !pathSegment.matches(it) }) {
            return null
        }
        val name = segments.last()
        if (driveD && segments.size != 1) return null
        val extension = name.substringAfterLast('.', "")
        if ('.' in name && extension.lowercase() !in programExtensions) return null
        val arguments = tokens.drop(1)
        if (arguments.any { ".." in it || !argument.matches(it) }) return null
        return (listOf((if (driveD) "D:\\" else "") + segments.joinToString("\\")) + arguments).joinToString(" ")
    }

    private fun selectPlayable(identifier: String, dosboxConf: String, drive: ArchiveDrive?, files: JSONArray): ArchiveCompatibility {
        val zips = (0 until files.length()).mapNotNull(files::optJSONObject).filter { file ->
            file.optString("name").substringAfterLast('/').lowercase().endsWith(".zip") &&
                !(drive != null && drive.identifier == identifier && file.optString("name") == drive.fileName)
        }
        if (zips.isEmpty()) {
            return ArchiveCompatibility.Unavailable("The game archive is missing.")
        }
        val public = zips.filter { !it.flag("private") && !it.flag("restricted") }
        if (public.isEmpty()) {
            return ArchiveCompatibility.Unavailable("This game archive is restricted.")
        }
        val playable = mutableListOf<ArchiveRelease>()
        var missingChecksum = false
        public.forEach { file ->
            val size = file.optString("size").toLongOrNull()
            val sha1 = file.optString("sha1")
            if (!sha1Pattern.matches(sha1)) {
                missingChecksum = true
                return@forEach
            }
            playable += ArchiveRelease(
                identifier,
                file.optString("name"),
                sha1.lowercase(),
                dosboxConf,
                "https://archive.org/details/$identifier",
                size,
                drive
            )
        }
        val choices = playable.distinctBy { it.fileName.lowercase() }
            .sortedBy { it.fileName.lowercase() }
        return when {
            choices.size == 1 -> ArchiveCompatibility.Playable(choices.single())
            choices.size > 1 -> ArchiveCompatibility.ChooseZip(choices, zips.size - choices.size)
            missingChecksum -> ArchiveCompatibility.Unavailable("The game archive checksum is missing.")
            else -> ArchiveCompatibility.Unavailable("The game archive is missing.")
        }
    }

    private fun dosboxConf(command: String, additionalDrive: Boolean = false): String {
        val executable = command.substringBefore(' ')
        if (executable.startsWith("D:\\", true)) {
            return "[autoexec]\n@echo off\nmount c .\nmount d DOS4DRV\nc:\n$command\n"
        }
        val directory = executable.substringBeforeLast('\\', "")
        val startup = if (directory.isEmpty()) command else {
            "cd \\$directory\n${executable.substringAfterLast('\\')}${command.removePrefix(executable)}"
        }
        return "[autoexec]\n@echo off\nmount c .\n" +
            (if (additionalDrive) "mount d DOS4DRV\n" else "") + "c:\n$startup\n"
    }

    fun repairLegacyStartup(configuration: String): String? {
        val prefix = "[autoexec]\n@echo off\nmount c .\nc:\n"
        if (!configuration.startsWith(prefix)) return null
        val command = configuration.removePrefix(prefix)
        if (startupCommand(command) != command) return null
        return dosboxConf(command).trim().takeIf { it != configuration }
    }

    private fun JSONObject.flag(key: String): Boolean =
        when (val value = opt(key)) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value == "1" || value.equals("true", ignoreCase = true)
            else -> false
        }
}
