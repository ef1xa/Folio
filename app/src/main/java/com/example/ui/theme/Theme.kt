package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.model.CornerStyle
import com.example.model.SurfaceStyle
import com.example.model.ThemeConfig
import com.example.model.ThemeMode
import com.example.model.ThemePreset
import android.graphics.Color as AndroidColor

val LocalThemeConfig = staticCompositionLocalOf { ThemeConfig() }

private val FolioDarkColorScheme = darkColorScheme(
    primary = DarkCobaltPrimary,
    onPrimary = DarkCobaltOnPrimary,
    primaryContainer = DarkCobaltPrimaryContainer,
    onPrimaryContainer = DarkCobaltOnPrimaryContainer,
    secondary = DarkAmberSecondary,
    onSecondary = DarkAmberOnSecondary,
    secondaryContainer = DarkAmberSecondaryContainer,
    onSecondaryContainer = DarkAmberOnSecondaryContainer,
    tertiary = DarkTealTertiary,
    onTertiary = DarkTealOnTertiary,
    tertiaryContainer = DarkTealTertiaryContainer,
    onTertiaryContainer = DarkTealOnTertiaryContainer,
    error = DarkCrimsonError,
    onError = DarkCrimsonOnError,
    errorContainer = DarkCrimsonErrorContainer,
    onErrorContainer = DarkCrimsonOnErrorContainer,
    background = CharcoalBackground,
    onBackground = ChalkOnBackground,
    surface = CharcoalSurface,
    onSurface = ChalkOnBackground,
    surfaceVariant = CharcoalSurfaceContainer,
    onSurfaceVariant = DarkSlateVariant,
    surfaceContainerLowest = CharcoalBackground,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = CharcoalSurfaceContainer,
    surfaceContainerHigh = CharcoalSurfaceHigh,
    surfaceContainerHighest = DarkOutlineVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    inverseSurface = CharcoalSurfaceHigh,
    inverseOnSurface = ChalkOnBackground,
    inversePrimary = DarkCobaltPrimary,
)

private val FolioLightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = CobaltOnPrimary,
    primaryContainer = CobaltPrimaryContainer,
    onPrimaryContainer = CobaltOnPrimaryContainer,
    secondary = AmberSecondary,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberSecondaryContainer,
    onSecondaryContainer = AmberOnSecondaryContainer,
    tertiary = TealTertiary,
    onTertiary = TealOnTertiary,
    tertiaryContainer = TealTertiaryContainer,
    onTertiaryContainer = TealOnTertiaryContainer,
    error = CrimsonError,
    onError = CrimsonOnError,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = CrimsonOnErrorContainer,
    background = AlabasterBackground,
    onBackground = InkOnBackground,
    surface = PaperSurface,
    onSurface = InkOnBackground,
    surfaceVariant = PaperSurfaceContainer,
    onSurfaceVariant = SlateVariant,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceHigh,
    surfaceContainerHighest = HairlineOutlineVariant,
    outline = HairlineOutline,
    outlineVariant = HairlineOutlineVariant,
    inverseSurface = PaperSurfaceHigh,
    inverseOnSurface = InkOnBackground,
    inversePrimary = CobaltPrimary,
)

fun buildFolioShapes(cornerStyle: CornerStyle): Shapes = Shapes(
    extraSmall = RoundedCornerShape(cornerStyle.extraSmallDp.dp),
    small = RoundedCornerShape(cornerStyle.smallDp.dp),
    medium = RoundedCornerShape(cornerStyle.mediumDp.dp),
    large = RoundedCornerShape(cornerStyle.largeDp.dp),
    extraLarge = RoundedCornerShape(cornerStyle.extraLargeDp.dp),
)

private fun TextStyle.scaleFont(factor: Float): TextStyle {
    if (factor == 1f) return this
    return copy(
        fontSize = fontSize * factor,
        lineHeight = lineHeight * factor,
    )
}

private fun buildScaledTypography(scale: Float): Typography {
    if (scale == 1f) return FolioTypography
    return Typography(
        displaySmall = FolioTypography.displaySmall.scaleFont(scale),
        headlineMedium = FolioTypography.headlineMedium.scaleFont(scale),
        headlineSmall = FolioTypography.headlineSmall.scaleFont(scale),
        titleLarge = FolioTypography.titleLarge.scaleFont(scale),
        titleMedium = FolioTypography.titleMedium.scaleFont(scale),
        titleSmall = FolioTypography.titleSmall.scaleFont(scale),
        bodyLarge = FolioTypography.bodyLarge.scaleFont(scale),
        bodyMedium = FolioTypography.bodyMedium.scaleFont(scale),
        bodySmall = FolioTypography.bodySmall.scaleFont(scale),
        labelLarge = FolioTypography.labelLarge.scaleFont(scale),
        labelMedium = FolioTypography.labelMedium.scaleFont(scale),
        labelSmall = FolioTypography.labelSmall.scaleFont(scale),
    )
}

private fun contrastingInk(bg: Color): Color =
    if (bg.luminance() > 0.42f) Color(0xFF10131A) else Color(0xFFFFFFFF)

private fun shiftLightness(color: Color, targetLightness: Float, satMultiplier: Float = 1f): Color {
    val hsl = FloatArray(3)
    AndroidColor.colorToHSV(color.toArgb(), hsl)
    // Convert via RGB->HSL approximation using lerp for perceptual smoothness
    val clamped = targetLightness.coerceIn(0.05f, 0.96f)
    val base = Color(
        AndroidColor.HSVToColor(
            floatArrayOf(
                hsl[0],
                (hsl[1] * satMultiplier).coerceIn(0.08f, 1f),
                hsl[2].coerceIn(0.25f, 0.95f),
            )
        )
    )
    return if (clamped >= 0.5f) {
        lerp(base, Color.White, ((clamped - 0.5f) * 1.85f).coerceIn(0f, 0.92f))
    } else {
        lerp(Color.Black, base, (clamped * 2f).coerceIn(0.08f, 1f))
    }
}

private fun buildCustomColorScheme(
    config: ThemeConfig,
    darkTheme: Boolean,
): ColorScheme {
    val seedPrimary = Color(config.activePrimaryArgb)
    val seedSecondary = Color(config.activeSecondaryArgb)
    val seedTertiary = Color(config.activeTertiaryArgb)

    val useClassicCobalt = config.preset == ThemePreset.COBALT &&
        config.surfaceStyle == SurfaceStyle.WARM_PAPER &&
        !config.amoledPureBlack

    if (useClassicCobalt) {
        return if (darkTheme) FolioDarkColorScheme else FolioLightColorScheme
    }

    if (darkTheme) {
        val primary = shiftLightness(seedPrimary, 0.72f, 0.78f)
        val onPrimary = contrastingInk(primary)
        val primaryContainer = shiftLightness(seedPrimary, 0.24f, 0.9f)
        val onPrimaryContainer = lerp(primary, Color.White, 0.72f)

        val secondary = shiftLightness(seedSecondary, 0.74f, 0.8f)
        val onSecondary = contrastingInk(secondary)
        val secondaryContainer = shiftLightness(seedSecondary, 0.23f, 0.85f)
        val onSecondaryContainer = lerp(secondary, Color.White, 0.72f)

        val tertiary = shiftLightness(seedTertiary, 0.72f, 0.8f)
        val onTertiary = contrastingInk(tertiary)
        val tertiaryContainer = shiftLightness(seedTertiary, 0.22f, 0.85f)
        val onTertiaryContainer = lerp(tertiary, Color.White, 0.72f)

        val (bg, surf, surfLow, surfCont, surfHigh, surfHighest, outline, outlineVar, onSurfVar) = when {
            config.amoledPureBlack -> SurfaceTokens(
                bg = Color(0xFF000000),
                surf = Color(0xFF0B0D12),
                surfLow = Color(0xFF0F1218),
                surfCont = Color(0xFF151922),
                surfHigh = Color(0xFF1C222E),
                surfHighest = Color(0xFF262E3E),
                outline = Color(0xFF354055),
                outlineVar = Color(0xFF202736),
                onSurfVar = Color(0xFFA0AABF),
            )
            config.surfaceStyle == SurfaceStyle.CRISP_NEUTRAL -> SurfaceTokens(
                bg = Color(0xFF101114),
                surf = Color(0xFF17181C),
                surfLow = Color(0xFF1B1C21),
                surfCont = Color(0xFF212329),
                surfHigh = Color(0xFF292B32),
                surfHighest = Color(0xFF333640),
                outline = Color(0xFF474B57),
                outlineVar = Color(0xFF2D303A),
                onSurfVar = Color(0xFFA8ADB8),
            )
            config.surfaceStyle == SurfaceStyle.TINTED -> SurfaceTokens(
                bg = lerp(Color(0xFF0C1017), seedPrimary, 0.10f),
                surf = lerp(Color(0xFF141923), seedPrimary, 0.12f),
                surfLow = lerp(Color(0xFF171D28), seedPrimary, 0.13f),
                surfCont = lerp(Color(0xFF1D2432), seedPrimary, 0.15f),
                surfHigh = lerp(Color(0xFF252E3F), seedPrimary, 0.17f),
                surfHighest = lerp(Color(0xFF2E384D), seedPrimary, 0.19f),
                outline = lerp(Color(0xFF3B475E), seedPrimary, 0.25f),
                outlineVar = lerp(Color(0xFF283245), seedPrimary, 0.20f),
                onSurfVar = lerp(Color(0xFF9BA5B8), primary, 0.18f),
            )
            config.surfaceStyle == SurfaceStyle.HIGH_CONTRAST -> SurfaceTokens(
                bg = Color(0xFF07090D),
                surf = Color(0xFF11151E),
                surfLow = Color(0xFF141A24),
                surfCont = Color(0xFF1B2230),
                surfHigh = Color(0xFF242D40),
                surfHighest = Color(0xFF313D54),
                outline = Color(0xFF6B7B99),
                outlineVar = Color(0xFF46536D),
                onSurfVar = Color(0xFFC5CEE0),
            )
            else -> SurfaceTokens(
                bg = CharcoalBackground,
                surf = CharcoalSurface,
                surfLow = CharcoalSurface,
                surfCont = CharcoalSurfaceContainer,
                surfHigh = CharcoalSurfaceHigh,
                surfHighest = DarkOutlineVariant,
                outline = DarkOutline,
                outlineVar = DarkOutlineVariant,
                onSurfVar = DarkSlateVariant,
            )
        }

        return darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            error = DarkCrimsonError,
            onError = DarkCrimsonOnError,
            errorContainer = DarkCrimsonErrorContainer,
            onErrorContainer = DarkCrimsonOnErrorContainer,
            background = bg,
            onBackground = ChalkOnBackground,
            surface = surf,
            onSurface = ChalkOnBackground,
            surfaceVariant = surfCont,
            onSurfaceVariant = onSurfVar,
            surfaceContainerLowest = bg,
            surfaceContainerLow = surfLow,
            surfaceContainer = surfCont,
            surfaceContainerHigh = surfHigh,
            surfaceContainerHighest = surfHighest,
            outline = outline,
            outlineVariant = outlineVar,
            inverseSurface = surfHigh,
            inverseOnSurface = ChalkOnBackground,
            inversePrimary = primary,
        )
    } else {
        val primary = seedPrimary
        val onPrimary = contrastingInk(primary)
        val primaryContainer = lerp(seedPrimary, Color.White, 0.84f)
        val onPrimaryContainer = lerp(seedPrimary, Color.Black, 0.58f)

        val secondary = seedSecondary
        val onSecondary = contrastingInk(secondary)
        val secondaryContainer = lerp(seedSecondary, Color.White, 0.84f)
        val onSecondaryContainer = lerp(seedSecondary, Color.Black, 0.58f)

        val tertiary = seedTertiary
        val onTertiary = contrastingInk(tertiary)
        val tertiaryContainer = lerp(seedTertiary, Color.White, 0.84f)
        val onTertiaryContainer = lerp(seedTertiary, Color.Black, 0.58f)

        val (bg, surf, surfLow, surfCont, surfHigh, surfHighest, outline, outlineVar, onSurfVar) = when (config.surfaceStyle) {
            SurfaceStyle.CRISP_NEUTRAL -> SurfaceTokens(
                bg = Color(0xFFF7F8FA),
                surf = Color(0xFFFFFFFF),
                surfLow = Color(0xFFF3F4F7),
                surfCont = Color(0xFFECEEF2),
                surfHigh = Color(0xFFE3E6EC),
                surfHighest = Color(0xFFD8DCE5),
                outline = Color(0xFFC5CBD6),
                outlineVar = Color(0xFFE0E4EC),
                onSurfVar = Color(0xFF525A69),
            )
            SurfaceStyle.TINTED -> SurfaceTokens(
                bg = lerp(Color(0xFFF8F9FC), seedPrimary, 0.055f),
                surf = lerp(Color(0xFFFFFFFF), seedPrimary, 0.015f),
                surfLow = lerp(Color(0xFFF5F6FA), seedPrimary, 0.05f),
                surfCont = lerp(Color(0xFFEDF0F7), seedPrimary, 0.09f),
                surfHigh = lerp(Color(0xFFE4E8F2), seedPrimary, 0.13f),
                surfHighest = lerp(Color(0xFFDCE1EE), seedPrimary, 0.16f),
                outline = lerp(Color(0xFFC7CEDD), seedPrimary, 0.20f),
                outlineVar = lerp(Color(0xFFDEE3EE), seedPrimary, 0.14f),
                onSurfVar = lerp(Color(0xFF4F5768), seedPrimary, 0.18f),
            )
            SurfaceStyle.HIGH_CONTRAST -> SurfaceTokens(
                bg = Color(0xFFFFFFFF),
                surf = Color(0xFFFFFFFF),
                surfLow = Color(0xFFF4F5F8),
                surfCont = Color(0xFFEAECEF),
                surfHigh = Color(0xFFDFE2E8),
                surfHighest = Color(0xFFD0D4DC),
                outline = Color(0xFF5C6475),
                outlineVar = Color(0xFF9AA2B2),
                onSurfVar = Color(0xFF2D3340),
            )
            SurfaceStyle.WARM_PAPER -> SurfaceTokens(
                bg = AlabasterBackground,
                surf = PaperSurface,
                surfLow = PaperSurfaceLow,
                surfCont = PaperSurfaceContainer,
                surfHigh = PaperSurfaceHigh,
                surfHighest = HairlineOutlineVariant,
                outline = HairlineOutline,
                outlineVar = HairlineOutlineVariant,
                onSurfVar = SlateVariant,
            )
        }

        return lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            error = CrimsonError,
            onError = CrimsonOnError,
            errorContainer = CrimsonErrorContainer,
            onErrorContainer = CrimsonOnErrorContainer,
            background = bg,
            onBackground = InkOnBackground,
            surface = surf,
            onSurface = InkOnBackground,
            surfaceVariant = surfCont,
            onSurfaceVariant = onSurfVar,
            surfaceContainerLowest = surf,
            surfaceContainerLow = surfLow,
            surfaceContainer = surfCont,
            surfaceContainerHigh = surfHigh,
            surfaceContainerHighest = surfHighest,
            outline = outline,
            outlineVariant = outlineVar,
            inverseSurface = surfHigh,
            inverseOnSurface = InkOnBackground,
            inversePrimary = primary,
        )
    }
}

private data class SurfaceTokens(
    val bg: Color,
    val surf: Color,
    val surfLow: Color,
    val surfCont: Color,
    val surfHigh: Color,
    val surfHighest: Color,
    val outline: Color,
    val outlineVar: Color,
    val onSurfVar: Color,
)

@Composable
fun isFolioDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun FolioTheme(
    themeConfig: ThemeConfig = ThemeConfig(),
    content: @Composable () -> Unit,
) {
    val darkTheme = isFolioDarkTheme(themeConfig.themeMode)
    val context = LocalContext.current

    val colorScheme = remember(themeConfig, darkTheme) {
        when {
            themeConfig.useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val base = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                val harmonized = base.copy(
                    inverseSurface = base.surfaceContainerHigh,
                    inverseOnSurface = base.onSurface,
                    inversePrimary = base.primary,
                )
                if (darkTheme && themeConfig.amoledPureBlack) {
                    harmonized.copy(
                        background = Color(0xFF000000),
                        surface = Color(0xFF0B0D12),
                        surfaceContainerLowest = Color(0xFF000000),
                        surfaceContainerLow = Color(0xFF0F1218),
                        inverseSurface = Color(0xFF1C222E),
                    )
                } else {
                    harmonized
                }
            }
            else -> buildCustomColorScheme(themeConfig, darkTheme)
        }
    }

    val shapes = remember(themeConfig.cornerStyle) { buildFolioShapes(themeConfig.cornerStyle) }
    val typography = remember(themeConfig.fontScale) { buildScaledTypography(themeConfig.fontScale.scale) }

    CompositionLocalProvider(LocalThemeConfig provides themeConfig) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = shapes,
            content = content,
        )
    }
}
