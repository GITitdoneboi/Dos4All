package com.dos4all

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal data class LocalGame(
    val id: String,
    val title: String,
    val fileName: String
)

internal enum class LibraryFilter(val label: String) {
    ALL("All"), FAVORITES("Favorites"), RECENT("Recent")
}

internal sealed interface LibraryItem {
    val id: String
    val title: String

    data class Imported(val game: LocalGame) : LibraryItem {
        override val id get() = game.id
        override val title get() = game.title
    }

    data class Installed(val game: InstalledGame) : LibraryItem {
        override val id get() = game.id
        override val title get() = game.title
    }
}

internal fun selectLibraryItems(
    imported: List<LocalGame>,
    installed: List<InstalledGame>,
    state: LibraryActivityState,
    filter: LibraryFilter,
    query: String,
    alphabetical: Boolean
): List<LibraryItem> {
    val items = imported.map(LibraryItem::Imported) + installed.map(LibraryItem::Installed)
    val filtered = when (filter) {
        LibraryFilter.ALL -> items
        LibraryFilter.FAVORITES -> items.filter { it.id in state.favoriteIds }
        LibraryFilter.RECENT -> state.recentIds.mapNotNull { id -> items.firstOrNull { it.id == id } }
    }.filter { it.title.contains(query.trim(), ignoreCase = true) }
    return if (alphabetical) filtered.sortedBy { it.title.lowercase() } else filtered
}

internal interface LocalGameCatalog {
    fun all(): List<LocalGame>
    fun find(id: String): LocalGame?
    fun add(game: LocalGame)
    fun remove(id: String)
}

internal class LocalGameLibrary(
    private val loadSerialized: () -> String,
    private val saveSerialized: (String) -> Unit
) : LocalGameCatalog {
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
                "Could not save the game library"
            }
        }
    )

    override fun all(): List<LocalGame> {
        val json = JSONArray(loadSerialized())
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
        save(games)
    }

    override fun remove(id: String) {
        save(all().filterNot { it.id == id })
    }

    private fun save(games: List<LocalGame>) {
        val json = JSONArray()
        games.forEach { item ->
            json.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("fileName", item.fileName)
            )
        }
        saveSerialized(json.toString())
    }

    companion object {
        private const val PREFERENCES_NAME = "dos4all-library"
        private const val KEY_GAMES = "games"
    }
}
