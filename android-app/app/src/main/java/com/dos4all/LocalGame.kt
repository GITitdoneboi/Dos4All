package com.dos4all

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal data class LocalGame(
    val id: String,
    val title: String,
    val fileName: String
)

internal interface LocalGameCatalog {
    fun all(): List<LocalGame>
    fun find(id: String): LocalGame?
    fun add(game: LocalGame)
}

internal class LocalGameLibrary(context: Context) : LocalGameCatalog {
    private val preferences = context.getSharedPreferences("dos4all-library", Context.MODE_PRIVATE)

    override fun all(): List<LocalGame> {
        val raw = preferences.getString(KEY_GAMES, "[]") ?: "[]"
        val json = JSONArray(raw)
        return (0 until json.length()).map { index ->
            val row = json.getJSONObject(index)
            LocalGame(
                id = row.getString("id"),
                title = row.getString("title"),
                fileName = row.getString("fileName")
            )
        }
    }

    override fun find(id: String): LocalGame? = all().firstOrNull { it.id == id }

    override fun add(game: LocalGame) {
        val games = all().filterNot { it.id == game.id } + game
        val json = JSONArray()
        games.forEach { item ->
            json.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("fileName", item.fileName)
            )
        }
        check(preferences.edit().putString(KEY_GAMES, json.toString()).commit()) {
            "Could not save the game library"
        }
    }

    companion object {
        private const val KEY_GAMES = "games"
    }
}
