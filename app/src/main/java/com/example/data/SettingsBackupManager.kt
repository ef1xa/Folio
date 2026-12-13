package com.example.data

import android.content.Context
import android.net.Uri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Serializes, snapshots, exports, and imports the complete Folio settings configuration
 * (Theme Studio, Files Tab customization, navigation, safety tools, and preferences) as JSON.
 */
class SettingsBackupManager(private val context: Context) {

    private val snapshotFile: File
        get() = File(context.filesDir, SNAPSHOT_FILENAME)

    fun hasSavedSnapshot(): Boolean = snapshotFile.exists() && snapshotFile.length() > 2L

    suspend fun saveLocalSnapshot(state: UserPrefsState, savedAtMs: Long): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = encodeToJson(state, savedAtMs)
                val target = snapshotFile
                val tmp = File(context.filesDir, "$SNAPSHOT_FILENAME.tmp")
                tmp.writeText(json, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(json, Charsets.UTF_8)
                    tmp.delete()
                }
                target
            }
        }

    suspend fun loadLocalSnapshot(): Result<UserPrefsState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = snapshotFile
                check(file.exists()) { "No saved settings snapshot found yet." }
                decodeFromJson(file.readText(Charsets.UTF_8))
            }
        }

    suspend fun exportToUri(uri: Uri, state: UserPrefsState, savedAtMs: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = encodeToJson(state, savedAtMs)
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("Unable to open destination file for writing.")
            }
        }

    suspend fun importFromUri(uri: Uri): Result<UserPrefsState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Unable to read selected settings file.")
                decodeFromJson(raw)
            }
        }

    fun encodeToJson(state: UserPrefsState, savedAtMs: Long): String {
        val root = JSONObject().apply {
            put("app", "Folio")
            put("schemaVersion", SCHEMA_VERSION)
            put("savedAtMs", savedAtMs)

            put("general", JSONObject().apply {
                put("viewMode", state.viewMode.name)
                put("sortOption", state.sortOption.name)
                put("showDragTip", state.showDragTip)
                put("showQuickShelf", state.showQuickShelf)
                put("quickShelfHeightDp", state.quickShelfHeightDp.toDouble())
                put("quickShelfSizeLocked", state.quickShelfSizeLocked)
                put("recentTabsHeightDp", state.recentTabsHeightDp.toDouble())
                put("recentTabsSizeLocked", state.recentTabsSizeLocked)
                put("dragAndDropEnabled", state.dragAndDropEnabled)
                put("appLoggingEnabled", state.appLoggingEnabled)
                put("recycleBinEnabled", state.recycleBinEnabled)
                put("pinnedFoldersEnabled", state.pinnedFoldersEnabled)
                put("pinnedFolderPaths", JSONArray(state.pinnedFolderPaths))
                put("storageCleanerEnabled", state.storageCleanerEnabled)
                put("fileInspectorEnabled", state.fileInspectorEnabled)
                put("showHiddenFiles", state.showHiddenFiles)
                put("showFolderSizes", state.showFolderSizes)
                put("showFileTimestamps", state.showFileTimestamps)
                put("rootModeEnabled", state.rootModeEnabled)
            })

            val theme = state.themeConfig
            put("theme", JSONObject().apply {
                put("themeMode", theme.themeMode.name)
                put("themeStyle", theme.themeStyle.name)
                put("preset", theme.preset.name)
                put("useDynamicColor", theme.useDynamicColor)
                put("amoledPureBlack", theme.amoledPureBlack)
                put("customPrimaryArgb", theme.customPrimaryArgb)
                put("customSecondaryArgb", theme.customSecondaryArgb)
                put("customTertiaryArgb", theme.customTertiaryArgb)
                put("useCustomIconColor", theme.useCustomIconColor)
                put("customIconArgb", theme.customIconArgb)
                put("useCustomTextColor", theme.useCustomTextColor)
                put("customTextArgb", theme.customTextArgb)
                put("surfaceStyle", theme.surfaceStyle.name)
                put("cornerStyle", theme.cornerStyle.name)
                put("fontScale", theme.fontScale.name)
                put("compactListDensity", theme.compactListDensity)
            })

            val files = state.filesTabConfig
            put("filesTab", JSONObject().apply {
                put("gridColumns", files.gridColumns.name)
                put("listDensity", files.listDensity.name)
                put("iconSize", files.iconSize.name)
                put("maxNameLines", files.maxNameLines)
                put("showDriveBar", files.showDriveBar)
                put("showBreadcrumbs", files.showBreadcrumbs)
                put("showFolderSummaryBar", files.showFolderSummaryBar)
                put("showCategoryFilterBar", files.showCategoryFilterBar)
                put("showAddFab", files.showAddFab)
                put("showToolbarSearch", files.showToolbarSearch)
                put("showToolbarViewToggle", files.showToolbarViewToggle)
                put("showToolbarSort", files.showToolbarSort)
                put("showSelectionCheckboxes", files.showSelectionCheckboxes)
                put("showFileExtensions", files.showFileExtensions)
                put("showFileTypeBadge", files.showFileTypeBadge)
                put("showFileSizes", files.showFileSizes)
                put("showImageThumbnails", files.showImageThumbnails)
                put("showItemBorders", files.showItemBorders)
                put("foldersFirst", files.foldersFirst)
            })
        }
        return root.toString(2)
    }

    fun decodeFromJson(rawJson: String): UserPrefsState {
        val root = JSONObject(rawJson)
        val defaults = UserPrefsState()
        val general = root.optJSONObject("general") ?: JSONObject()
        val themeObj = root.optJSONObject("theme") ?: JSONObject()
        val filesObj = root.optJSONObject("filesTab") ?: JSONObject()

        val pinnedArray = general.optJSONArray("pinnedFolderPaths")
        val pinnedPaths = buildList {
            if (pinnedArray != null) {
                for (i in 0 until pinnedArray.length()) {
                    val path = pinnedArray.optString(i, "").trim()
                    if (path.isNotEmpty()) add(path)
                }
            }
        }

        val themeDefaults = defaults.themeConfig
        val themeConfig = ThemeConfig(
            themeMode = parseEnum(themeObj.optString("themeMode"), themeDefaults.themeMode),
            themeStyle = parseEnum(themeObj.optString("themeStyle"), themeDefaults.themeStyle),
            preset = parseEnum(themeObj.optString("preset"), themeDefaults.preset),
            useDynamicColor = themeObj.optBoolean("useDynamicColor", themeDefaults.useDynamicColor),
            amoledPureBlack = themeObj.optBoolean("amoledPureBlack", themeDefaults.amoledPureBlack),
            customPrimaryArgb = themeObj.optLong("customPrimaryArgb", themeDefaults.customPrimaryArgb),
            customSecondaryArgb = themeObj.optLong("customSecondaryArgb", themeDefaults.customSecondaryArgb),
            customTertiaryArgb = themeObj.optLong("customTertiaryArgb", themeDefaults.customTertiaryArgb),
            useCustomIconColor = themeObj.optBoolean("useCustomIconColor", themeDefaults.useCustomIconColor),
            customIconArgb = themeObj.optLong("customIconArgb", themeDefaults.customIconArgb),
            useCustomTextColor = themeObj.optBoolean("useCustomTextColor", themeDefaults.useCustomTextColor),
            customTextArgb = themeObj.optLong("customTextArgb", themeDefaults.customTextArgb),
            surfaceStyle = parseEnum(themeObj.optString("surfaceStyle"), themeDefaults.surfaceStyle),
            cornerStyle = parseEnum(themeObj.optString("cornerStyle"), themeDefaults.cornerStyle),
            fontScale = parseEnum(themeObj.optString("fontScale"), themeDefaults.fontScale),
            compactListDensity = themeObj.optBoolean("compactListDensity", themeDefaults.compactListDensity),
        )

        val filesDefaults = defaults.filesTabConfig
        val filesTabConfig = FilesTabConfig(
            gridColumns = parseEnum(filesObj.optString("gridColumns"), filesDefaults.gridColumns),
            listDensity = parseEnum(filesObj.optString("listDensity"), filesDefaults.listDensity),
            iconSize = parseEnum(filesObj.optString("iconSize"), filesDefaults.iconSize),
            maxNameLines = filesObj.optInt("maxNameLines", filesDefaults.maxNameLines).coerceIn(1, 2),
            showDriveBar = filesObj.optBoolean("showDriveBar", filesDefaults.showDriveBar),
            showBreadcrumbs = filesObj.optBoolean("showBreadcrumbs", filesDefaults.showBreadcrumbs),
            showFolderSummaryBar = filesObj.optBoolean("showFolderSummaryBar", filesDefaults.showFolderSummaryBar),
            showCategoryFilterBar = filesObj.optBoolean("showCategoryFilterBar", filesDefaults.showCategoryFilterBar),
            showAddFab = filesObj.optBoolean("showAddFab", filesDefaults.showAddFab),
            showToolbarSearch = filesObj.optBoolean("showToolbarSearch", filesDefaults.showToolbarSearch),
            showToolbarViewToggle = filesObj.optBoolean("showToolbarViewToggle", filesDefaults.showToolbarViewToggle),
            showToolbarSort = filesObj.optBoolean("showToolbarSort", filesDefaults.showToolbarSort),
            showSelectionCheckboxes = filesObj.optBoolean("showSelectionCheckboxes", filesDefaults.showSelectionCheckboxes),
            showFileExtensions = filesObj.optBoolean("showFileExtensions", filesDefaults.showFileExtensions),
            showFileTypeBadge = filesObj.optBoolean("showFileTypeBadge", filesDefaults.showFileTypeBadge),
            showFileSizes = filesObj.optBoolean("showFileSizes", filesDefaults.showFileSizes),
            showImageThumbnails = filesObj.optBoolean("showImageThumbnails", filesDefaults.showImageThumbnails),
            showItemBorders = filesObj.optBoolean("showItemBorders", filesDefaults.showItemBorders),
            foldersFirst = filesObj.optBoolean("foldersFirst", filesDefaults.foldersFirst),
        )

        return UserPrefsState(
            viewMode = parseEnum(general.optString("viewMode"), defaults.viewMode),
            sortOption = parseEnum(general.optString("sortOption"), defaults.sortOption),
            showDragTip = general.optBoolean("showDragTip", defaults.showDragTip),
            showQuickShelf = general.optBoolean("showQuickShelf", defaults.showQuickShelf),
            quickShelfHeightDp = general.optDouble("quickShelfHeightDp", defaults.quickShelfHeightDp.toDouble())
                .toFloat().coerceIn(52f, 280f),
            quickShelfSizeLocked = general.optBoolean("quickShelfSizeLocked", defaults.quickShelfSizeLocked),
            recentTabsHeightDp = general.optDouble("recentTabsHeightDp", defaults.recentTabsHeightDp.toDouble())
                .toFloat().coerceIn(48f, 240f),
            recentTabsSizeLocked = general.optBoolean("recentTabsSizeLocked", defaults.recentTabsSizeLocked),
            dragAndDropEnabled = general.optBoolean("dragAndDropEnabled", defaults.dragAndDropEnabled),
            appLoggingEnabled = general.optBoolean("appLoggingEnabled", defaults.appLoggingEnabled),
            recycleBinEnabled = general.optBoolean("recycleBinEnabled", defaults.recycleBinEnabled),
            pinnedFoldersEnabled = general.optBoolean("pinnedFoldersEnabled", defaults.pinnedFoldersEnabled),
            pinnedFolderPaths = pinnedPaths,
            storageCleanerEnabled = general.optBoolean("storageCleanerEnabled", defaults.storageCleanerEnabled),
            fileInspectorEnabled = general.optBoolean("fileInspectorEnabled", defaults.fileInspectorEnabled),
            showHiddenFiles = general.optBoolean("showHiddenFiles", defaults.showHiddenFiles),
            showFolderSizes = general.optBoolean("showFolderSizes", defaults.showFolderSizes),
            showFileTimestamps = general.optBoolean("showFileTimestamps", defaults.showFileTimestamps),
            rootModeEnabled = general.optBoolean("rootModeEnabled", defaults.rootModeEnabled),
            themeConfig = themeConfig,
            filesTabConfig = filesTabConfig,
            settingsLastSavedAt = root.optLong("savedAtMs", System.currentTimeMillis()),
        )
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    companion object {
        private const val SCHEMA_VERSION = 2
        private const val SNAPSHOT_FILENAME = "folio_saved_settings_snapshot.json"
    }
}
