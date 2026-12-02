package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.SortOption
import com.example.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_prefs")

data class UserPrefsState(
    val starredRelativePaths: Set<String> = emptySet(),
    val recentRelativePaths: List<String> = emptyList(),
    val mountedTreeUris: Set<String> = emptySet(),
    val viewMode: ViewMode = ViewMode.LIST,
    val sortOption: SortOption = SortOption.NAME_ASC,
    val showDragTip: Boolean = true,
    val showQuickShelf: Boolean = true,
)

class WorkspacePreferences(private val context: Context) {

    private object Keys {
        val STARRED = stringSetPreferencesKey("starred_paths")
        val RECENT = stringPreferencesKey("recent_paths_joined")
        val MOUNTED_TREES = stringSetPreferencesKey("mounted_tree_uris")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val SHOW_DRAG_TIP = booleanPreferencesKey("show_drag_tip")
        val SHOW_QUICK_SHELF = booleanPreferencesKey("show_quick_shelf")
    }

    val prefsFlow: Flow<UserPrefsState> = context.folioDataStore.data.map { prefs ->
        val viewMode = runCatching {
            ViewMode.valueOf(prefs[Keys.VIEW_MODE] ?: ViewMode.LIST.name)
        }.getOrDefault(ViewMode.LIST)
        val sortOption = runCatching {
            SortOption.valueOf(prefs[Keys.SORT_OPTION] ?: SortOption.NAME_ASC.name)
        }.getOrDefault(SortOption.NAME_ASC)
        val recents = prefs[Keys.RECENT]
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?: emptyList()

        UserPrefsState(
            starredRelativePaths = prefs[Keys.STARRED] ?: emptySet(),
            recentRelativePaths = recents,
            mountedTreeUris = prefs[Keys.MOUNTED_TREES] ?: emptySet(),
            viewMode = viewMode,
            sortOption = sortOption,
            showDragTip = prefs[Keys.SHOW_DRAG_TIP] ?: true,
            showQuickShelf = prefs[Keys.SHOW_QUICK_SHELF] ?: true,
        )
    }

    suspend fun addMountedTreeUri(treeUri: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.MOUNTED_TREES]?.toMutableSet() ?: mutableSetOf()
            current.add(treeUri)
            prefs[Keys.MOUNTED_TREES] = current
        }
    }

    suspend fun removeMountedTreeUri(treeUri: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.MOUNTED_TREES]?.toMutableSet() ?: mutableSetOf()
            current.remove(treeUri)
            prefs[Keys.MOUNTED_TREES] = current
        }
    }

    suspend fun setStarred(keys: Collection<String>, starred: Boolean) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.STARRED]?.toMutableSet() ?: mutableSetOf()
            if (starred) current.addAll(keys) else current.removeAll(keys.toSet())
            prefs[Keys.STARRED] = current
        }
    }

    suspend fun remapPaths(remappings: List<Pair<String, String>>) {
        if (remappings.isEmpty()) return
        context.folioDataStore.edit { prefs ->
            val map = remappings.toMap()
            val updatedStars = (prefs[Keys.STARRED] ?: emptySet()).map { old ->
                remapSinglePath(old, map)
            }.toSet()
            prefs[Keys.STARRED] = updatedStars

            val updatedRecents = (prefs[Keys.RECENT]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList())
                .map { old -> remapSinglePath(old, map) }
                .distinct()
            prefs[Keys.RECENT] = updatedRecents.joinToString("\n")
        }
    }

    private fun remapSinglePath(path: String, map: Map<String, String>): String {
        map[path]?.let { return it }
        for ((oldPrefix, newPrefix) in map) {
            if (path.startsWith("$oldPrefix/")) {
                return newPrefix + path.removePrefix(oldPrefix)
            }
        }
        return path
    }

    suspend fun recordRecentOpen(key: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT]?.split("\n")?.filter { it.isNotBlank() }?.toMutableList()
                ?: mutableListOf()
            current.remove(key)
            current.add(0, key)
            prefs[Keys.RECENT] = current.take(40).joinToString("\n")
        }
    }

    suspend fun setViewMode(mode: ViewMode) {
        context.folioDataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    }

    suspend fun setSortOption(option: SortOption) {
        context.folioDataStore.edit { it[Keys.SORT_OPTION] = option.name }
    }

    suspend fun dismissDragTip() {
        context.folioDataStore.edit { it[Keys.SHOW_DRAG_TIP] = false }
    }

    suspend fun setShowQuickShelf(show: Boolean) {
        context.folioDataStore.edit { it[Keys.SHOW_QUICK_SHELF] = show }
    }
}
