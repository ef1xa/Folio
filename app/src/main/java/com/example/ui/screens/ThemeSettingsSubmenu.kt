package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ThemeGenerator
import com.example.model.CornerStyle
import com.example.model.FontScaleOption
import com.example.model.SurfaceStyle
import com.example.model.ThemeConfig
import com.example.model.ThemeMode
import com.example.model.ThemePreset
import com.example.model.ThemeStyle
import com.example.ui.components.StudioColorPicker
import com.example.ui.theme.FolderAmber
import com.example.ui.theme.PdfCrimson
import com.example.ui.theme.folioIconTint
import com.example.ui.theme.isFolioDarkTheme

private enum class StudioColorTarget(val label: String) {
    PRIMARY("Primary"),
    SECONDARY("Secondary"),
    TERTIARY("Tertiary"),
    ICONS("Icons"),
    TEXT("Text"),
}

private val ACCENT_QUICK_SWATCHES = listOf(
    0xFF1A3A85L, 0xFF2563EBL, 0xFF0284C7L, 0xFF06B6D4L,
    0xFF0F766EL, 0xFF10B981L, 0xFF6D28D9L, 0xFFEC4899L,
    0xFFBE123CL, 0xFFEA580CL, 0xFFD97706L, 0xFF475569L,
)

private val TEXT_QUICK_SWATCHES = listOf(
    0xFF10131AL, 0xFF1E293BL, 0xFF334155L, 0xFF1D3557L,
    0xFF1B4332L, 0xFF4A1D3BL, 0xFF432818L, 0xFFFFFFFFL,
    0xFFEAEEF5L, 0xFFE2E8F0L, 0xFFFDE68AL, 0xFFA5F3FCL,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeSettingsSubmenu(
    themeConfig: ThemeConfig,
    onUpdateTheme: ((ThemeConfig) -> ThemeConfig) -> Unit,
    onSaveAllSettings: () -> Unit,
    onResetTheme: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    var selectedTarget by remember { mutableStateOf(StudioColorTarget.PRIMARY) }
    var generatorSeed by remember { mutableIntStateOf(0) }
    val darkTheme = isFolioDarkTheme(themeConfig.themeMode)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("theme_settings_submenu"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Live Theme Studio Canvas Hero + Quick Mode Toggle
        item(key = "live_studio_hero") {
            ThemeStudioHeroCanvas(
                themeConfig = themeConfig,
                darkTheme = darkTheme,
                onSelectMode = { mode -> onUpdateTheme { it.copy(themeMode = mode) } },
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
            )
        }

        // 2. Theme Style Generator (Material, Glass, Aurora, Cyber Neon, Soft Pastel, Nordic, Sunset, Obsidian)
        item(key = "theme_style_generator") {
            SettingsSectionCard(
                icon = Icons.Rounded.AutoAwesome,
                title = "Theme Generator",
                subtitle = "Pick a visual style and generate cohesive themes on tap",
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = themeConfig.themeStyle.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = themeConfig.themeStyle.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = {
                            generatorSeed += 1
                            val seed = generatorSeed
                            onUpdateTheme { cfg ->
                                ThemeGenerator.generateVariation(
                                    style = cfg.themeStyle,
                                    current = cfg,
                                    variationIndex = seed,
                                )
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("theme_generator_remix_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Generate")
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("theme_style_carousel"),
                ) {
                    items(ThemeStyle.entries, key = { it.name }) { style ->
                        val isSelected = themeConfig.themeStyle == style && !themeConfig.useDynamicColor
                        ThemeStyleCard(
                            style = style,
                            selected = isSelected,
                            onClick = {
                                generatorSeed = 0
                                onUpdateTheme { cfg ->
                                    ThemeGenerator.applyStyleSignature(style, cfg)
                                }
                            },
                        )
                    }
                }
            }
        }

        // 3. Interactive Color Studio — Accents, Icons & Text Color Picker
        item(key = "color_elements_studio") {
            SettingsSectionCard(
                icon = Icons.Rounded.ColorLens,
                title = "Color Picker — Theme, Icons & Text",
                subtitle = "Customize accent colors, app icons, and interface text",
            ) {
                // Curated quick palette swatches strip
                val curatedPresets = remember { ThemePreset.entries.filter { it != ThemePreset.CUSTOM } }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    items(curatedPresets, key = { it.name }) { preset ->
                        val isSelected = !themeConfig.useDynamicColor && themeConfig.preset == preset
                        PaletteSwatchChip(
                            label = preset.label,
                            primary = Color(preset.primaryArgb),
                            secondary = Color(preset.secondaryArgb),
                            tertiary = Color(preset.tertiaryArgb),
                            selected = isSelected,
                            onClick = {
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
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Target Role Selector: Primary | Secondary | Tertiary | Icons | Text
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StudioColorTarget.entries.forEach { target ->
                        val dotColor = when (target) {
                            StudioColorTarget.PRIMARY -> Color(themeConfig.activePrimaryArgb)
                            StudioColorTarget.SECONDARY -> Color(themeConfig.activeSecondaryArgb)
                            StudioColorTarget.TERTIARY -> Color(themeConfig.activeTertiaryArgb)
                            StudioColorTarget.ICONS -> if (themeConfig.useCustomIconColor) {
                                Color(themeConfig.customIconArgb)
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                            StudioColorTarget.TEXT -> if (themeConfig.useCustomTextColor) {
                                Color(themeConfig.customTextArgb)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        }
                        val isOverridden = (target == StudioColorTarget.ICONS && themeConfig.useCustomIconColor) ||
                            (target == StudioColorTarget.TEXT && themeConfig.useCustomTextColor)

                        FilterChip(
                            selected = selectedTarget == target,
                            onClick = { selectedTarget = target },
                            leadingIcon = {
                                when (target) {
                                    StudioColorTarget.ICONS -> Icon(
                                        imageVector = Icons.Rounded.Apps,
                                        contentDescription = null,
                                        tint = dotColor,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    StudioColorTarget.TEXT -> Icon(
                                        imageVector = Icons.Rounded.Title,
                                        contentDescription = null,
                                        tint = dotColor,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    else -> Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = if (isOverridden) "${target.label} •" else target.label,
                                    fontWeight = if (selectedTarget == target) FontWeight.SemiBold else FontWeight.Medium,
                                )
                            },
                            modifier = Modifier.testTag("studio_color_target_${target.name.lowercase()}"),
                        )
                    }
                }

                // Enable / Auto Toggle for Icons or Text Color
                if (selectedTarget == StudioColorTarget.ICONS) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom Icon Color",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = if (themeConfig.useCustomIconColor) {
                                        "Recoloring file, folder, toolbar & navigation icons"
                                    } else {
                                        "Using automatic theme & file-type icon colors"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (themeConfig.useCustomIconColor) {
                                TextButton(
                                    onClick = {
                                        onUpdateTheme { it.copy(useCustomIconColor = false) }
                                    },
                                    modifier = Modifier.testTag("reset_custom_icon_color_button"),
                                ) {
                                    Text("Auto")
                                }
                            }
                            Switch(
                                checked = themeConfig.useCustomIconColor,
                                onCheckedChange = { enabled ->
                                    onUpdateTheme { it.copy(useCustomIconColor = enabled) }
                                },
                                modifier = Modifier.testTag("custom_icon_color_switch"),
                            )
                        }
                    }
                } else if (selectedTarget == StudioColorTarget.TEXT) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom Text Color",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = if (themeConfig.useCustomTextColor) {
                                        "Applying your chosen color to headings, files & labels"
                                    } else {
                                        "Using automatic high-contrast text color"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (themeConfig.useCustomTextColor) {
                                TextButton(
                                    onClick = {
                                        onUpdateTheme { it.copy(useCustomTextColor = false) }
                                    },
                                    modifier = Modifier.testTag("reset_custom_text_color_button"),
                                ) {
                                    Text("Auto")
                                }
                            }
                            Switch(
                                checked = themeConfig.useCustomTextColor,
                                onCheckedChange = { enabled ->
                                    onUpdateTheme { cfg ->
                                        val smartDefaultText = if (darkTheme) 0xFFEAEEF5L else 0xFF141821L
                                        cfg.copy(
                                            useCustomTextColor = enabled,
                                            customTextArgb = if (enabled && cfg.customTextArgb == 0L) smartDefaultText else cfg.customTextArgb,
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("custom_text_color_switch"),
                            )
                        }
                    }
                }

                // Active 2D Studio Color Picker
                val activeArgb = when (selectedTarget) {
                    StudioColorTarget.PRIMARY -> themeConfig.activePrimaryArgb
                    StudioColorTarget.SECONDARY -> themeConfig.activeSecondaryArgb
                    StudioColorTarget.TERTIARY -> themeConfig.activeTertiaryArgb
                    StudioColorTarget.ICONS -> themeConfig.customIconArgb
                    StudioColorTarget.TEXT -> themeConfig.customTextArgb
                }

                StudioColorPicker(
                    roleKey = selectedTarget.name.lowercase(),
                    roleLabel = selectedTarget.label,
                    colorArgb = activeArgb,
                    quickSwatches = if (selectedTarget == StudioColorTarget.TEXT) {
                        TEXT_QUICK_SWATCHES
                    } else {
                        ACCENT_QUICK_SWATCHES
                    },
                    contrastReferenceColor = if (selectedTarget == StudioColorTarget.TEXT) {
                        MaterialTheme.colorScheme.surface
                    } else {
                        null
                    },
                    onColorChanged = { newArgb ->
                        onUpdateTheme { cfg ->
                            when (selectedTarget) {
                                StudioColorTarget.PRIMARY -> cfg.copy(
                                    useDynamicColor = false,
                                    preset = ThemePreset.CUSTOM,
                                    customPrimaryArgb = newArgb,
                                )
                                StudioColorTarget.SECONDARY -> cfg.copy(
                                    useDynamicColor = false,
                                    preset = ThemePreset.CUSTOM,
                                    customSecondaryArgb = newArgb,
                                )
                                StudioColorTarget.TERTIARY -> cfg.copy(
                                    useDynamicColor = false,
                                    preset = ThemePreset.CUSTOM,
                                    customTertiaryArgb = newArgb,
                                )
                                StudioColorTarget.ICONS -> cfg.copy(
                                    useCustomIconColor = true,
                                    customIconArgb = newArgb,
                                )
                                StudioColorTarget.TEXT -> cfg.copy(
                                    useCustomTextColor = true,
                                    customTextArgb = newArgb,
                                )
                            }
                        }
                    },
                )
            }
        }

        // 4. Surfaces, Shapes, Dynamic Color & Typography
        item(key = "surface_shape_typography_card") {
            SettingsSectionCard(
                icon = Icons.Rounded.RoundedCorner,
                title = "Surfaces, Geometry & Display",
                subtitle = "Fine-tune surface depth, corner radius & typography",
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SettingsSwitchRow(
                        title = "Material You Wallpaper Colors",
                        subtitle = "Adapt Folio's palette dynamically to your system wallpaper",
                        checked = themeConfig.useDynamicColor,
                        onCheckedChange = { enabled ->
                            onUpdateTheme { it.copy(useDynamicColor = enabled) }
                        },
                        testTagName = "theme_dynamic_color_switch",
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                SettingsSwitchRow(
                    title = "Pure Black Dark Mode (AMOLED)",
                    subtitle = "Use true #000000 backgrounds when dark mode is active",
                    checked = themeConfig.amoledPureBlack,
                    onCheckedChange = { enabled ->
                        onUpdateTheme { it.copy(amoledPureBlack = enabled) }
                    },
                    testTagName = "theme_amoled_switch",
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                            tint = folioIconTint(MaterialTheme.colorScheme.primary),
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

        // 5. Save All Settings & Reset Actions
        item(key = "save_and_reset_theme_row") {
            Row(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onSaveAllSettings,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("theme_studio_save_all_button"),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save All Settings")
                }
                OutlinedButton(
                    onClick = {
                        generatorSeed = 0
                        onResetTheme()
                    },
                    modifier = Modifier.testTag("reset_theme_defaults_button"),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset")
                }
            }
        }
    }
}

@Composable
private fun ThemeStudioHeroCanvas(
    themeConfig: ThemeConfig,
    darkTheme: Boolean,
    onSelectMode: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isGlass = themeConfig.themeStyle == ThemeStyle.GLASS || themeConfig.themeStyle == ThemeStyle.AURORA
    val folderTint = if (themeConfig.useCustomIconColor) Color(themeConfig.customIconArgb) else FolderAmber
    val docTint = if (themeConfig.useCustomIconColor) Color(themeConfig.customIconArgb) else PdfCrimson

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surface,
        border = BorderStroke(
            width = if (isGlass) 1.25.dp else 1.dp,
            color = if (isGlass) {
                if (darkTheme) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.85f)
            } else {
                scheme.outlineVariant
            },
        ),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("theme_live_preview_card"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            scheme.primary.copy(alpha = if (isGlass) 0.24f else 0.14f),
                            scheme.surface,
                            scheme.secondary.copy(alpha = if (isGlass) 0.22f else 0.10f),
                            scheme.tertiary.copy(alpha = if (isGlass) 0.20f else 0.08f),
                        ),
                    ),
                ),
        ) {
            // Subtle decorative ambient orbs behind preview window
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(scheme.primary.copy(alpha = if (isGlass) 0.30f else 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.16f),
                        radius = size.width * 0.45f,
                    ),
                    center = Offset(size.width * 0.12f, size.height * 0.16f),
                    radius = size.width * 0.45f,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(scheme.tertiary.copy(alpha = if (isGlass) 0.28f else 0.12f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.82f),
                        radius = size.width * 0.48f,
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.82f),
                    radius = size.width * 0.48f,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header row: Studio title + style pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(scheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                tint = folioIconTint(scheme.primary),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = "Theme Studio",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = buildString {
                                    append(if (themeConfig.useDynamicColor) "Material You" else themeConfig.themeStyle.label)
                                    if (themeConfig.useCustomIconColor) append(" · Custom Icons")
                                    if (themeConfig.useCustomTextColor) append(" · Custom Text")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    ThemePaletteOrb(
                        primary = scheme.primary,
                        secondary = scheme.secondary,
                        tertiary = scheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                }

                // Mini Interactive Folio Preview Mockup Card
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (isGlass) {
                        if (darkTheme) Color(0xFF141B29).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.76f)
                    } else {
                        scheme.surface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isGlass) {
                            if (darkTheme) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.90f)
                        } else {
                            scheme.outlineVariant
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Preview Folder Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = if (themeConfig.compactListDensity) 1.dp else 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(folderTint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = folderTint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Projects & Studio",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "18 items · 64.2 MB · ${themeConfig.cornerStyle.label}",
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
                                    text = "Pinned",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.65f))

                        // Preview Document Row + Action Pill
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(docTint.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = docTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Brand_Guide_2026.pdf",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "PDF · 3.8 MB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = scheme.primary,
                            ) {
                                Text(
                                    text = "+ New",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                // Integrated Light / System / Dark Pill Switcher
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = themeConfig.themeMode == mode
                        val icon = when (mode) {
                            ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                            ThemeMode.LIGHT -> Icons.Rounded.LightMode
                            ThemeMode.DARK -> Icons.Rounded.DarkMode
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) {
                                scheme.primaryContainer
                            } else {
                                scheme.surface.copy(alpha = 0.72f)
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) scheme.primary else scheme.outlineVariant,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onSelectMode(mode) }
                                .testTag("theme_mode_${mode.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = mode.label,
                                    tint = if (selected) folioIconTint(scheme.primary) else scheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeStyleCard(
    style: ThemeStyle,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bgStart = Color(style.previewBgStart)
    val bgEnd = Color(style.previewBgEnd)
    val accent = Color(style.previewAccent)
    val secondary = Color(style.previewSecondary)
    val isDarkCard = bgStart.luminance() < 0.25f

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .width(126.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick)
            .testTag("theme_style_${style.name.lowercase()}"),
    ) {
        Column {
            // Miniature visual artboard preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
                    .background(Brush.linearGradient(listOf(bgStart, bgEnd)))
                    .padding(10.dp),
            ) {
                // Mini frosted or elevated card inside artboard
                val cardBg = when {
                    style.isTranslucent -> Color.White.copy(alpha = 0.28f)
                    isDarkCard -> Color.White.copy(alpha = 0.10f)
                    else -> Color.White.copy(alpha = 0.90f)
                }
                val cardBorder = if (style.isTranslucent) {
                    Color.White.copy(alpha = 0.55f)
                } else {
                    accent.copy(alpha = 0.35f)
                }
                Surface(
                    shape = RoundedCornerShape(if (style == ThemeStyle.NEON || style == ThemeStyle.OBSIDIAN) 6.dp else 12.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(secondary),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isDarkCard || style.isTranslucent) Color.White.copy(alpha = 0.80f) else Color(0xFF1E293B).copy(alpha = 0.65f)),
                        )
                    }
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = style.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = style.tagline,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ThemePaletteOrb(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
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
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                ThemePaletteOrb(
                    primary = primary,
                    secondary = secondary,
                    tertiary = tertiary,
                    modifier = Modifier.fillMaxSize(),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (primary.luminance() > 0.45f) Color.Black else Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}
