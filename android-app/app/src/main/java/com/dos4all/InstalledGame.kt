package com.dos4all

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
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
    fun install(
        id: String,
        title: String,
        sourceLabel: String,
        zip: ByteArray,
        dosboxConf: String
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
                JsDosBundleWriter.write(ByteArrayInputStream(zip), dosboxConf, output)
                output.fd.sync()
            }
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

    fun remove(id: String) {
        val game = catalog.find(id) ?: return
        val file = File(directory, game.fileName)
        if (file.exists() && !file.delete()) {
            throw IOException("Could not remove the installed game files.")
        }
        File(directory, "${game.fileName}.partial").delete()
        catalog.remove(id)
    }

    fun isComplete(game: InstalledGame): Boolean {
        val file = File(directory, game.fileName)
        return file.isFile && file.length() > 0 && file.name == game.fileName
    }

    companion object {
        fun fileNameFor(id: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) } + ".jsdos"
        }
    }
}

internal class SessionBundleStaging(private val directory: File) {
    fun stage(zip: ByteArray, dosboxConf: String, fileName: String): File {
        if (!fileName.matches(Regex("^[a-z0-9-]{1,64}\\.jsdos$"))) {
            throw IOException("The session bundle name is invalid.")
        }
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create session storage.")
        }
        val target = File(directory, fileName)
        val partial = File(directory, "$fileName.partial")
        partial.delete()
        try {
            FileOutputStream(partial).use { output ->
                JsDosBundleWriter.write(ByteArrayInputStream(zip), dosboxConf, output)
                output.fd.sync()
            }
            moveIntoPlace(partial, target)
        } catch (error: Exception) {
            partial.delete()
            throw if (error is IOException) error else IOException("Could not stage the session bundle.", error)
        }
        directory.listFiles()?.forEach { file ->
            if (file.name != target.name && !file.delete()) {
                file.deleteOnExit()
            }
        }
        return target
    }
}

private fun moveIntoPlace(partial: File, target: File) {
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
