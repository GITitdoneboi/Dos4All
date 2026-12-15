package com.dos4all.providers

import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal data class ArchiveRelease(
    val identifier: String,
    val fileName: String,
    val sha256: String,
    val dosboxConf: String,
    val rightsEvidence: String
) {
    val downloadUrl: String
        get() = "https://archive.org/download/$identifier/" +
            URLEncoder.encode(fileName, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

internal sealed interface ArchiveCompatibility {
    data class Playable(val release: ArchiveRelease) : ArchiveCompatibility
    data class Unavailable(val reason: String) : ArchiveCompatibility
}

internal object ArchiveReleaseResolver {
    private data class VerifiedRelease(
        val name: String,
        val sha1: String,
        val sha256: String,
        val command: String,
        val evidence: String
    )

    // Hashes bind the permission evidence to the exact Archive release, not its title.
    private val verified = mapOf(
        "textinv" to VerifiedRelease(
            "textinv.zip", "db23e788dc0a1f25936c37482f5d4d9fdd18375c",
            "4c06612b15fb90f86649c3233f3b2b22c8af38eebb2b79878070803b4e1d2fcc",
            "textinv",
            "MIT: https://github.com/takumar-x/textinvaders/blob/main/LICENSE"
        ),
        "estlipp-dosasm" to VerifiedRelease(
            "ESTLIPP.zip", "3b086d41ffd913072c55a490dbfa4c48b8a022fd",
            "9cd6bb3ffd4fe76e4219c90138b566bf254fb4a193cad42219819aab08a4b81b",
            "estlipp",
            "MIT: https://github.com/MartinEesmaa/EestiLipp-ASM/blob/main/LICENSE"
        )
    )

    fun resolve(identifier: String, payload: String): ArchiveCompatibility {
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
        if (metadata.flag("access-restricted-item") || metadata.flag("noindex")) {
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
        if (metadata.keys().asSequence().any { it.startsWith("dosbox_drive_", ignoreCase = true) }) {
            return ArchiveCompatibility.Unavailable("This release requires an additional DOS drive.")
        }
        val release = verified[identifier]
            ?: return ArchiveCompatibility.Unavailable(
                "Rights for this exact release have not been independently verified; download is disabled."
            )
        if (metadata.optString("emulator_ext").lowercase() != "zip" ||
            !metadata.optString("emulator_start").trim().equals(release.command, ignoreCase = true)
        ) {
            return ArchiveCompatibility.Unavailable("The release startup settings have changed or are unsupported.")
        }
        val files = root.optJSONArray("files") ?: JSONArray()
        val matching = (0 until files.length()).mapNotNull(files::optJSONObject)
            .filter { it.optString("name") == release.name }
        if (matching.size != 1) {
            return ArchiveCompatibility.Unavailable("The verified game archive is missing or ambiguous.")
        }
        val file = matching.single()
        if (file.flag("private") || file.flag("restricted")) {
            return ArchiveCompatibility.Unavailable("This game archive is restricted.")
        }
        if (!file.optString("sha1").equals(release.sha1, ignoreCase = true)) {
            return ArchiveCompatibility.Unavailable("The game archive no longer matches the verified release.")
        }
        val config = "[autoexec]\n@echo off\nmount c .\nc:\n${release.command}\n"
        return ArchiveCompatibility.Playable(
            ArchiveRelease(identifier, release.name, release.sha256, config, release.evidence)
        )
    }

    private fun JSONObject.flag(key: String): Boolean =
        when (val value = opt(key)) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value == "1" || value.equals("true", ignoreCase = true)
            else -> false
        }
}
