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
import androidx.compose.material.icons.rounded.FolderOpen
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
import com.example.model.ThemeConfig
import com.example.model.ThemePreset

@Composable
fun SettingsTab(
    themeConfig: ThemeConfig,
    isThemeSubmenuOpen: Boolean,
    onOpenThemeSubmenu: () -> Unit,
    onCloseThemeSubmenu: () -> Unit,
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
        targetState = isThemeSubmenuOpen,
        transitionSpec = {
            if (targetState) {
                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 6 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { it / 6 } + fadeOut())
            }
        },
        label = "settings_submenu_transition",
        modifier = modifier.fillMaxSize(),
    ) { inThemeSubmenu ->
        if (inThemeSubmenu) {
            ThemeSettingsSubmenu(
                themeConfig = themeConfig,
                onUpdateTheme = onUpdateTheme,
                onResetTheme = onResetTheme,
                onBack = onCloseThemeSubmenu,
            )
        } else {
            SettingsMainMenu(
                themeConfig = themeConfig,
                onOpenThemeSubmenu = onOpenThemeSubmenu,
                dragAndDropEnabled = dragAndDropEnabled,
                showQuickShelf = showQuickShelf,
                recycleBinEnabled = recycleBinEnabled,
                appLoggingEnabled = appLoggingEnabled,
                appLogCount = appLogCount,
                pinnedFoldersEnabled = pinnedFoldersEnabled,
                storageCleanerEnabled = storageCleanerEnabled,
                fileInspectorEnabled = fileInspectorEnabled,
                showHiddenFiles = showHiddenFiles,
                showFolderSizes = showFolderSizes,
                showFileTimestamps = showFileTimestamps,
                onToggleDragAndDrop = onToggleDragAndDrop,
                onToggleQuickShelf = onToggleQuickShelf,
                onToggleRecycleBin = onToggleRecycleBin,
                onToggleAppLogging = onToggleAppLogging,
                onOpenAppLogs = onOpenAppLogs,
                onTogglePinnedFolders = onTogglePinnedFolders,
                onToggleStorageCleaner = onToggleStorageCleaner,
                onToggleFileInspector = onToggleFileInspector,
                onToggleShowHiddenFiles = onToggleShowHiddenFiles,
                onToggleShowFolderSizes = onToggleShowFolderSizes,
                onToggleShowFileTimestamps = onToggleShowFileTimestamps,
            )
        }
    }
}

@Composable
private fun SettingsMainMenu(
    themeConfig: ThemeConfig,
    onOpenThemeSubmenu: () -> Unit,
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
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Appearance — Dedicated Theme & Appearance Submenu Entry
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

        // 2. Browsing & Display
        item(key = "browsing_display_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.FolderOpen,
                title = "Browsing & Display",
                subtitle = "Control what file & folder details appear while browsing",
            ) {
                SettingsSwitchRow(
                    title = "Show Folder Sizes",
                    subtitle = if (showFolderSizes) {
                        "Calculate and display total folder sizes inline next to item counts"
                    } else {
                        "Show item counts only on folders for faster listing"
                    },
                    checked = showFolderSizes,
                    onCheckedChange = onToggleShowFolderSizes,
                    testTagName = "settings_show_folder_sizes_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show Timestamps in Lists",
                    subtitle = if (showFileTimestamps) {
                        "Modified dates are shown on files and folders as well as in Properties"
                    } else {
                        "Hidden from file and folder lists; view modified date & time in Properties"
                    },
                    checked = showFileTimestamps,
                    onCheckedChange = onToggleShowFileTimestamps,
                    testTagName = "settings_show_timestamps_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show Hidden Files (Dotfiles)",
                    subtitle = if (showHiddenFiles) {
                        "Files and folders starting with a dot (.) are shown while browsing"
                    } else {
                        "Hidden dotfiles like .nomedia and .git are kept out of sight"
                    },
                    checked = showHiddenFiles,
                    onCheckedChange = onToggleShowHiddenFiles,
                    testTagName = "settings_show_hidden_files_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Pinned Folders & Bookmarks",
                    subtitle = if (pinnedFoldersEnabled) {
                        "Pin favorite folders to the Quick Drop Shelf, sidebar, and bookmarks bar"
                    } else {
                        "Disabled. Pin actions and pinned folder bars are hidden."
                    },
                    checked = pinnedFoldersEnabled,
                    onCheckedChange = onTogglePinnedFolders,
                    testTagName = "settings_pinned_folders_switch",
                )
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
