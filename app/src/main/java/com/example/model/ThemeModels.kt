package com.example.model

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class ThemeStyle(
    val label: String,
    val tagline: String,
    val previewBgStart: Long,
    val previewBgEnd: Long,
    val previewAccent: Long,
    val previewSecondary: Long,
    val isTranslucent: Boolean = false,
) {
    MATERIAL(
        label = "Material",
        tagline = "Tonal M3 elevation & crisp balance",
        previewBgStart = 0xFFEEF3FFL,
        previewBgEnd = 0xFFDCE6FFL,
        previewAccent = 0xFF2563EBL,
        previewSecondary = 0xFF0D9488L,
    ),
    GLASS(
        label = "Glass",
        tagline = "Frosted translucent layers & soft glow",
        previewBgStart = 0xFF38BDF8L,
        previewBgEnd = 0xFFA855F7L,
        previewAccent = 0xFF0284C7L,
        previewSecondary = 0xFF9333EAL,
        isTranslucent = true,
    ),
    IOS(
        label = "iOS",
        tagline = "Grouped cards, crisp blur & system blue",
        previewBgStart = 0xFFF2F2F7L,
        previewBgEnd = 0xFFE5E5EAL,
        previewAccent = 0xFF007AFFL,
        previewSecondary = 0xFF5856D6L,
        isTranslucent = true,
    ),
    AURORA(
        label = "Aurora",
        tagline = "Luminous mesh gradients & vivid accents",
        previewBgStart = 0xFF0F766EL,
        previewBgEnd = 0xFF4F46E5L,
        previewAccent = 0xFF14B8A6L,
        previewSecondary = 0xFF6366F1L,
        isTranslucent = true,
    ),
    NEON(
        label = "Cyber Neon",
        tagline = "Electric highlights on deep midnight",
        previewBgStart = 0xFF0B1026L,
        previewBgEnd = 0xFF2E1065L,
        previewAccent = 0xFF06B6D4L,
        previewSecondary = 0xFFEC4899L,
    ),
    PASTEL(
        label = "Soft Pastel",
        tagline = "Dreamy muted hues & plush corners",
        previewBgStart = 0xFFFCE7F3L,
        previewBgEnd = 0xFFE0E7FFL,
        previewAccent = 0xFF8B5CF6L,
        previewSecondary = 0xFFEC4899L,
    ),
    NORDIC(
        label = "Nordic Frost",
        tagline = "Glacial slate & calm Scandinavian minimalism",
        previewBgStart = 0xFFE2E8F0L,
        previewBgEnd = 0xFFCBD5E1L,
        previewAccent = 0xFF3B6E8CL,
        previewSecondary = 0xFF5E81ACL,
    ),
    SUNSET(
        label = "Warm Sunset",
        tagline = "Golden terracotta & sunlit amber glow",
        previewBgStart = 0xFFFFEDD5L,
        previewBgEnd = 0xFFFECDD3L,
        previewAccent = 0xFFEA580CL,
        previewSecondary = 0xFFE11D48L,
    ),
    OBSIDIAN(
        label = "Obsidian Luxe",
        tagline = "Sleek dark obsidian with metallic gold",
        previewBgStart = 0xFF09090BL,
        previewBgEnd = 0xFF27272AL,
        previewAccent = 0xFFD97706L,
        previewSecondary = 0xFFA1A1AAL,
    ),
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
    val themeStyle: ThemeStyle = ThemeStyle.MATERIAL,
    val preset: ThemePreset = ThemePreset.COBALT,
    val useDynamicColor: Boolean = false,
    val amoledPureBlack: Boolean = false,
    val customPrimaryArgb: Long = ThemePreset.COBALT.primaryArgb,
    val customSecondaryArgb: Long = ThemePreset.COBALT.secondaryArgb,
    val customTertiaryArgb: Long = ThemePreset.COBALT.tertiaryArgb,
    val useCustomIconColor: Boolean = false,
    val customIconArgb: Long = ThemePreset.COBALT.primaryArgb,
    val useCustomTextColor: Boolean = false,
    val customTextArgb: Long = 0xFF141821L,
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
