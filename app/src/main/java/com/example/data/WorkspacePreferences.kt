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
import com.example.model.FileIconSize
import com.example.model.FileListDensity
import com.example.model.FilesTabConfig
import com.example.model.FontScaleOption
import com.example.model.GridColumnOption
import com.example.model.SortOption
import com.example.model.SurfaceStyle
import com.example.model.ThemeConfig
import com.example.model.ThemeMode
import com.example.model.ThemePreset
import com.example.model.ThemeStyle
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
    val quickShelfSizeLocked: Boolean = false,
    val recentTabsHeightDp: Float = 56f,
    val recentTabsSizeLocked: Boolean = false,
    val dragAndDropEnabled: Boolean = false,
    val backgroundFileOpsEnabled: Boolean = true,
    val appLoggingEnabled: Boolean = false,
    val recycleBinEnabled: Boolean = true,
    val pinnedFoldersEnabled: Boolean = true,
    val pinnedFolderPaths: List<String> = emptyList(),
    val storageCleanerEnabled: Boolean = true,
    val fileInspectorEnabled: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val showFolderSizes: Boolean = true,
    val showFileTimestamps: Boolean = false,
    val rootModeEnabled: Boolean = false,
    val lastActiveDriveId: String = "",
    val lastDirByDrive: Map<String, String> = emptyMap(),
    val themeConfig: ThemeConfig = ThemeConfig(),
    val filesTabConfig: FilesTabConfig = FilesTabConfig(),
    val settingsLastSavedAt: Long = 0L,
)

class WorkspacePreferences(private val context: Context) {

    private object Keys {
        val RECENT = stringPreferencesKey("recent_paths_joined")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val SHOW_DRAG_TIP = booleanPreferencesKey("show_drag_tip")
        val SHOW_QUICK_SHELF = booleanPreferencesKey("show_quick_shelf")
        val QUICK_SHELF_HEIGHT_DP = floatPreferencesKey("quick_shelf_height_dp")
        val QUICK_SHELF_SIZE_LOCKED = booleanPreferencesKey("quick_shelf_size_locked")
        val RECENT_TABS_HEIGHT_DP = floatPreferencesKey("recent_tabs_height_dp")
        val RECENT_TABS_SIZE_LOCKED = booleanPreferencesKey("recent_tabs_size_locked")
        val DRAG_AND_DROP_ENABLED = booleanPreferencesKey("drag_and_drop_enabled")
        val BACKGROUND_FILE_OPS_ENABLED = booleanPreferencesKey("background_file_ops_enabled")
        val APP_LOGGING_ENABLED = booleanPreferencesKey("app_logging_enabled")
        val RECYCLE_BIN_ENABLED = booleanPreferencesKey("recycle_bin_enabled")
        val PINNED_FOLDERS_ENABLED = booleanPreferencesKey("pinned_folders_enabled")
        val PINNED_FOLDER_PATHS = stringPreferencesKey("pinned_folder_paths_joined")
        val STORAGE_CLEANER_ENABLED = booleanPreferencesKey("storage_cleaner_enabled")
        val FILE_INSPECTOR_ENABLED = booleanPreferencesKey("file_inspector_enabled")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val SHOW_FOLDER_SIZES = booleanPreferencesKey("show_folder_sizes")
        val SHOW_FILE_TIMESTAMPS = booleanPreferencesKey("show_file_timestamps")
        val ROOT_MODE_ENABLED = booleanPreferencesKey("root_mode_enabled")
        val LAST_ACTIVE_DRIVE_ID = stringPreferencesKey("last_active_drive_id")
        val LAST_DIR_BY_DRIVE = stringPreferencesKey("last_dir_by_drive_joined")

        // Theme customization keys
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val THEME_DYNAMIC_COLOR = booleanPreferencesKey("theme_dynamic_color")
        val THEME_AMOLED_BLACK = booleanPreferencesKey("theme_amoled_black")
        val THEME_CUSTOM_PRIMARY = longPreferencesKey("theme_custom_primary")
        val THEME_CUSTOM_SECONDARY = longPreferencesKey("theme_custom_secondary")
        val THEME_CUSTOM_TERTIARY = longPreferencesKey("theme_custom_tertiary")
        val THEME_USE_CUSTOM_ICON = booleanPreferencesKey("theme_use_custom_icon")
        val THEME_CUSTOM_ICON = longPreferencesKey("theme_custom_icon")
        val THEME_USE_CUSTOM_TEXT = booleanPreferencesKey("theme_use_custom_text")
        val THEME_CUSTOM_TEXT = longPreferencesKey("theme_custom_text")
        val THEME_SURFACE_STYLE = stringPreferencesKey("theme_surface_style")
        val THEME_CORNER_STYLE = stringPreferencesKey("theme_corner_style")
        val THEME_FONT_SCALE = stringPreferencesKey("theme_font_scale")
        val THEME_COMPACT_DENSITY = booleanPreferencesKey("theme_compact_density")
        val SETTINGS_LAST_SAVED_AT = longPreferencesKey("settings_last_saved_at")

        // Files tab customization keys
        val FILES_GRID_COLUMNS = stringPreferencesKey("files_grid_columns")
        val FILES_LIST_DENSITY = stringPreferencesKey("files_list_density")
        val FILES_ICON_SIZE = stringPreferencesKey("files_icon_size")
        val FILES_MAX_NAME_LINES = longPreferencesKey("files_max_name_lines")
        val FILES_SHOW_DRIVE_BAR = booleanPreferencesKey("files_show_drive_bar")
        val FILES_SHOW_BREADCRUMBS = booleanPreferencesKey("files_show_breadcrumbs")
        val FILES_SHOW_SUMMARY_BAR = booleanPreferencesKey("files_show_summary_bar")
        val FILES_SHOW_CATEGORY_BAR = booleanPreferencesKey("files_show_category_bar")
        val FILES_SHOW_ADD_FAB = booleanPreferencesKey("files_show_add_fab")
        val FILES_SHOW_TOOLBAR_SEARCH = booleanPreferencesKey("files_show_toolbar_search")
        val FILES_SHOW_TOOLBAR_VIEW = booleanPreferencesKey("files_show_toolbar_view")
        val FILES_SHOW_TOOLBAR_SORT = booleanPreferencesKey("files_show_toolbar_sort")
        val FILES_SHOW_CHECKBOXES = booleanPreferencesKey("files_show_checkboxes")
        val FILES_SHOW_EXTENSIONS = booleanPreferencesKey("files_show_extensions")
        val FILES_SHOW_TYPE_BADGE = booleanPreferencesKey("files_show_type_badge")
        val FILES_SHOW_SIZES = booleanPreferencesKey("files_show_sizes")
        val FILES_SHOW_THUMBNAILS = booleanPreferencesKey("files_show_thumbnails")
        val FILES_SHOW_BORDERS = booleanPreferencesKey("files_show_borders")
        val FILES_FOLDERS_FIRST = booleanPreferencesKey("files_folders_first")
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
        val pinned = prefs[Keys.PINNED_FOLDER_PATHS]
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        val lastDirs = parseLastDirMap(prefs[Keys.LAST_DIR_BY_DRIVE])

        val themeMode = runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
        val themeStyle = runCatching {
            ThemeStyle.valueOf(prefs[Keys.THEME_STYLE] ?: ThemeStyle.MATERIAL.name)
        }.getOrDefault(ThemeStyle.MATERIAL)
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
            themeStyle = themeStyle,
            preset = themePreset,
            useDynamicColor = prefs[Keys.THEME_DYNAMIC_COLOR] ?: false,
            amoledPureBlack = prefs[Keys.THEME_AMOLED_BLACK] ?: false,
            customPrimaryArgb = prefs[Keys.THEME_CUSTOM_PRIMARY] ?: ThemePreset.COBALT.primaryArgb,
            customSecondaryArgb = prefs[Keys.THEME_CUSTOM_SECONDARY] ?: ThemePreset.COBALT.secondaryArgb,
            customTertiaryArgb = prefs[Keys.THEME_CUSTOM_TERTIARY] ?: ThemePreset.COBALT.tertiaryArgb,
            useCustomIconColor = prefs[Keys.THEME_USE_CUSTOM_ICON] ?: false,
            customIconArgb = prefs[Keys.THEME_CUSTOM_ICON] ?: ThemePreset.COBALT.primaryArgb,
            useCustomTextColor = prefs[Keys.THEME_USE_CUSTOM_TEXT] ?: false,
            customTextArgb = prefs[Keys.THEME_CUSTOM_TEXT] ?: 0xFF141821L,
            surfaceStyle = surfaceStyle,
            cornerStyle = cornerStyle,
            fontScale = fontScale,
            compactListDensity = prefs[Keys.THEME_COMPACT_DENSITY] ?: false,
        )

        val gridColumns = runCatching {
            GridColumnOption.valueOf(prefs[Keys.FILES_GRID_COLUMNS] ?: GridColumnOption.AUTO.name)
        }.getOrDefault(GridColumnOption.AUTO)
        val listDensity = runCatching {
            FileListDensity.valueOf(prefs[Keys.FILES_LIST_DENSITY] ?: FileListDensity.COMFORTABLE.name)
        }.getOrDefault(FileListDensity.COMFORTABLE)
        val iconSize = runCatching {
            FileIconSize.valueOf(prefs[Keys.FILES_ICON_SIZE] ?: FileIconSize.MEDIUM.name)
        }.getOrDefault(FileIconSize.MEDIUM)
        val filesTabConfig = FilesTabConfig(
            gridColumns = gridColumns,
            listDensity = listDensity,
            iconSize = iconSize,
            maxNameLines = (prefs[Keys.FILES_MAX_NAME_LINES] ?: 1L).toInt().coerceIn(1, 2),
            showDriveBar = prefs[Keys.FILES_SHOW_DRIVE_BAR] ?: true,
            showBreadcrumbs = prefs[Keys.FILES_SHOW_BREADCRUMBS] ?: true,
            showFolderSummaryBar = prefs[Keys.FILES_SHOW_SUMMARY_BAR] ?: false,
            showCategoryFilterBar = prefs[Keys.FILES_SHOW_CATEGORY_BAR] ?: false,
            showAddFab = prefs[Keys.FILES_SHOW_ADD_FAB] ?: true,
            showToolbarSearch = prefs[Keys.FILES_SHOW_TOOLBAR_SEARCH] ?: true,
            showToolbarViewToggle = prefs[Keys.FILES_SHOW_TOOLBAR_VIEW] ?: true,
            showToolbarSort = prefs[Keys.FILES_SHOW_TOOLBAR_SORT] ?: true,
            showSelectionCheckboxes = prefs[Keys.FILES_SHOW_CHECKBOXES] ?: false,
            showFileExtensions = prefs[Keys.FILES_SHOW_EXTENSIONS] ?: true,
            showFileTypeBadge = prefs[Keys.FILES_SHOW_TYPE_BADGE] ?: true,
            showFileSizes = prefs[Keys.FILES_SHOW_SIZES] ?: true,
            showImageThumbnails = prefs[Keys.FILES_SHOW_THUMBNAILS] ?: true,
            showItemBorders = prefs[Keys.FILES_SHOW_BORDERS] ?: true,
            foldersFirst = prefs[Keys.FILES_FOLDERS_FIRST] ?: true,
        )

        UserPrefsState(
            recentPaths = recents,
            viewMode = viewMode,
            sortOption = sortOption,
            showDragTip = prefs[Keys.SHOW_DRAG_TIP] ?: true,
            showQuickShelf = prefs[Keys.SHOW_QUICK_SHELF] ?: true,
            quickShelfHeightDp = (prefs[Keys.QUICK_SHELF_HEIGHT_DP] ?: 64f).coerceIn(52f, 280f),
            quickShelfSizeLocked = prefs[Keys.QUICK_SHELF_SIZE_LOCKED] ?: false,
            recentTabsHeightDp = (prefs[Keys.RECENT_TABS_HEIGHT_DP] ?: 56f).coerceIn(48f, 240f),
            recentTabsSizeLocked = prefs[Keys.RECENT_TABS_SIZE_LOCKED] ?: false,
            dragAndDropEnabled = prefs[Keys.DRAG_AND_DROP_ENABLED] ?: false,
            backgroundFileOpsEnabled = prefs[Keys.BACKGROUND_FILE_OPS_ENABLED] ?: true,
            appLoggingEnabled = prefs[Keys.APP_LOGGING_ENABLED] ?: false,
            recycleBinEnabled = prefs[Keys.RECYCLE_BIN_ENABLED] ?: true,
            pinnedFoldersEnabled = prefs[Keys.PINNED_FOLDERS_ENABLED] ?: true,
            pinnedFolderPaths = pinned,
            storageCleanerEnabled = prefs[Keys.STORAGE_CLEANER_ENABLED] ?: true,
            fileInspectorEnabled = prefs[Keys.FILE_INSPECTOR_ENABLED] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN_FILES] ?: false,
            showFolderSizes = prefs[Keys.SHOW_FOLDER_SIZES] ?: true,
            showFileTimestamps = prefs[Keys.SHOW_FILE_TIMESTAMPS] ?: false,
            rootModeEnabled = prefs[Keys.ROOT_MODE_ENABLED] ?: false,
            lastActiveDriveId = prefs[Keys.LAST_ACTIVE_DRIVE_ID].orEmpty(),
            lastDirByDrive = lastDirs,
            themeConfig = themeConfig,
            filesTabConfig = filesTabConfig,
            settingsLastSavedAt = prefs[Keys.SETTINGS_LAST_SAVED_AT] ?: 0L,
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

            val updatedPinned = (prefs[Keys.PINNED_FOLDER_PATHS]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList())
                .map { old -> remapSinglePath(old, map) }
                .distinct()
            prefs[Keys.PINNED_FOLDER_PATHS] = updatedPinned.joinToString("\n")

            val updatedLastDirs = parseLastDirMap(prefs[Keys.LAST_DIR_BY_DRIVE])
                .mapValues { (_, oldPath) -> remapSinglePath(oldPath, map) }
            if (updatedLastDirs.isNotEmpty()) {
                prefs[Keys.LAST_DIR_BY_DRIVE] = serializeLastDirMap(updatedLastDirs)
            }
        }
    }

    private fun parseLastDirMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.lineSequence().forEach { line ->
            val tabIdx = line.indexOf('\t')
            if (tabIdx > 0 && tabIdx < line.lastIndex) {
                val driveId = line.substring(0, tabIdx).trim()
                val path = line.substring(tabIdx + 1).trim()
                if (driveId.isNotEmpty() && path.isNotEmpty()) {
                    result[driveId] = path
                }
            }
        }
        return result
    }

    private fun serializeLastDirMap(map: Map<String, String>): String {
        return map.entries.joinToString("\n") { (driveId, path) ->
            "${driveId.replace("\t", "").replace("\n", "")}\t${path.replace("\n", "")}"
        }
    }

    suspend fun saveLastLocation(driveId: String, dirPath: String) {
        val cleanDrive = driveId.trim()
        val cleanPath = dirPath.trim()
        if (cleanDrive.isEmpty() || cleanPath.isEmpty()) return
        context.folioDataStore.edit { prefs ->
            prefs[Keys.LAST_ACTIVE_DRIVE_ID] = cleanDrive
            val map = parseLastDirMap(prefs[Keys.LAST_DIR_BY_DRIVE]).toMutableMap()
            map[cleanDrive] = cleanPath
            prefs[Keys.LAST_DIR_BY_DRIVE] = serializeLastDirMap(map)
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

    suspend fun setQuickShelfSizeLocked(locked: Boolean) {
        context.folioDataStore.edit { it[Keys.QUICK_SHELF_SIZE_LOCKED] = locked }
    }

    suspend fun setRecentTabsHeightDp(heightDp: Float) {
        context.folioDataStore.edit { it[Keys.RECENT_TABS_HEIGHT_DP] = heightDp.coerceIn(48f, 240f) }
    }

    suspend fun setRecentTabsSizeLocked(locked: Boolean) {
        context.folioDataStore.edit { it[Keys.RECENT_TABS_SIZE_LOCKED] = locked }
    }

    suspend fun setDragAndDropEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.DRAG_AND_DROP_ENABLED] = enabled }
    }

    suspend fun setBackgroundFileOpsEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.BACKGROUND_FILE_OPS_ENABLED] = enabled }
    }

    suspend fun setAppLoggingEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.APP_LOGGING_ENABLED] = enabled }
    }

    suspend fun setRecycleBinEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.RECYCLE_BIN_ENABLED] = enabled }
    }

    suspend fun setPinnedFoldersEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.PINNED_FOLDERS_ENABLED] = enabled }
    }

    suspend fun togglePinnedFolder(path: String): Boolean {
        var nowPinned = false
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_FOLDER_PATHS]
                ?.split("\n")
                ?.filter { it.isNotBlank() }
                ?.toMutableList()
                ?: mutableListOf()
            if (path in current) {
                current.removeAll { it == path }
                nowPinned = false
            } else {
                current.add(0, path)
                nowPinned = true
            }
            prefs[Keys.PINNED_FOLDER_PATHS] = current.take(24).joinToString("\n")
        }
        return nowPinned
    }

    suspend fun setStorageCleanerEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.STORAGE_CLEANER_ENABLED] = enabled }
    }

    suspend fun setFileInspectorEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.FILE_INSPECTOR_ENABLED] = enabled }
    }

    suspend fun setShowHiddenFiles(show: Boolean) {
        context.folioDataStore.edit { it[Keys.SHOW_HIDDEN_FILES] = show }
    }

    suspend fun setShowFolderSizes(show: Boolean) {
        context.folioDataStore.edit { it[Keys.SHOW_FOLDER_SIZES] = show }
    }

    suspend fun setShowFileTimestamps(show: Boolean) {
        context.folioDataStore.edit { it[Keys.SHOW_FILE_TIMESTAMPS] = show }
    }

    suspend fun setRootModeEnabled(enabled: Boolean) {
        context.folioDataStore.edit { it[Keys.ROOT_MODE_ENABLED] = enabled }
    }

    suspend fun saveThemeConfig(config: ThemeConfig) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = config.themeMode.name
            prefs[Keys.THEME_STYLE] = config.themeStyle.name
            prefs[Keys.THEME_PRESET] = config.preset.name
            prefs[Keys.THEME_DYNAMIC_COLOR] = config.useDynamicColor
            prefs[Keys.THEME_AMOLED_BLACK] = config.amoledPureBlack
            prefs[Keys.THEME_CUSTOM_PRIMARY] = config.customPrimaryArgb
            prefs[Keys.THEME_CUSTOM_SECONDARY] = config.customSecondaryArgb
            prefs[Keys.THEME_CUSTOM_TERTIARY] = config.customTertiaryArgb
            prefs[Keys.THEME_USE_CUSTOM_ICON] = config.useCustomIconColor
            prefs[Keys.THEME_CUSTOM_ICON] = config.customIconArgb
            prefs[Keys.THEME_USE_CUSTOM_TEXT] = config.useCustomTextColor
            prefs[Keys.THEME_CUSTOM_TEXT] = config.customTextArgb
            prefs[Keys.THEME_SURFACE_STYLE] = config.surfaceStyle.name
            prefs[Keys.THEME_CORNER_STYLE] = config.cornerStyle.name
            prefs[Keys.THEME_FONT_SCALE] = config.fontScale.name
            prefs[Keys.THEME_COMPACT_DENSITY] = config.compactListDensity
        }
    }

    suspend fun saveFilesTabConfig(config: FilesTabConfig) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.FILES_GRID_COLUMNS] = config.gridColumns.name
            prefs[Keys.FILES_LIST_DENSITY] = config.listDensity.name
            prefs[Keys.FILES_ICON_SIZE] = config.iconSize.name
            prefs[Keys.FILES_MAX_NAME_LINES] = config.maxNameLines.coerceIn(1, 2).toLong()
            prefs[Keys.FILES_SHOW_DRIVE_BAR] = config.showDriveBar
            prefs[Keys.FILES_SHOW_BREADCRUMBS] = config.showBreadcrumbs
            prefs[Keys.FILES_SHOW_SUMMARY_BAR] = config.showFolderSummaryBar
            prefs[Keys.FILES_SHOW_CATEGORY_BAR] = config.showCategoryFilterBar
            prefs[Keys.FILES_SHOW_ADD_FAB] = config.showAddFab
            prefs[Keys.FILES_SHOW_TOOLBAR_SEARCH] = config.showToolbarSearch
            prefs[Keys.FILES_SHOW_TOOLBAR_VIEW] = config.showToolbarViewToggle
            prefs[Keys.FILES_SHOW_TOOLBAR_SORT] = config.showToolbarSort
            prefs[Keys.FILES_SHOW_CHECKBOXES] = config.showSelectionCheckboxes
            prefs[Keys.FILES_SHOW_EXTENSIONS] = config.showFileExtensions
            prefs[Keys.FILES_SHOW_TYPE_BADGE] = config.showFileTypeBadge
            prefs[Keys.FILES_SHOW_SIZES] = config.showFileSizes
            prefs[Keys.FILES_SHOW_THUMBNAILS] = config.showImageThumbnails
            prefs[Keys.FILES_SHOW_BORDERS] = config.showItemBorders
            prefs[Keys.FILES_FOLDERS_FIRST] = config.foldersFirst
        }
    }

    /**
     * Atomically commits every app preference (general, layout, Theme Studio, and Files Tab)
     * into DataStore along with the saved timestamp.
     */
    suspend fun saveAllSettings(state: UserPrefsState, savedAtMs: Long) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.VIEW_MODE] = state.viewMode.name
            prefs[Keys.SORT_OPTION] = state.sortOption.name
            prefs[Keys.SHOW_DRAG_TIP] = state.showDragTip
            prefs[Keys.SHOW_QUICK_SHELF] = state.showQuickShelf
            prefs[Keys.QUICK_SHELF_HEIGHT_DP] = state.quickShelfHeightDp.coerceIn(52f, 280f)
            prefs[Keys.QUICK_SHELF_SIZE_LOCKED] = state.quickShelfSizeLocked
            prefs[Keys.RECENT_TABS_HEIGHT_DP] = state.recentTabsHeightDp.coerceIn(48f, 240f)
            prefs[Keys.RECENT_TABS_SIZE_LOCKED] = state.recentTabsSizeLocked
            prefs[Keys.DRAG_AND_DROP_ENABLED] = state.dragAndDropEnabled
            prefs[Keys.BACKGROUND_FILE_OPS_ENABLED] = state.backgroundFileOpsEnabled
            prefs[Keys.APP_LOGGING_ENABLED] = state.appLoggingEnabled
            prefs[Keys.RECYCLE_BIN_ENABLED] = state.recycleBinEnabled
            prefs[Keys.PINNED_FOLDERS_ENABLED] = state.pinnedFoldersEnabled
            prefs[Keys.PINNED_FOLDER_PATHS] = state.pinnedFolderPaths.take(24).joinToString("\n")
            prefs[Keys.STORAGE_CLEANER_ENABLED] = state.storageCleanerEnabled
            prefs[Keys.FILE_INSPECTOR_ENABLED] = state.fileInspectorEnabled
            prefs[Keys.SHOW_HIDDEN_FILES] = state.showHiddenFiles
            prefs[Keys.SHOW_FOLDER_SIZES] = state.showFolderSizes
            prefs[Keys.SHOW_FILE_TIMESTAMPS] = state.showFileTimestamps
            prefs[Keys.ROOT_MODE_ENABLED] = state.rootModeEnabled

            val theme = state.themeConfig
            prefs[Keys.THEME_MODE] = theme.themeMode.name
            prefs[Keys.THEME_STYLE] = theme.themeStyle.name
            prefs[Keys.THEME_PRESET] = theme.preset.name
            prefs[Keys.THEME_DYNAMIC_COLOR] = theme.useDynamicColor
            prefs[Keys.THEME_AMOLED_BLACK] = theme.amoledPureBlack
            prefs[Keys.THEME_CUSTOM_PRIMARY] = theme.customPrimaryArgb
            prefs[Keys.THEME_CUSTOM_SECONDARY] = theme.customSecondaryArgb
            prefs[Keys.THEME_CUSTOM_TERTIARY] = theme.customTertiaryArgb
            prefs[Keys.THEME_USE_CUSTOM_ICON] = theme.useCustomIconColor
            prefs[Keys.THEME_CUSTOM_ICON] = theme.customIconArgb
            prefs[Keys.THEME_USE_CUSTOM_TEXT] = theme.useCustomTextColor
            prefs[Keys.THEME_CUSTOM_TEXT] = theme.customTextArgb
            prefs[Keys.THEME_SURFACE_STYLE] = theme.surfaceStyle.name
            prefs[Keys.THEME_CORNER_STYLE] = theme.cornerStyle.name
            prefs[Keys.THEME_FONT_SCALE] = theme.fontScale.name
            prefs[Keys.THEME_COMPACT_DENSITY] = theme.compactListDensity

            val files = state.filesTabConfig
            prefs[Keys.FILES_GRID_COLUMNS] = files.gridColumns.name
            prefs[Keys.FILES_LIST_DENSITY] = files.listDensity.name
            prefs[Keys.FILES_ICON_SIZE] = files.iconSize.name
            prefs[Keys.FILES_MAX_NAME_LINES] = files.maxNameLines.coerceIn(1, 2).toLong()
            prefs[Keys.FILES_SHOW_DRIVE_BAR] = files.showDriveBar
            prefs[Keys.FILES_SHOW_BREADCRUMBS] = files.showBreadcrumbs
            prefs[Keys.FILES_SHOW_SUMMARY_BAR] = files.showFolderSummaryBar
            prefs[Keys.FILES_SHOW_CATEGORY_BAR] = files.showCategoryFilterBar
            prefs[Keys.FILES_SHOW_ADD_FAB] = files.showAddFab
            prefs[Keys.FILES_SHOW_TOOLBAR_SEARCH] = files.showToolbarSearch
            prefs[Keys.FILES_SHOW_TOOLBAR_VIEW] = files.showToolbarViewToggle
            prefs[Keys.FILES_SHOW_TOOLBAR_SORT] = files.showToolbarSort
            prefs[Keys.FILES_SHOW_CHECKBOXES] = files.showSelectionCheckboxes
            prefs[Keys.FILES_SHOW_EXTENSIONS] = files.showFileExtensions
            prefs[Keys.FILES_SHOW_TYPE_BADGE] = files.showFileTypeBadge
            prefs[Keys.FILES_SHOW_SIZES] = files.showFileSizes
            prefs[Keys.FILES_SHOW_THUMBNAILS] = files.showImageThumbnails
            prefs[Keys.FILES_SHOW_BORDERS] = files.showItemBorders
            prefs[Keys.FILES_FOLDERS_FIRST] = files.foldersFirst

            prefs[Keys.SETTINGS_LAST_SAVED_AT] = savedAtMs
        }
    }
}
