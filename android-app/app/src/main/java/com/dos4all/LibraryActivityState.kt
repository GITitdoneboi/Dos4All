package com.dos4all

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal data class LibraryActivityState(
    val favoriteIds: Set<String>,
    val recentIds: List<String>
)

internal class LibraryActivityStateStore(
    private val loadSerialized: () -> String,
    private val saveSerialized: (String) -> Unit
) {
    constructor(context: Context) : this(
        loadSerialized = {
            context.libraryPreferences().getString(KEY_STATE, "{}") ?: "{}"
        },
        saveSerialized = { serialized ->
            check(context.libraryPreferences().edit().putString(KEY_STATE, serialized).commit()) {
                "Could not save library activity"
            }
        }
    )

    fun snapshot(): LibraryActivityState = decode(loadSerialized())

    fun toggleFavorite(id: String): Boolean {
        require(id.isNotBlank()) { "Game ID must not be blank" }
        val state = snapshot()
        val updated = state.favoriteIds.toMutableSet()
        val isFavorite = if (updated.remove(id)) {
            false
        } else {
            updated.add(id)
            true
        }
        save(LibraryActivityState(updated, state.recentIds))
        return isFavorite
    }

    fun recordLaunch(id: String) {
        require(id.isNotBlank()) { "Game ID must not be blank" }
        val state = snapshot()
        save(
            LibraryActivityState(
                favoriteIds = state.favoriteIds,
                recentIds = (listOf(id) + state.recentIds.filterNot { it == id })
                    .take(MAX_RECENT_GAMES)
            )
        )
    }

    private fun save(state: LibraryActivityState) {
        val favorites = JSONArray()
        state.favoriteIds.sorted().forEach(favorites::put)
        val recents = JSONArray()
        state.recentIds.forEach(recents::put)
        saveSerialized(
            JSONObject()
                .put(FAVORITES, favorites)
                .put(RECENTS, recents)
                .toString()
        )
    }

    private fun decode(serialized: String): LibraryActivityState {
        val json = JSONObject(serialized)
        return LibraryActivityState(
            favoriteIds = json.optJSONArray(FAVORITES).toStringSet(),
            recentIds = json.optJSONArray(RECENTS).toStringList()
                .distinct()
                .take(MAX_RECENT_GAMES)
        )
    }

    private fun JSONArray?.toStringSet(): Set<String> =
        this?.toStringList()?.toSet().orEmpty()

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).map { index ->
            getString(index).also { require(it.isNotBlank()) { "Library game ID must not be blank" } }
        }
    }

    companion object {
        private const val KEY_STATE = "activity"
        private const val FAVORITES = "favorites"
        private const val RECENTS = "recents"
        private const val MAX_RECENT_GAMES = 25
    }
}

private const val LIBRARY_PREFERENCES = "dos4all-library"

private fun Context.libraryPreferences() =
    getSharedPreferences(LIBRARY_PREFERENCES, Context.MODE_PRIVATE)
