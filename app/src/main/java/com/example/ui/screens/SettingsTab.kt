package com.example.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CornerStyle
import com.example.model.FontScaleOption
import com.example.model.SurfaceStyle
import com.example.model.ThemeConfig
import com.example.model.ThemeMode
import com.example.model.ThemePreset
import java.util.Locale
import android.graphics.Color as AndroidColor

private enum class CustomColorRole(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary"),
    TERTIARY("Tertiary"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsTab(
    themeConfig: ThemeConfig,
    dragAndDropEnabled: Boolean,
    showQuickShelf: Boolean,
    recycleBinEnabled: Boolean,
    appLoggingEnabled: Boolean,
    appLogCount: Int,
    onUpdateTheme: ((ThemeConfig) -> ThemeConfig) -> Unit,
    onResetTheme: () -> Unit,
    onToggleDragAndDrop: (Boolean) -> Unit,
    onToggleQuickShelf: () -> Unit,
    onToggleRecycleBin: (Boolean) -> Unit,
    onToggleAppLogging: (Boolean) -> Unit,
    onOpenAppLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCustomStudio by remember(themeConfig.preset) {
        mutableStateOf(themeConfig.preset == ThemePreset.CUSTOM)
    }
    var selectedRole by remember { mutableStateOf(CustomColorRole.PRIMARY) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Live Mini Theme Preview Card
        item(key = "live_theme_preview") {
            ThemeLivePreviewCard(
                themeConfig = themeConfig,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
            )
        }

        // 2. Appearance Mode, Dynamic Color & AMOLED Card
        item(key = "appearance_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.Palette,
                title = "Appearance",
                subtitle = "Light, dark, wallpaper colors & OLED contrast",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = themeConfig.themeMode == mode
                        val modeIcon = when (mode) {
                            ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                            ThemeMode.LIGHT -> Icons.Rounded.LightMode
                            ThemeMode.DARK -> Icons.Rounded.DarkMode
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    onUpdateTheme { it.copy(themeMode = mode) }
                                }
                                .testTag("theme_mode_${mode.name.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = mode.label,
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsSwitchRow(
                        title = "Material You Wallpaper Colors",
                        subtitle = "Match Folio's palette to your Android system wallpaper",
                        checked = themeConfig.useDynamicColor,
                        onCheckedChange = { enabled ->
                            onUpdateTheme { it.copy(useDynamicColor = enabled) }
                        },
                        testTagName = "theme_dynamic_color_switch",
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingsSwitchRow(
                    title = "Pure Black Dark Mode (AMOLED)",
                    subtitle = "Use true #000000 backgrounds when dark mode is active",
                    checked = themeConfig.amoledPureBlack,
                    onCheckedChange = { enabled ->
                        onUpdateTheme { it.copy(amoledPureBlack = enabled) }
                    },
                    testTagName = "theme_amoled_switch",
                )
            }
        }

        // 3. Color Palette & Custom Color Studio Card
        item(key = "color_palette_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.ColorLens,
                title = "Color Palette & Custom Studio",
                subtitle = if (themeConfig.useDynamicColor) {
                    "Tap any swatch to switch from wallpaper colors to a custom palette"
                } else {
                    "Pick a curated studio theme or craft your own accent colors"
                },
            ) {
                val curatedPresets = remember { ThemePreset.entries.filter { it != ThemePreset.CUSTOM } }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    curatedPresets.forEach { preset ->
                        val isSelected = !themeConfig.useDynamicColor && themeConfig.preset == preset
                        PaletteSwatchChip(
                            label = preset.label,
                            primary = Color(preset.primaryArgb),
                            secondary = Color(preset.secondaryArgb),
                            tertiary = Color(preset.tertiaryArgb),
                            selected = isSelected,
                            onClick = {
                                showCustomStudio = false
                                onUpdateTheme {
                                    it.copy(
                                        useDynamicColor = false,
                                        preset = preset,
                                        customPrimaryArgb = preset.primaryArgb,
                                        customSecondaryArgb = preset.secondaryArgb,
                                        customTertiaryArgb = preset.tertiaryArgb,
                                    )
                                }
                            },
                            modifier = Modifier.testTag("theme_preset_${preset.name.lowercase()}"),
                        )
                    }

                    // Custom Palette Trigger Chip
                    val isCustomSelected = !themeConfig.useDynamicColor && themeConfig.preset == ThemePreset.CUSTOM
                    PaletteSwatchChip(
                        label = "Custom",
                        primary = Color(themeConfig.customPrimaryArgb),
                        secondary = Color(themeConfig.customSecondaryArgb),
                        tertiary = Color(themeConfig.customTertiaryArgb),
                        selected = isCustomSelected,
                        isCustom = true,
                        onClick = {
                            showCustomStudio = true
                            onUpdateTheme {
                                it.copy(
                                    useDynamicColor = false,
                                    preset = ThemePreset.CUSTOM,
                                )
                            }
                        },
                        modifier = Modifier.testTag("theme_preset_custom"),
                    )
                }

                AnimatedVisibility(visible = showCustomStudio || (!themeConfig.useDynamicColor && themeConfig.preset == ThemePreset.CUSTOM)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CustomColorRole.entries.forEach { role ->
                                val roleColor = when (role) {
                                    CustomColorRole.PRIMARY -> Color(themeConfig.customPrimaryArgb)
                                    CustomColorRole.SECONDARY -> Color(themeConfig.customSecondaryArgb)
                                    CustomColorRole.TERTIARY -> Color(themeConfig.customTertiaryArgb)
                                }
                                FilterChip(
                                    selected = selectedRole == role,
                                    onClick = { selectedRole = role },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(roleColor)
                                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                        )
                                    },
                                    label = { Text(role.label) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("custom_color_role_${role.name.lowercase()}"),
                                )
                            }
                        }

                        val activeArgb = when (selectedRole) {
                            CustomColorRole.PRIMARY -> themeConfig.customPrimaryArgb
                            CustomColorRole.SECONDARY -> themeConfig.customSecondaryArgb
                            CustomColorRole.TERTIARY -> themeConfig.customTertiaryArgb
                        }

                        CustomHsvColorPicker(
                            role = selectedRole,
                            colorArgb = activeArgb,
                            onColorChanged = { newArgb ->
                                onUpdateTheme { cfg ->
                                    when (selectedRole) {
                                        CustomColorRole.PRIMARY -> cfg.copy(
                                            useDynamicColor = false,
                                            preset = ThemePreset.CUSTOM,
                                            customPrimaryArgb = newArgb,
                                        )
                                        CustomColorRole.SECONDARY -> cfg.copy(
                                            useDynamicColor = false,
                                            preset = ThemePreset.CUSTOM,
                                            customSecondaryArgb = newArgb,
                                        )
                                        CustomColorRole.TERTIARY -> cfg.copy(
                                            useDynamicColor = false,
                                            preset = ThemePreset.CUSTOM,
                                            customTertiaryArgb = newArgb,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        // 4. Surfaces, Corner Style & Typography Card
        item(key = "surface_shape_typography_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.RoundedCorner,
                title = "Surfaces, Shapes & Text",
                subtitle = "Fine-tune card corners, background tones & density",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Surface Tone",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SurfaceStyle.entries.forEach { style ->
                            FilterChip(
                                selected = themeConfig.surfaceStyle == style,
                                onClick = {
                                    onUpdateTheme { it.copy(useDynamicColor = false, surfaceStyle = style) }
                                },
                                label = { Text(style.label) },
                                modifier = Modifier.testTag("surface_style_${style.name.lowercase()}"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Corner Roundness",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CornerStyle.entries.forEach { corner ->
                            FilterChip(
                                selected = themeConfig.cornerStyle == corner,
                                onClick = {
                                    onUpdateTheme { it.copy(cornerStyle = corner) }
                                },
                                label = { Text(corner.label) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("corner_style_${corner.name.lowercase()}"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatSize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Interface Text Size",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FontScaleOption.entries.forEach { opt ->
                            FilterChip(
                                selected = themeConfig.fontScale == opt,
                                onClick = {
                                    onUpdateTheme { it.copy(fontScale = opt) }
                                },
                                label = { Text(opt.label) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("font_scale_${opt.name.lowercase()}"),
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SettingsSwitchRow(
                    title = "Compact File List Density",
                    subtitle = "Fit more files and folders on screen at once",
                    checked = themeConfig.compactListDensity,
                    onCheckedChange = { compact ->
                        onUpdateTheme { it.copy(compactListDensity = compact) }
                    },
                    testTagName = "theme_compact_density_switch",
                )
            }
        }

        // 5. File Interactions & Gestures Card (Drag-and-Drop toggle + workspace options)
        item(key = "file_interactions_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.TouchApp,
                title = "File Interactions",
                subtitle = "Control drag-and-drop gestures, shelves & safety tools",
            ) {
                SettingsSwitchRow(
                    title = "Drag and Drop Files",
                    subtitle = if (dragAndDropEnabled) {
                        "Drag handles and long-press dragging are active for moving, copying, cutting, or trashing files."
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

        // 6. Reset Theme Action
        item(key = "reset_theme_row") {
            OutlinedButton(
                onClick = {
                    showCustomStudio = false
                    onResetTheme()
                },
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .testTag("reset_theme_defaults_button"),
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reset Theme to Studio Defaults")
            }
        }
    }
}

@Composable
private fun ThemeLivePreviewCard(
    themeConfig: ThemeConfig,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("theme_live_preview_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            scheme.primaryContainer.copy(alpha = 0.42f),
                            scheme.surface,
                            scheme.tertiaryContainer.copy(alpha = 0.28f),
                        )
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Live Theme Preview",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = scheme.primary,
                ) {
                    val badgeLabel = if (themeConfig.useDynamicColor) {
                        "Material You"
                    } else {
                        themeConfig.preset.label
                    }
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Miniature File Card Preview
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = scheme.surface,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 12.dp,
                            vertical = if (themeConfig.compactListDensity) 8.dp else 12.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(scheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Projects & Deliverables",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "14 items · ${themeConfig.surfaceStyle.label} · ${themeConfig.cornerStyle.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = scheme.secondaryContainer,
                    ) {
                        Text(
                            text = "Accent",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = scheme.tertiaryContainer,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = scheme.onTertiaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Report_2026.pdf",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = scheme.primary,
                ) {
                    Text(
                        text = "+ Add",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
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
private fun SettingsSwitchRow(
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

@Composable
private fun PaletteSwatchChip(
    label: String,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCustom: Boolean = false,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.75.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = primary,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset.Zero,
                        size = Size(size.width, size.height),
                    )
                    drawArc(
                        color = secondary,
                        startAngle = 0f,
                        sweepAngle = 90f,
                        useCenter = true,
                        topLeft = Offset.Zero,
                        size = Size(size.width, size.height),
                    )
                    drawArc(
                        color = tertiary,
                        startAngle = 90f,
                        sweepAngle = 90f,
                        useCenter = true,
                        topLeft = Offset.Zero,
                        size = Size(size.width, size.height),
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (primary.luminance() > 0.45f) Color.Black else Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                } else if (isCustom) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = if (primary.luminance() > 0.45f) Color.Black else Color.White,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun CustomHsvColorPicker(
    role: CustomColorRole,
    colorArgb: Long,
    onColorChanged: (Long) -> Unit,
) {
    val initialHsv = remember(role) {
        FloatArray(3).also { AndroidColor.colorToHSV(colorArgb.toInt(), it) }
    }
    var hue by remember(role) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(role) { mutableFloatStateOf(initialHsv[1].coerceIn(0.10f, 1f)) }
    var value by remember(role) { mutableFloatStateOf(initialHsv[2].coerceIn(0.20f, 0.95f)) }
    var hexInput by remember(role) {
        mutableStateOf(formatHexColor(colorArgb))
    }

    // Keep synced if external reset happens
    LaunchedEffect(colorArgb, role) {
        val formatted = formatHexColor(colorArgb)
        if (!hexInput.equals(formatted, ignoreCase = true)) {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(colorArgb.toInt(), hsv)
            hue = hsv[0]
            saturation = hsv[1].coerceIn(0.10f, 1f)
            value = hsv[2].coerceIn(0.20f, 0.95f)
            hexInput = formatted
        }
    }

    fun emitHsv(h: Float, s: Float, v: Float) {
        val rgbInt = AndroidColor.HSVToColor(floatArrayOf(h, s, v))
        val argbLong = rgbInt.toLong() and 0xFFFFFFFFL
        hexInput = formatHexColor(argbLong)
        onColorChanged(argbLong)
    }

    val previewColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)))
    val rainbowColors = remember {
        listOf(
            Color.Red,
            Color.Yellow,
            Color.Green,
            Color.Cyan,
            Color.Blue,
            Color.Magenta,
            Color.Red,
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Color preview swatch + Hex input field
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(previewColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium),
            )
            OutlinedTextField(
                value = hexInput,
                onValueChange = { raw ->
                    val cleaned = raw.uppercase(Locale.US).filter { it in "0123456789ABCDEF#" }.take(7)
                    hexInput = cleaned
                    parseHexColorOrNull(cleaned)?.let { parsedArgb ->
                        val hsv = FloatArray(3)
                        AndroidColor.colorToHSV(parsedArgb.toInt(), hsv)
                        hue = hsv[0]
                        saturation = hsv[1].coerceIn(0.10f, 1f)
                        value = hsv[2].coerceIn(0.20f, 0.95f)
                        onColorChanged(parsedArgb)
                    }
                },
                singleLine = true,
                label = { Text("${role.label} Hex") },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_color_hex_input"),
            )
        }

        // Hue Spectrum Bar + Slider
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Hue", style = MaterialTheme.typography.labelMedium)
                Text("${hue.toInt()}°", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(rainbowColors)),
            )
            Slider(
                value = hue,
                onValueChange = {
                    hue = it
                    emitHsv(hue, saturation, value)
                },
                valueRange = 0f..360f,
                colors = SliderDefaults.colors(
                    thumbColor = previewColor,
                    activeTrackColor = previewColor,
                ),
                modifier = Modifier.testTag("custom_color_hue_slider"),
            )
        }

        // Saturation Slider
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Saturation", style = MaterialTheme.typography.labelMedium)
                Text("${(saturation * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = saturation,
                onValueChange = {
                    saturation = it
                    emitHsv(hue, saturation, value)
                },
                valueRange = 0.10f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = previewColor,
                    activeTrackColor = previewColor,
                ),
                modifier = Modifier.testTag("custom_color_saturation_slider"),
            )
        }

        // Brightness / Lightness Slider
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Brightness", style = MaterialTheme.typography.labelMedium)
                Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = value,
                onValueChange = {
                    value = it
                    emitHsv(hue, saturation, value)
                },
                valueRange = 0.20f..0.95f,
                colors = SliderDefaults.colors(
                    thumbColor = previewColor,
                    activeTrackColor = previewColor,
                ),
                modifier = Modifier.testTag("custom_color_brightness_slider"),
            )
        }
    }
}

private fun formatHexColor(argb: Long): String {
    val rgb = argb.toInt() and 0x00FFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

private fun parseHexColorOrNull(input: String): Long? {
    val stripped = input.removePrefix("#")
    if (stripped.length != 6) return null
    val rgb = stripped.toLongOrNull(16) ?: return null
    return 0xFF000000L or rgb
}
