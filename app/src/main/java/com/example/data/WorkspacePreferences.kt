package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.CornerStyle
import com.example.model.FontScaleOption
import com.example.model.SortOption
import com.example.model.SurfaceStyle
import com.example.model.ThemeConfig
import com.example.model.ThemeMode
import com.example.model.ThemePreset
import com.example.model.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore: DataStore<Preferences> by preferencesDataStore(name = "folio_prefs")

data class UserPrefsState(
    val recentPaths: List<String> = emptyList(),
    val viewMode: ViewMode = ViewMode.LIST,
    val sortOption: SortOption = SortOption.NAME_ASC,
    val showDragTip: Boolean = true,
    val showQuickShelf: Boolean = true,
    val quickShelfHeightDp: Float = 64f,
    val recentTabsHeightDp: Float = 56f,
    val dragAndDropEnabled: Boolean = true,
    val appLoggingEnabled: Boolean = false,
    val recycleBinEnabled: Boolean = true,
    val themeConfig: ThemeConfig = ThemeConfig(),
)

class WorkspacePreferences(private val context: Context) {

    private object Keys {
        val RECENT = stringPreferencesKey("recent_paths_joined")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val SHOW_DRAG_TIP = booleanPreferencesKey("show_drag_tip")
        val SHOW_QUICK_SHELF = booleanPreferencesKey("show_quick_shelf")
        val QUICK_SHELF_HEIGHT_DP = floatPreferencesKey("quick_shelf_height_dp")
        val RECENT_TABS_HEIGHT_DP = floatPreferencesKey("recent_tabs_height_dp")
        val DRAG_AND_DROP_ENABLED = booleanPreferencesKey("drag_and_drop_enabled")
        val APP_LOGGING_ENABLED = booleanPreferencesKey("app_logging_enabled")
        val RECYCLE_BIN_ENABLED = booleanPreferencesKey("recycle_bin_enabled")

        // Theme customization keys
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val THEME_DYNAMIC_COLOR = booleanPreferencesKey("theme_dynamic_color")
        val THEME_AMOLED_BLACK = booleanPreferencesKey("theme_amoled_black")
        val THEME_CUSTOM_PRIMARY = longPreferencesKey("theme_custom_primary")
        val THEME_CUSTOM_SECONDARY = longPreferencesKey("theme_custom_secondary")
        val THEME_CUSTOM_TERTIARY = longPreferencesKey("theme_custom_tertiary")
        val THEME_SURFACE_STYLE = stringPreferencesKey("theme_surface_style")
        val THEME_CORNER_STYLE = stringPreferencesKey("theme_corner_style")
        val THEME_FONT_SCALE = stringPreferencesKey("theme_font_scale")
        val THEME_COMPACT_DENSITY = booleanPreferencesKey("theme_compact_density")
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

        val themeMode = runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        val themePreset = runCatching {
            ThemePreset.valueOf(prefs[Keys.THEME_PRESET] ?: ThemePreset.COBALT.name)
        }.getOrDefault(ThemePreset.COBALT)
        val surfaceStyle = runCatching {
            SurfaceStyle.valueOf(prefs[Keys.THEME_SURFACE_STYLE] ?: SurfaceStyle.WARM_PAPER.name)
        }.getOrDefault(SurfaceStyle.WARM_PAPER)
        val cornerStyle = runCatching {
            CornerStyle.valueOf(prefs[Keys.THEME_CORNER_STYLE] ?: CornerStyle.BALANCED.name)
        }.getOrDefault(CornerStyle.BALANCED)
        val fontScale = runCatching {
            FontScaleOption.valueOf(prefs[Keys.THEME_FONT_SCALE] ?: FontScaleOption.STANDARD.name)
        }.getOrDefault(FontScaleOption.STANDARD)

        val themeConfig = ThemeConfig(
            themeMode = themeMode,
            preset = themePreset,
            useDynamicColor = prefs[Keys.THEME_DYNAMIC_COLOR] ?: false,
            amoledPureBlack = prefs[Keys.THEME_AMOLED_BLACK] ?: false,
            customPrimaryArgb = prefs[Keys.THEME_CUSTOM_PRIMARY] ?: ThemePreset.COBALT.primaryArgb,
            customSecondaryArgb = prefs[Keys.THEME_CUSTOM_SECONDARY] ?: ThemePreset.COBALT.secondaryArgb,
            customTertiaryArgb = prefs[Keys.THEME_CUSTOM_TERTIARY] ?: ThemePreset.COBALT.tertiaryArgb,
            surfaceStyle = surfaceStyle,
            cornerStyle = cornerStyle,
            fontScale = fontScale,
            compactListDensity = prefs[Keys.THEME_COMPACT_DENSITY] ?: false,
        )

        UserPrefsState(
            recentPaths = recents,
            viewMode = viewMode,
            sortOption = sortOption,
            showDragTip = prefs[Keys.SHOW_DRAG_TIP] ?: true,
            showQuickShelf = prefs[Keys.SHOW_QUICK_SHELF] ?: true,
            quickShelfHeightDp = (prefs[Keys.QUICK_SHELF_HEIGHT_DP] ?: 64f).coerceIn(52f, 280f),
            recentTabsHeightDp = (prefs[Keys.RECENT_TABS_HEIGHT_DP] ?: 56f).coerceIn(48f, 240f),
            dragAndDropEnabled = prefs[Keys.DRAG_AND_DROP_ENABLED] ?: true,
            appLoggingEnabled = prefs[Keys.APP_LOGGING_ENABLED] ?: false,
            recycleBinEnabled = prefs[Keys.RECYCLE_BIN_ENABLED] ?: true,
            themeConfig = themeConfig,
        )
    }

    suspend fun remapPaths(remappings: List<Pair<String, String>>) {
        if (remappings.isEmpty()) return
        context.folioDataStore.edit { prefs ->
            val map = remappings.toMap()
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

    suspend fun recordRecentOpen(path: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT]?.split("\n")?.filter { it.isNotBlank() }?.toMutableList()
                ?: mutableListOf()
            current.remove(path)
            current.add(0, path)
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

    suspend fun setQuickShelfHeightDp(heightDp: Float) {
        context.folioDataStore.edit { it[Keys.QUICK_SHELF_HEIGHT_DP] = heightDp.coerceIn(52f, 280f) }
    }

    suspend fun setRecentTabsHeightDp(heightDp: Float) {
        context.folioDataStore.edit { it[Keys.RECENT_TABS_HEIGHT_DP] = heightDp.coerceIn(48f, 240f) }
    }

    suspend fun setDragAndDropEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.DRAG_AND_DROP_ENABLED] = enabled }
    }

    suspend fun setAppLoggingEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.APP_LOGGING_ENABLED] = enabled }
    }

    suspend fun setRecycleBinEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.RECYCLE_BIN_ENABLED] = enabled }
    }

    suspend fun saveThemeConfig(config: ThemeConfig) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = config.themeMode.name
            prefs[Keys.THEME_PRESET] = config.preset.name
            prefs[Keys.THEME_DYNAMIC_COLOR] = config.useDynamicColor
            prefs[Keys.THEME_AMOLED_BLACK] = config.amoledPureBlack
            prefs[Keys.THEME_CUSTOM_PRIMARY] = config.customPrimaryArgb
            prefs[Keys.THEME_CUSTOM_SECONDARY] = config.customSecondaryArgb
            prefs[Keys.THEME_CUSTOM_TERTIARY] = config.customTertiaryArgb
            prefs[Keys.THEME_SURFACE_STYLE] = config.surfaceStyle.name
            prefs[Keys.THEME_CORNER_STYLE] = config.cornerStyle.name
            prefs[Keys.THEME_FONT_SCALE] = config.fontScale.name
            prefs[Keys.THEME_COMPACT_DENSITY] = config.compactListDensity
        }
    }
}
