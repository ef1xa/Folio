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
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FilesTabConfig
import com.example.model.SortOption
import com.example.model.ThemeConfig
import com.example.model.ThemePreset
import com.example.model.ViewMode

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
    activeSubmenu: SettingsSubmenu,
    onSelectSubmenu: (SettingsSubmenu) -> Unit,
    dragAndDropEnabled: Boolean,
    showQuickShelf: Boolean,
    recycleBinEnabled: Boolean,
    appLoggingEnabled: Boolean,
    appLogCount: Int,
    pinnedFoldersEnabled: Boolean,
    storageCleanerEnabled: Boolean,
    fileInspectorEnabled: Boolean,
    showHiddenFiles: Boolean,
    showFolderSizes: Boolean,
    showFileTimestamps: Boolean,
    onUpdateTheme: ((ThemeConfig) -> ThemeConfig) -> Unit,
    onResetTheme: () -> Unit,
    onUpdateFilesTab: ((FilesTabConfig) -> FilesTabConfig) -> Unit,
    onResetFilesTab: () -> Unit,
    onSetViewMode: (ViewMode) -> Unit,
    onSetSortOption: (SortOption) -> Unit,
    onToggleDragAndDrop: (Boolean) -> Unit,
    onToggleQuickShelf: () -> Unit,
    onToggleRecycleBin: (Boolean) -> Unit,
    onToggleAppLogging: (Boolean) -> Unit,
    onOpenAppLogs: () -> Unit,
    onTogglePinnedFolders: (Boolean) -> Unit,
    onToggleStorageCleaner: (Boolean) -> Unit,
    onToggleFileInspector: (Boolean) -> Unit,
    onToggleShowHiddenFiles: (Boolean) -> Unit,
    onToggleShowFolderSizes: (Boolean) -> Unit,
    onToggleShowFileTimestamps: (Boolean) -> Unit,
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
                onOpenThemeSubmenu = { onSelectSubmenu(SettingsSubmenu.THEME) },
                onOpenFilesTabSubmenu = { onSelectSubmenu(SettingsSubmenu.FILES_TAB) },
                dragAndDropEnabled = dragAndDropEnabled,
                showQuickShelf = showQuickShelf,
                recycleBinEnabled = recycleBinEnabled,
                appLoggingEnabled = appLoggingEnabled,
                appLogCount = appLogCount,
                storageCleanerEnabled = storageCleanerEnabled,
                fileInspectorEnabled = fileInspectorEnabled,
                onToggleDragAndDrop = onToggleDragAndDrop,
                onToggleQuickShelf = onToggleQuickShelf,
                onToggleRecycleBin = onToggleRecycleBin,
                onToggleAppLogging = onToggleAppLogging,
                onOpenAppLogs = onOpenAppLogs,
                onToggleStorageCleaner = onToggleStorageCleaner,
                onToggleFileInspector = onToggleFileInspector,
            )
        }
    }
}

@Composable
private fun SettingsMainMenu(
    themeConfig: ThemeConfig,
    filesTabConfig: FilesTabConfig,
    viewMode: ViewMode,
    onOpenThemeSubmenu: () -> Unit,
    onOpenFilesTabSubmenu: () -> Unit,
    dragAndDropEnabled: Boolean,
    showQuickShelf: Boolean,
    recycleBinEnabled: Boolean,
    appLoggingEnabled: Boolean,
    appLogCount: Int,
    storageCleanerEnabled: Boolean,
    fileInspectorEnabled: Boolean,
    onToggleDragAndDrop: (Boolean) -> Unit,
    onToggleQuickShelf: () -> Unit,
    onToggleRecycleBin: (Boolean) -> Unit,
    onToggleAppLogging: (Boolean) -> Unit,
    onOpenAppLogs: () -> Unit,
    onToggleStorageCleaner: (Boolean) -> Unit,
    onToggleFileInspector: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Theme & Appearance Submenu Entry
        item(key = "theme_submenu_entry") {
            val paletteLabel = if (themeConfig.useDynamicColor) {
                "Material You"
            } else {
                themeConfig.preset.label
            }
            val modeLabel = buildString {
                append(themeConfig.themeMode.label)
                if (themeConfig.amoledPureBlack) append(" · AMOLED")
            }
            val summaryText = "$modeLabel · $paletteLabel · ${themeConfig.cornerStyle.label} · ${themeConfig.fontScale.label}"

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
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "Theme & Appearance",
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
                        contentDescription = "Open Theme & Appearance",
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
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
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

        // 3. Gestures & Navigation
        item(key = "gestures_navigation_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.TouchApp,
                title = "Gestures & Navigation",
                subtitle = "Configure drag-and-drop gestures and quick shelves",
            ) {
                SettingsSwitchRow(
                    title = "Drag and Drop Files",
                    subtitle = if (dragAndDropEnabled) {
                        "Drag handles and long-press dragging are active for moving, copying, cutting, or trashing files"
                    } else {
                        "Disabled. Drag handles, long-press drag gestures, and the Quick Drop Shelf are turned off."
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

        // 4. Storage, Safety & Tools
        item(key = "storage_tools_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.Storage,
                title = "Storage, Safety & Tools",
                subtitle = "Manage Recycle Bin protection, cleaner & file properties",
            ) {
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

        // 5. Diagnostics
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
                        tint = MaterialTheme.colorScheme.primary,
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
