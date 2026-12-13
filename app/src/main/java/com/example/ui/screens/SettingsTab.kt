package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AppSettingsAlt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.data.AppUpdateStatus
import com.example.data.AppUpdateUiState
import com.example.data.DefaultFileManagerHelper
import com.example.data.RootAvailability
import com.example.data.RootStatus
import com.example.model.FilesTabConfig
import com.example.model.SortOption
import com.example.model.ThemeConfig
import com.example.model.ThemePreset
import com.example.model.ViewMode
import com.example.model.formatFileSize
import com.example.ui.theme.folioIconTint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SettingsSubmenu {
    NONE,
    THEME,
    FILES_TAB,
}

@Composable
fun SettingsTab(
    themeConfig: ThemeConfig,
    filesTabConfig: FilesTabConfig,
    viewMode: ViewMode,
    sortOption: SortOption,
    settingsLastSavedAt: Long,
    hasSavedSettingsSnapshot: Boolean,
    activeSubmenu: SettingsSubmenu,
    onSelectSubmenu: (SettingsSubmenu) -> Unit,
    dragAndDropEnabled: Boolean,
    showQuickShelf: Boolean,
    recycleBinEnabled: Boolean,
    backgroundFileOpsEnabled: Boolean,
    appLoggingEnabled: Boolean,
    appLogCount: Int,
    pinnedFoldersEnabled: Boolean,
    storageCleanerEnabled: Boolean,
    fileInspectorEnabled: Boolean,
    showHiddenFiles: Boolean,
    showFolderSizes: Boolean,
    showFileTimestamps: Boolean,
    rootModeEnabled: Boolean = false,
    rootStatus: RootStatus = RootStatus(),
    isCheckingRoot: Boolean = false,
    appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    onUpdateTheme: ((ThemeConfig) -> ThemeConfig) -> Unit,
    onResetTheme: () -> Unit,
    onUpdateFilesTab: ((FilesTabConfig) -> FilesTabConfig) -> Unit,
    onResetFilesTab: () -> Unit,
    onSaveAllSettings: () -> Unit,
    onRestoreSavedSettings: () -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit,
    onSetViewMode: (ViewMode) -> Unit,
    onSetSortOption: (SortOption) -> Unit,
    onToggleDragAndDrop: (Boolean) -> Unit,
    onToggleQuickShelf: () -> Unit,
    onToggleRecycleBin: (Boolean) -> Unit,
    onToggleBackgroundFileOps: (Boolean) -> Unit,
    onToggleAppLogging: (Boolean) -> Unit,
    onOpenAppLogs: () -> Unit,
    onTogglePinnedFolders: (Boolean) -> Unit,
    onToggleStorageCleaner: (Boolean) -> Unit,
    onToggleFileInspector: (Boolean) -> Unit,
    onToggleShowHiddenFiles: (Boolean) -> Unit,
    onToggleShowFolderSizes: (Boolean) -> Unit,
    onToggleShowFileTimestamps: (Boolean) -> Unit,
    onToggleRootMode: (Boolean) -> Unit = {},
    onTestRootAccess: () -> Unit = {},
    onOpenRootDrive: () -> Unit = {},
    onCheckForAppUpdate: () -> Unit = {},
    onStartAppUpdate: () -> Unit = {},
    onCompleteAppUpdate: () -> Unit = {},
    onOpenPlayStore: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = activeSubmenu,
        transitionSpec = {
            if (targetState != SettingsSubmenu.NONE) {
                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 6 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { it / 6 } + fadeOut())
            }
        },
        label = "settings_submenu_transition",
        modifier = modifier.fillMaxSize(),
    ) { submenu ->
        when (submenu) {
            SettingsSubmenu.THEME -> ThemeSettingsSubmenu(
                themeConfig = themeConfig,
                onUpdateTheme = onUpdateTheme,
                onSaveAllSettings = onSaveAllSettings,
                onResetTheme = onResetTheme,
                onBack = { onSelectSubmenu(SettingsSubmenu.NONE) },
            )

            SettingsSubmenu.FILES_TAB -> FilesTabSettingsSubmenu(
                config = filesTabConfig,
                viewMode = viewMode,
                sortOption = sortOption,
                dragAndDropEnabled = dragAndDropEnabled,
                showQuickShelf = showQuickShelf,
                pinnedFoldersEnabled = pinnedFoldersEnabled,
                showHiddenFiles = showHiddenFiles,
                showFolderSizes = showFolderSizes,
                showFileTimestamps = showFileTimestamps,
                onUpdateConfig = onUpdateFilesTab,
                onSetViewMode = onSetViewMode,
                onSetSortOption = onSetSortOption,
                onToggleQuickShelf = onToggleQuickShelf,
                onTogglePinnedFolders = onTogglePinnedFolders,
                onToggleShowHiddenFiles = onToggleShowHiddenFiles,
                onToggleShowFolderSizes = onToggleShowFolderSizes,
                onToggleShowFileTimestamps = onToggleShowFileTimestamps,
                onResetDefaults = onResetFilesTab,
                onBack = { onSelectSubmenu(SettingsSubmenu.NONE) },
            )

            SettingsSubmenu.NONE -> SettingsMainMenu(
                themeConfig = themeConfig,
                filesTabConfig = filesTabConfig,
                viewMode = viewMode,
                settingsLastSavedAt = settingsLastSavedAt,
                hasSavedSettingsSnapshot = hasSavedSettingsSnapshot,
                onOpenThemeSubmenu = { onSelectSubmenu(SettingsSubmenu.THEME) },
                onOpenFilesTabSubmenu = { onSelectSubmenu(SettingsSubmenu.FILES_TAB) },
                onSaveAllSettings = onSaveAllSettings,
                onRestoreSavedSettings = onRestoreSavedSettings,
                onExportSettings = onExportSettings,
                onImportSettings = onImportSettings,
                dragAndDropEnabled = dragAndDropEnabled,
                showQuickShelf = showQuickShelf,
                recycleBinEnabled = recycleBinEnabled,
                backgroundFileOpsEnabled = backgroundFileOpsEnabled,
                appLoggingEnabled = appLoggingEnabled,
                appLogCount = appLogCount,
                storageCleanerEnabled = storageCleanerEnabled,
                fileInspectorEnabled = fileInspectorEnabled,
                rootModeEnabled = rootModeEnabled,
                rootStatus = rootStatus,
                isCheckingRoot = isCheckingRoot,
                appUpdateState = appUpdateState,
                onToggleDragAndDrop = onToggleDragAndDrop,
                onToggleQuickShelf = onToggleQuickShelf,
                onToggleRecycleBin = onToggleRecycleBin,
                onToggleBackgroundFileOps = onToggleBackgroundFileOps,
                onToggleAppLogging = onToggleAppLogging,
                onOpenAppLogs = onOpenAppLogs,
                onToggleStorageCleaner = onToggleStorageCleaner,
                onToggleFileInspector = onToggleFileInspector,
                onToggleRootMode = onToggleRootMode,
                onTestRootAccess = onTestRootAccess,
                onOpenRootDrive = onOpenRootDrive,
                onCheckForAppUpdate = onCheckForAppUpdate,
                onStartAppUpdate = onStartAppUpdate,
                onCompleteAppUpdate = onCompleteAppUpdate,
                onOpenPlayStore = onOpenPlayStore,
                onNotify = onNotify,
            )
        }
    }
}

@Composable
private fun SettingsMainMenu(
    themeConfig: ThemeConfig,
    filesTabConfig: FilesTabConfig,
    viewMode: ViewMode,
    settingsLastSavedAt: Long,
    hasSavedSettingsSnapshot: Boolean,
    onOpenThemeSubmenu: () -> Unit,
    onOpenFilesTabSubmenu: () -> Unit,
    onSaveAllSettings: () -> Unit,
    onRestoreSavedSettings: () -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit,
    dragAndDropEnabled: Boolean,
    showQuickShelf: Boolean,
    recycleBinEnabled: Boolean,
    backgroundFileOpsEnabled: Boolean,
    appLoggingEnabled: Boolean,
    appLogCount: Int,
    storageCleanerEnabled: Boolean,
    fileInspectorEnabled: Boolean,
    rootModeEnabled: Boolean,
    rootStatus: RootStatus,
    isCheckingRoot: Boolean,
    appUpdateState: AppUpdateUiState,
    onToggleDragAndDrop: (Boolean) -> Unit,
    onToggleQuickShelf: () -> Unit,
    onToggleRecycleBin: (Boolean) -> Unit,
    onToggleBackgroundFileOps: (Boolean) -> Unit,
    onToggleAppLogging: (Boolean) -> Unit,
    onOpenAppLogs: () -> Unit,
    onToggleStorageCleaner: (Boolean) -> Unit,
    onToggleFileInspector: (Boolean) -> Unit,
    onToggleRootMode: (Boolean) -> Unit,
    onTestRootAccess: () -> Unit,
    onOpenRootDrive: () -> Unit,
    onCheckForAppUpdate: () -> Unit,
    onStartAppUpdate: () -> Unit,
    onCompleteAppUpdate: () -> Unit,
    onOpenPlayStore: () -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    var defaultManagerStatus by remember {
        mutableStateOf(DefaultFileManagerHelper.inspectStatus(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        defaultManagerStatus = DefaultFileManagerHelper.inspectStatus(context)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Theme Studio Entry
        item(key = "theme_submenu_entry") {
            val styleLabel = if (themeConfig.useDynamicColor) {
                "Material You"
            } else {
                themeConfig.themeStyle.label
            }
            val summaryText = buildList {
                add(styleLabel)
                add(themeConfig.themeMode.label)
                if (themeConfig.amoledPureBlack) add("AMOLED")
                if (themeConfig.useCustomIconColor) add("Custom icons")
                if (themeConfig.useCustomTextColor) add("Custom text")
            }.joinToString(" · ")

            val orbPrimary = if (themeConfig.useDynamicColor) {
                MaterialTheme.colorScheme.primary
            } else if (themeConfig.preset == ThemePreset.CUSTOM) {
                Color(themeConfig.customPrimaryArgb)
            } else {
                Color(themeConfig.preset.primaryArgb)
            }
            val orbSecondary = if (themeConfig.useDynamicColor) {
                MaterialTheme.colorScheme.secondary
            } else if (themeConfig.preset == ThemePreset.CUSTOM) {
                Color(themeConfig.customSecondaryArgb)
            } else {
                Color(themeConfig.preset.secondaryArgb)
            }
            val orbTertiary = if (themeConfig.useDynamicColor) {
                MaterialTheme.colorScheme.tertiary
            } else if (themeConfig.preset == ThemePreset.CUSTOM) {
                Color(themeConfig.customTertiaryArgb)
            } else {
                Color(themeConfig.preset.tertiaryArgb)
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClick = onOpenThemeSubmenu)
                    .testTag("settings_open_theme_submenu"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = folioIconTint(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "Theme Studio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    ThemePaletteOrb(
                        primary = orbPrimary,
                        secondary = orbSecondary,
                        tertiary = orbTertiary,
                        modifier = Modifier.size(26.dp),
                    )

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Theme Studio",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 2. Files Tab Customization Submenu Entry
        item(key = "files_tab_submenu_entry") {
            val viewLabel = if (viewMode == ViewMode.LIST) "List" else "Grid (${filesTabConfig.gridColumns.label})"
            val extras = buildList {
                add(viewLabel)
                add(filesTabConfig.listDensity.label)
                add("${filesTabConfig.iconSize.label} icons")
                if (filesTabConfig.showCategoryFilterBar) add("Filter bar")
                if (filesTabConfig.showFolderSummaryBar) add("Summary strip")
            }.joinToString(" · ")

            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClick = onOpenFilesTabSubmenu)
                    .testTag("settings_open_files_tab_submenu"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DashboardCustomize,
                            contentDescription = null,
                            tint = folioIconTint(MaterialTheme.colorScheme.onSecondaryContainer),
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "Files Tab Customization",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = extras,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Files Tab Customization",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // 3. Default File Manager
        item(key = "default_file_manager_card") {
            val status = defaultManagerStatus
            val badgeContainerColor = when {
                status.isFolioDefault -> MaterialTheme.colorScheme.primaryContainer
                status.hasOtherDefault -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val badgeContentColor = when {
                status.isFolioDefault -> MaterialTheme.colorScheme.onPrimaryContainer
                status.hasOtherDefault -> MaterialTheme.colorScheme.onTertiaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val badgeText = when {
                status.isFolioDefault -> "Default active"
                status.hasOtherDefault -> "Current: ${status.currentDefaultLabel ?: "Another app"}"
                else -> "Not set as default"
            }
            val helperText = when {
                status.isFolioDefault ->
                    "External folder links, downloads, and USB Explore notifications open directly in Folio."
                status.hasOtherDefault ->
                    "Tap below to open ${status.currentDefaultLabel ?: "the current file manager"}'s App Info, clear its defaults, then return and select Folio → Always."
                else ->
                    "Make Folio handle external folder links and USB Explore prompts automatically. Choose Folio and tap Always when Android prompts."
            }

            SettingsSectionCard(
                icon = Icons.Rounded.FolderSpecial,
                title = "Default File Manager",
                subtitle = "Set Folio as your preferred app for folders & USB storage",
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = badgeContainerColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_default_file_manager_status"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (status.isFolioDefault) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Info
                            },
                            contentDescription = null,
                            tint = badgeContentColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = helperText,
                                style = MaterialTheme.typography.bodySmall,
                                color = badgeContentColor.copy(alpha = 0.88f),
                            )
                        }
                    }
                }

                if (status.isFolioDefault) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                DefaultFileManagerHelper.openFolioDefaultsSettings(context)
                                    .onSuccess(onNotify)
                                    .onFailure { onNotify(it.message ?: "Unable to open Folio defaults") }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_folio_defaults_button"),
                        ) {
                            Icon(Icons.Rounded.AppSettingsAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Folio Defaults", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                DefaultFileManagerHelper.openSystemDefaultAppsSettings(context)
                                    .onSuccess(onNotify)
                                    .onFailure { onNotify(it.message ?: "Unable to open Default Apps") }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_system_default_apps_button"),
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Default Apps", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            DefaultFileManagerHelper.triggerSetAsDefault(context, status)
                                .onSuccess(onNotify)
                                .onFailure { onNotify(it.message ?: "Unable to open default file manager prompt") }
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_set_default_file_manager_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderSpecial,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (status.hasOtherDefault) {
                                "Clear ${status.currentDefaultLabel ?: "Current"} Default"
                            } else {
                                "Set Folio as Default"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                DefaultFileManagerHelper.openSystemDefaultAppsSettings(context)
                                    .onSuccess(onNotify)
                                    .onFailure { onNotify(it.message ?: "Unable to open Default Apps") }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_system_default_apps_button"),
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Default Apps", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                DefaultFileManagerHelper.openFolioDefaultsSettings(context)
                                    .onSuccess(onNotify)
                                    .onFailure { onNotify(it.message ?: "Unable to open Folio defaults") }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_folio_defaults_button"),
                        ) {
                            Icon(Icons.Rounded.AppSettingsAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Folio Defaults", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 4. Save All Settings, Snapshot & JSON Backup/Restore
        item(key = "save_all_settings_card") {
            val savedSubtitle = remember(settingsLastSavedAt) {
                if (settingsLastSavedAt > 0L) {
                    val fmt = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
                    "Last saved ${fmt.format(Date(settingsLastSavedAt))}"
                } else {
                    "Save a complete snapshot of your theme, layout & preferences"
                }
            }
            SettingsSectionCard(
                icon = Icons.Rounded.Save,
                title = "Save & Backup Settings",
                subtitle = savedSubtitle,
            ) {
                Button(
                    onClick = onSaveAllSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_save_all_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save All Settings")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onRestoreSavedSettings,
                        enabled = hasSavedSettingsSnapshot,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_restore_saved_button"),
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Restore", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onExportSettings,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_export_json_button"),
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Export", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onImportSettings,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_import_json_button"),
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Import", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 4. Gestures & Navigation
        item(key = "gestures_navigation_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.TouchApp,
                title = "Gestures & Navigation",
                subtitle = "Configure drag-and-drop gestures and quick shelves",
            ) {
                SettingsSwitchRow(
                    title = "Drag and Drop Files",
                    subtitle = if (dragAndDropEnabled) {
                        "Long-press and drag files across folders, USB storage, and Google Drive"
                    } else {
                        "Disabled. Long-press drag gestures and the Quick Drop Shelf are turned off."
                    },
                    checked = dragAndDropEnabled,
                    onCheckedChange = onToggleDragAndDrop,
                    testTagName = "settings_drag_and_drop_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Quick Drop Shelf",
                    subtitle = if (dragAndDropEnabled) {
                        "Show shortcut folder bar at the top of Files for fast drag targets"
                    } else {
                        "Turn on Drag and Drop above to use the Quick Drop Shelf"
                    },
                    checked = showQuickShelf && dragAndDropEnabled,
                    enabled = dragAndDropEnabled,
                    onCheckedChange = { onToggleQuickShelf() },
                    testTagName = "settings_quick_shelf_switch",
                )
            }
        }

        // 5. Storage, Safety & Tools
        item(key = "storage_tools_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.Storage,
                title = "Storage, Safety & Tools",
                subtitle = "Manage background transfers, Recycle Bin, cleaner & file properties",
            ) {
                SettingsSwitchRow(
                    title = "Background File Operations",
                    subtitle = if (backgroundFileOpsEnabled) {
                        "Minimize copies, moves, uploads & downloads to run in the background with a live status notification"
                    } else {
                        "Transfers stay in the foreground dialog until completed or cancelled"
                    },
                    checked = backgroundFileOpsEnabled,
                    onCheckedChange = onToggleBackgroundFileOps,
                    testTagName = "settings_background_file_ops_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Recycle Bin (30-Day Auto-Delete)",
                    subtitle = if (recycleBinEnabled) {
                        "Deleted files rest in Recycle Bin for 30 days before permanent removal"
                    } else {
                        "Deleted files are permanently erased immediately"
                    },
                    checked = recycleBinEnabled,
                    onCheckedChange = onToggleRecycleBin,
                    testTagName = "settings_recycle_bin_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Storage Cleaner",
                    subtitle = if (storageCleanerEnabled) {
                        "Scan for exact duplicate files, large files, and empty folders in Storage"
                    } else {
                        "Disabled. Storage Cleaner is hidden from the Storage tab."
                    },
                    checked = storageCleanerEnabled,
                    onCheckedChange = onToggleStorageCleaner,
                    testTagName = "settings_storage_cleaner_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Properties & Checksum Inspector",
                    subtitle = if (fileInspectorEnabled) {
                        "Inspect timestamps, EXIF photo metadata, media specs, full path, and MD5/SHA-256 hashes"
                    } else {
                        "Disabled. Properties option is hidden from file menus."
                    },
                    checked = fileInspectorEnabled,
                    onCheckedChange = onToggleFileInspector,
                    testTagName = "settings_file_inspector_switch",
                )
            }
        }

        // 6. Root Access (Superuser)
        item(key = "root_access_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.AdminPanelSettings,
                title = "Root Access (Superuser)",
                subtitle = "Browse /, edit system files, mount R/W, and change chmod / chown via su",
            ) {
                val (statusLabel, statusBg, statusFg) = when {
                    isCheckingRoot -> Triple(
                        "Checking su…",
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    rootStatus.availability == RootAvailability.GRANTED -> Triple(
                        "Granted · ${rootStatus.managerName ?: "Superuser"} (uid=0)",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    rootStatus.availability == RootAvailability.DENIED -> Triple(
                        "Denied by Superuser",
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                    rootStatus.availability == RootAvailability.NOT_ROOTED -> Triple(
                        "Not Rooted (no su found)",
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> Triple(
                        "Not Checked",
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = statusBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_root_status_banner"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (isCheckingRoot) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = statusFg,
                                )
                            }
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = statusFg,
                            )
                        }
                        val detail = rootStatus.suVersion?.let { "su: $it" }
                            ?: rootStatus.errorMessage
                            ?: "Supports Magisk, KernelSU, APatch, and SuperSU"
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusFg.copy(alpha = 0.85f),
                        )
                    }
                }

                SettingsSwitchRow(
                    title = "Enable Root Explorer",
                    subtitle = if (rootModeEnabled && rootStatus.isGranted) {
                        "Root (/) drive is active in Files with full su access and chmod/chown tools"
                    } else {
                        "Request superuser (su) permission to mount Root (/) in the Files drive bar"
                    },
                    checked = rootModeEnabled,
                    enabled = !isCheckingRoot,
                    onCheckedChange = onToggleRootMode,
                    testTagName = "settings_root_mode_switch",
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onTestRootAccess,
                        enabled = !isCheckingRoot,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_test_root_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Root", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (rootModeEnabled && rootStatus.isGranted) {
                        FilledTonalButton(
                            onClick = onOpenRootDrive,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_open_root_button"),
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Browse /", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // 7. Diagnostics
        item(key = "diagnostics_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.BugReport,
                title = "Diagnostics",
                subtitle = "Record and inspect whole-app activity logs",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "App Activity Logging",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (appLoggingEnabled) {
                                "Recording · $appLogCount event(s)"
                            } else {
                                "Off · $appLogCount saved event(s)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = appLoggingEnabled,
                        onCheckedChange = onToggleAppLogging,
                        modifier = Modifier.testTag("settings_app_logging_switch"),
                    )
                }

                FilledTonalButton(
                    onClick = onOpenAppLogs,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_view_app_logs_button"),
                ) {
                    Icon(Icons.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Activity Logs")
                }
            }
        }

        // 8. App Updates & Version (Google Play In-App Updates)
        item(key = "app_updates_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.SystemUpdate,
                title = "App Updates & Version",
                subtitle = "Folio v${appUpdateState.installedVersionName} (Build ${appUpdateState.installedVersionCode})",
            ) {
                val (badgeLabel, badgeBg, badgeFg) = when (appUpdateState.status) {
                    AppUpdateStatus.CHECKING -> Triple(
                        "Checking Google Play…",
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    AppUpdateStatus.UPDATE_AVAILABLE -> Triple(
                        "Update Available (Build ${appUpdateState.availableVersionCode ?: "New"})",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    AppUpdateStatus.DOWNLOADING -> Triple(
                        "Downloading Update…",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    AppUpdateStatus.DOWNLOADED -> Triple(
                        "Update Ready to Install",
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    AppUpdateStatus.INSTALLING -> Triple(
                        "Installing Update…",
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    AppUpdateStatus.UP_TO_DATE -> Triple(
                        "Up to Date",
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    AppUpdateStatus.UNAVAILABLE -> Triple(
                        "Sideloaded / Play Unavailable",
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    AppUpdateStatus.ERROR -> Triple(
                        "Update Check Failed",
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                    AppUpdateStatus.IDLE -> Triple(
                        "Google Play Updates Enabled",
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = badgeBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_app_update_status"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (appUpdateState.status == AppUpdateStatus.CHECKING ||
                                appUpdateState.status == AppUpdateStatus.INSTALLING
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = badgeFg,
                                )
                            }
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeFg,
                            )
                        }
                        val detailMsg = appUpdateState.statusMessage
                            ?: "Package: ${appUpdateState.packageName}"
                        Text(
                            text = detailMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = badgeFg.copy(alpha = 0.85f),
                        )
                        if (appUpdateState.status == AppUpdateStatus.DOWNLOADING) {
                            if (appUpdateState.totalBytesToDownload > 0L) {
                                LinearProgressIndicator(
                                    progress = { appUpdateState.downloadProgress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "${formatFileSize(appUpdateState.bytesDownloaded)} / ${formatFileSize(appUpdateState.totalBytesToDownload)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeFg.copy(alpha = 0.85f),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                if (appUpdateState.status == AppUpdateStatus.DOWNLOADED) {
                    Button(
                        onClick = onCompleteAppUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_complete_update_button"),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Restart & Install Update")
                    }
                } else if (appUpdateState.status == AppUpdateStatus.UPDATE_AVAILABLE) {
                    Button(
                        onClick = onStartAppUpdate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_start_update_button"),
                    ) {
                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Download & Install Update")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onCheckForAppUpdate,
                        enabled = appUpdateState.status != AppUpdateStatus.CHECKING &&
                            appUpdateState.status != AppUpdateStatus.DOWNLOADING &&
                            appUpdateState.status != AppUpdateStatus.INSTALLING,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_check_updates_button"),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Updates", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenPlayStore,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_open_play_store_button"),
                    ) {
                        Icon(Icons.Rounded.Shop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Google Play", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .widthIn(max = 640.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = folioIconTint(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            content()
        }
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTagName: String,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                },
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(testTagName),
        )
    }
}
