package com.example.model

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class ThemePreset(
    val label: String,
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val tertiaryArgb: Long,
) {
    COBALT("Cobalt", 0xFF1A3A85L, 0xFFC26D08L, 0xFF0F766EL),
    EMERALD("Emerald", 0xFF0F766EL, 0xFF059669L, 0xFF0284C7L),
    CRIMSON("Ruby", 0xFFBE123CL, 0xFFD97706L, 0xFF7C3AEDL),
    AMETHYST("Amethyst", 0xFF6D28D9L, 0xFFDB2777L, 0xFF2563EBL),
    AMBER("Ochre", 0xFFB45309L, 0xFF0F766EL, 0xFFDC2626L),
    OCEAN("Ocean", 0xFF0369A1L, 0xFF0D9488L, 0xFF4F46E5L),
    ROSE("Rose", 0xFFBE185DL, 0xFF7C3AEDL, 0xFF0D9488L),
    SLATE("Graphite", 0xFF334155L, 0xFF0284C7L, 0xFF059669L),
    CUSTOM("Custom", 0xFF1A3A85L, 0xFFC26D08L, 0xFF0F766EL),
}

enum class SurfaceStyle(val label: String) {
    WARM_PAPER("Warm Paper"),
    CRISP_NEUTRAL("Crisp Neutral"),
    TINTED("Accent Tinted"),
    HIGH_CONTRAST("High Contrast"),
}

enum class CornerStyle(
    val label: String,
    val extraSmallDp: Int,
    val smallDp: Int,
    val mediumDp: Int,
    val largeDp: Int,
    val extraLargeDp: Int,
) {
    SHARP("Sharp", 4, 6, 8, 12, 16),
    BALANCED("Balanced", 6, 10, 14, 20, 26),
    ROUNDED("Rounded", 10, 16, 22, 28, 34),
}

enum class FontScaleOption(val label: String, val scale: Float) {
    COMPACT("Compact", 0.90f),
    STANDARD("Default", 1.00f),
    LARGE("Large", 1.12f),
}

data class ThemeConfig(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val preset: ThemePreset = ThemePreset.COBALT,
    val useDynamicColor: Boolean = false,
    val amoledPureBlack: Boolean = false,
    val customPrimaryArgb: Long = ThemePreset.COBALT.primaryArgb,
    val customSecondaryArgb: Long = ThemePreset.COBALT.secondaryArgb,
    val customTertiaryArgb: Long = ThemePreset.COBALT.tertiaryArgb,
    val surfaceStyle: SurfaceStyle = SurfaceStyle.WARM_PAPER,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val fontScale: FontScaleOption = FontScaleOption.STANDARD,
    val compactListDensity: Boolean = false,
) {
    val activePrimaryArgb: Long
        get() = if (preset == ThemePreset.CUSTOM) customPrimaryArgb else preset.primaryArgb

    val activeSecondaryArgb: Long
        get() = if (preset == ThemePreset.CUSTOM) customSecondaryArgb else preset.secondaryArgb

    val activeTertiaryArgb: Long
        get() = if (preset == ThemePreset.CUSTOM) customTertiaryArgb else preset.tertiaryArgb
}
