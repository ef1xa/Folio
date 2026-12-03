package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.FileIconSize
import com.example.model.FileListDensity
import com.example.model.FilesTabConfig
import com.example.model.GridColumnOption
import com.example.model.SortOption
import com.example.model.ViewMode
import com.example.ui.theme.FolderAmber
import com.example.ui.theme.ImageViolet
import com.example.ui.theme.PdfCrimson

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilesTabSettingsSubmenu(
    config: FilesTabConfig,
    viewMode: ViewMode,
    sortOption: SortOption,
    dragAndDropEnabled: Boolean,
    showQuickShelf: Boolean,
    pinnedFoldersEnabled: Boolean,
    showHiddenFiles: Boolean,
    showFolderSizes: Boolean,
    showFileTimestamps: Boolean,
    onUpdateConfig: ((FilesTabConfig) -> FilesTabConfig) -> Unit,
    onSetViewMode: (ViewMode) -> Unit,
    onSetSortOption: (SortOption) -> Unit,
    onToggleQuickShelf: () -> Unit,
    onTogglePinnedFolders: (Boolean) -> Unit,
    onToggleShowHiddenFiles: (Boolean) -> Unit,
    onToggleShowFolderSizes: (Boolean) -> Unit,
    onToggleShowFileTimestamps: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("files_tab_settings_submenu"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Live Preview Card
        item(key = "files_tab_live_preview") {
            FilesTabLivePreviewCard(
                config = config,
                viewMode = viewMode,
                showFolderSizes = showFolderSizes,
                showFileTimestamps = showFileTimestamps,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
            )
        }

        // 2. Layout & Sizing
        item(key = "files_layout_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.DashboardCustomize,
                title = "Layout & Sizing",
                subtitle = "Switch list or grid layout, column count, spacing & icon scale",
            ) {
                Text(
                    text = "Default View Mode",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ViewModeTile(
                        label = "List View",
                        icon = Icons.AutoMirrored.Rounded.ViewList,
                        selected = viewMode == ViewMode.LIST,
                        onClick = { onSetViewMode(ViewMode.LIST) },
                        testTagName = "files_custom_view_list",
                        modifier = Modifier.weight(1f),
                    )
                    ViewModeTile(
                        label = "Grid View",
                        icon = Icons.Rounded.GridView,
                        selected = viewMode == ViewMode.GRID,
                        onClick = { onSetViewMode(ViewMode.GRID) },
                        testTagName = "files_custom_view_grid",
                        modifier = Modifier.weight(1f),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Grid Columns",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GridColumnOption.entries.forEach { option ->
                        FilterChip(
                            selected = config.gridColumns == option,
                            onClick = { onUpdateConfig { it.copy(gridColumns = option) } },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("files_custom_grid_${option.name.lowercase()}"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Row & Card Density",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FileListDensity.entries.forEach { density ->
                        FilterChip(
                            selected = config.listDensity == density,
                            onClick = { onUpdateConfig { it.copy(listDensity = density) } },
                            label = { Text(density.label) },
                            modifier = Modifier.testTag("files_custom_density_${density.name.lowercase()}"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "List Icon Size",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FileIconSize.entries.forEach { iconSize ->
                        FilterChip(
                            selected = config.iconSize == iconSize,
                            onClick = { onUpdateConfig { it.copy(iconSize = iconSize) } },
                            label = { Text(iconSize.label) },
                            modifier = Modifier.testTag("files_custom_icon_${iconSize.name.lowercase()}"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Filename Lines",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(1 to "1 Line (Truncate)", 2 to "2 Lines (Wrap)").forEach { (lines, label) ->
                        FilterChip(
                            selected = config.maxNameLines == lines,
                            onClick = { onUpdateConfig { it.copy(maxNameLines = lines) } },
                            label = { Text(label) },
                            modifier = Modifier.testTag("files_custom_lines_$lines"),
                        )
                    }
                }
            }
        }

        // 3. Visible Bars & Controls
        item(key = "files_bars_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.ViewAgenda,
                title = "Visible Bars & Controls",
                subtitle = "Choose which toolbars, strips, and buttons appear on the Files tab",
            ) {
                SettingsSwitchRow(
                    title = "Drive Selector Bar",
                    subtitle = "Show Internal Storage & USB drive switcher chips above folders",
                    checked = config.showDriveBar,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showDriveBar = checked) } },
                    testTagName = "files_custom_drive_bar_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Folder Breadcrumb Bar",
                    subtitle = "Show clickable folder path trail for jumping back to parent folders",
                    checked = config.showBreadcrumbs,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showBreadcrumbs = checked) } },
                    testTagName = "files_custom_breadcrumbs_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Quick Type Filter Bar",
                    subtitle = "Show filter chips (Folders, Images, Videos, Audio, Docs, Archives) inside folders",
                    checked = config.showCategoryFilterBar,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showCategoryFilterBar = checked) } },
                    testTagName = "files_custom_filter_bar_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Folder Summary Strip",
                    subtitle = "Display live folder count, file count, and total size at the top",
                    checked = config.showFolderSummaryBar,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showFolderSummaryBar = checked) } },
                    testTagName = "files_custom_summary_bar_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Floating \"+ Add\" Button",
                    subtitle = "Show the floating button to create folders, notes, or import files",
                    checked = config.showAddFab,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showAddFab = checked) } },
                    testTagName = "files_custom_add_fab_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Quick Drop Shelf",
                    subtitle = if (dragAndDropEnabled) {
                        "Show top folder bar for quick drag-and-drop moves"
                    } else {
                        "Enable Drag and Drop in Settings to use Quick Drop Shelf"
                    },
                    checked = showQuickShelf && dragAndDropEnabled,
                    enabled = dragAndDropEnabled,
                    onCheckedChange = { onToggleQuickShelf() },
                    testTagName = "files_custom_quick_shelf_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Pinned Folders & Bookmarks",
                    subtitle = "Show pinned folders bar and pin badges on favorite folders",
                    checked = pinnedFoldersEnabled,
                    onCheckedChange = onTogglePinnedFolders,
                    testTagName = "files_custom_pinned_folders_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "Top Bar Action Icons",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = config.showToolbarSearch,
                        onClick = { onUpdateConfig { it.copy(showToolbarSearch = !it.showToolbarSearch) } },
                        label = { Text("Search") },
                        modifier = Modifier.testTag("files_custom_toolbar_search"),
                    )
                    FilterChip(
                        selected = config.showToolbarViewToggle,
                        onClick = { onUpdateConfig { it.copy(showToolbarViewToggle = !it.showToolbarViewToggle) } },
                        label = { Text("List / Grid") },
                        modifier = Modifier.testTag("files_custom_toolbar_view"),
                    )
                    FilterChip(
                        selected = config.showToolbarSort,
                        onClick = { onUpdateConfig { it.copy(showToolbarSort = !it.showToolbarSort) } },
                        label = { Text("Sort") },
                        modifier = Modifier.testTag("files_custom_toolbar_sort"),
                    )
                }
            }
        }

        // 4. File & Folder Row Details
        item(key = "files_item_details_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.Tune,
                title = "Item Details & Style",
                subtitle = "Fine-tune what appears on every file and folder card",
            ) {
                SettingsSwitchRow(
                    title = "Always Show Checkboxes",
                    subtitle = if (config.showSelectionCheckboxes) {
                        "Selection checkboxes stay visible for one-tap multi-select"
                    } else {
                        "Cleaner look — swipe right on a row to start multi-selecting"
                    },
                    checked = config.showSelectionCheckboxes,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showSelectionCheckboxes = checked) } },
                    testTagName = "files_custom_checkboxes_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show File Extensions",
                    subtitle = "Display suffixes like .pdf, .jpg, .mp4, and .zip in file names",
                    checked = config.showFileExtensions,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showFileExtensions = checked) } },
                    testTagName = "files_custom_extensions_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show File Type Labels",
                    subtitle = "Display type tags such as PDF, IMAGE, or ARCHIVE in subtitles",
                    checked = config.showFileTypeBadge,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showFileTypeBadge = checked) } },
                    testTagName = "files_custom_type_badge_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show File Sizes",
                    subtitle = "Display file sizes inline underneath item names",
                    checked = config.showFileSizes,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showFileSizes = checked) } },
                    testTagName = "files_custom_file_sizes_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Calculate Folder Sizes",
                    subtitle = "Compute and display total folder sizes next to item counts",
                    checked = showFolderSizes,
                    onCheckedChange = onToggleShowFolderSizes,
                    testTagName = "files_custom_folder_sizes_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show Timestamps in Lists",
                    subtitle = if (showFileTimestamps) {
                        "Modified dates appear on files and folders as well as in Properties"
                    } else {
                        "Hidden from lists — view full date & time inside Properties"
                    },
                    checked = showFileTimestamps,
                    onCheckedChange = onToggleShowFileTimestamps,
                    testTagName = "files_custom_timestamps_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Image Thumbnails",
                    subtitle = "Preview photo thumbnails directly on image rows and grid tiles",
                    checked = config.showImageThumbnails,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showImageThumbnails = checked) } },
                    testTagName = "files_custom_thumbnails_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Card Outline Borders",
                    subtitle = "Draw subtle borders around each file row and grid card",
                    checked = config.showItemBorders,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(showItemBorders = checked) } },
                    testTagName = "files_custom_borders_switch",
                )
            }
        }

        // 5. Sorting & Hidden Files
        item(key = "files_sorting_card") {
            SettingsSectionCard(
                icon = Icons.AutoMirrored.Rounded.Sort,
                title = "Sorting & Visibility",
                subtitle = "Control item ordering and system dotfile visibility",
            ) {
                Text(
                    text = "Default Sort Order",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SortOption.entries.forEach { option ->
                        FilterChip(
                            selected = sortOption == option,
                            onClick = { onSetSortOption(option) },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("files_custom_sort_${option.name.lowercase()}"),
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Keep Folders First",
                    subtitle = if (config.foldersFirst) {
                        "Folders stay grouped above files regardless of sort order"
                    } else {
                        "Mix folders and files together strictly by the selected sort order"
                    },
                    checked = config.foldersFirst,
                    onCheckedChange = { checked -> onUpdateConfig { it.copy(foldersFirst = checked) } },
                    testTagName = "files_custom_folders_first_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Show Hidden Files (Dotfiles)",
                    subtitle = "Include files and folders starting with a dot (.) such as .nomedia",
                    checked = showHiddenFiles,
                    onCheckedChange = onToggleShowHiddenFiles,
                    testTagName = "files_custom_hidden_files_switch",
                )
            }
        }

        // 6. Reset to Defaults
        item(key = "files_reset_button") {
            OutlinedButton(
                onClick = onResetDefaults,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("files_custom_reset_button"),
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reset Files Tab to Defaults")
            }
        }
    }
}

@Composable
private fun ViewModeTile(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTagName: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag(testTagName),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun FilesTabLivePreviewCard(
    config: FilesTabConfig,
    viewMode: ViewMode,
    showFolderSizes: Boolean,
    showFileTimestamps: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewSpacing = when (config.listDensity) {
        FileListDensity.COMPACT -> 4.dp
        FileListDensity.COMFORTABLE -> 7.dp
        FileListDensity.SPACIOUS -> 11.dp
    }
    val previewPad = when (config.listDensity) {
        FileListDensity.COMPACT -> 5.dp
        FileListDensity.COMFORTABLE -> 8.dp
        FileListDensity.SPACIOUS -> 11.dp
    }
    val previewIconSize = when (config.iconSize) {
        FileIconSize.SMALL -> 24.dp
        FileIconSize.MEDIUM -> 30.dp
        FileIconSize.LARGE -> 36.dp
    }

    val sampleItems = listOf(
        Triple("Projects", true, FolderAmber),
        Triple(if (config.showFileExtensions) "Quarterly_Report_Final.pdf" else "Quarterly_Report_Final", false, PdfCrimson),
        Triple(if (config.showFileExtensions) "Sunset_Photo.jpg" else "Sunset_Photo", false, ImageViolet),
    )

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "LIVE FILES PREVIEW",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "${if (viewMode == ViewMode.LIST) "List" else "Grid · ${config.gridColumns.label}"} · ${config.listDensity.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (config.showDriveBar) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "Internal Storage",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }

                if (config.showBreadcrumbs) {
                    Text(
                        text = "Internal Storage  ›  Download",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (config.showCategoryFilterBar) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("All", "Folders", "Images", "Docs").forEachIndexed { idx, chip ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (idx == 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Text(
                                    text = chip,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }

                if (config.showFolderSummaryBar) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "1 folder · 2 files · 6.4 MB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                if (viewMode == ViewMode.LIST) {
                    Column(verticalArrangement = Arrangement.spacedBy(previewSpacing)) {
                        sampleItems.forEachIndexed { idx, (name, isDir, accent) ->
                            val icon = when (idx) {
                                0 -> Icons.Rounded.Folder
                                1 -> Icons.Rounded.PictureAsPdf
                                else -> Icons.Rounded.Image
                            }
                            val sub = if (isDir) {
                                buildList {
                                    add("8 items")
                                    if (showFolderSizes && config.showFileSizes) add("14.2 MB")
                                    if (showFileTimestamps) add("Dec 2")
                                }.joinToString(" · ")
                            } else {
                                buildList {
                                    if (config.showFileTypeBadge) add(if (idx == 1) "PDF" else "IMAGE")
                                    if (config.showFileSizes) add(if (idx == 1) "2.1 MB" else "4.3 MB")
                                    if (showFileTimestamps) add("Dec 2")
                                }.joinToString(" · ")
                            }

                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = if (config.showItemBorders) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = previewPad),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (config.showSelectionCheckboxes) {
                                        Icon(
                                            Icons.Rounded.CheckBoxOutlineBlank,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(previewIconSize)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(previewIconSize * 0.56f),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = config.maxNameLines,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (sub.isNotEmpty()) {
                                            Text(
                                                text = sub,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val previewCols = (config.gridColumns.fixedCount ?: 2).coerceIn(2, 3)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(previewSpacing),
                    ) {
                        sampleItems.take(previewCols).forEachIndexed { idx, (name, isDir, accent) ->
                            val icon = when (idx) {
                                0 -> Icons.Rounded.Folder
                                1 -> Icons.Rounded.PictureAsPdf
                                else -> Icons.Rounded.Image
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                border = if (config.showItemBorders) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                } else {
                                    null
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(42.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(accent.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
                                    }
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = config.maxNameLines,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (config.showAddFab) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
