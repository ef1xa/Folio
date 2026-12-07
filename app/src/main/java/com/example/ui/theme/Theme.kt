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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import com.example.model.ThemeStyle
import android.graphics.Color as AndroidColor

val LocalThemeConfig = staticCompositionLocalOf { ThemeConfig() }

/**
 * Resolves the active icon color: returns the user's custom picked icon color when enabled
 * in Theme Studio, or [defaultTint] when set to Auto.
 */
@Composable
fun folioIconTint(defaultTint: Color = MaterialTheme.colorScheme.primary): Color {
    val cfg = LocalThemeConfig.current
    return if (cfg.useCustomIconColor) Color(cfg.customIconArgb) else defaultTint
}

/**
 * Renders a layered atmospheric mesh backdrop behind the main scaffold for translucent and
 * expressive styles (Glass, Aurora, Cyber Neon, Soft Pastel, Warm Sunset).
 */
fun Modifier.folioThemeBackdrop(
    themeConfig: ThemeConfig,
    colorScheme: ColorScheme,
    darkTheme: Boolean,
): Modifier = drawBehind {
    drawRect(color = colorScheme.background)

    val primary = colorScheme.primary
    val secondary = colorScheme.secondary
    val tertiary = colorScheme.tertiary

    when (themeConfig.themeStyle) {
        ThemeStyle.GLASS -> {
            val topAlpha = if (darkTheme) 0.28f else 0.22f
            val midAlpha = if (darkTheme) 0.22f else 0.18f
            val botAlpha = if (darkTheme) 0.24f else 0.16f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = topAlpha * 0.65f),
                        colorScheme.background,
                        secondary.copy(alpha = botAlpha * 0.65f),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = topAlpha), Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.10f),
                    radius = size.maxDimension * 0.58f,
                ),
                center = Offset(size.width * 0.14f, size.height * 0.10f),
                radius = size.maxDimension * 0.58f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = midAlpha), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.34f),
                    radius = size.maxDimension * 0.54f,
                ),
                center = Offset(size.width * 0.88f, size.height * 0.34f),
                radius = size.maxDimension * 0.54f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiary.copy(alpha = botAlpha), Color.Transparent),
                    center = Offset(size.width * 0.35f, size.height * 0.88f),
                    radius = size.maxDimension * 0.56f,
                ),
                center = Offset(size.width * 0.35f, size.height * 0.88f),
                radius = size.maxDimension * 0.56f,
            )
        }

        ThemeStyle.AURORA -> {
            val alpha = if (darkTheme) 0.26f else 0.19f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = alpha), Color.Transparent),
                    center = Offset(size.width * 0.80f, size.height * 0.08f),
                    radius = size.maxDimension * 0.62f,
                ),
                center = Offset(size.width * 0.80f, size.height * 0.08f),
                radius = size.maxDimension * 0.62f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiary.copy(alpha = alpha * 0.9f), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.62f),
                    radius = size.maxDimension * 0.56f,
                ),
                center = Offset(size.width * 0.12f, size.height * 0.62f),
                radius = size.maxDimension * 0.56f,
            )
        }

        ThemeStyle.NEON -> {
            val alpha = if (darkTheme) 0.20f else 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = alpha), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.12f),
                    radius = size.maxDimension * 0.52f,
                ),
                center = Offset(size.width * 0.12f, size.height * 0.12f),
                radius = size.maxDimension * 0.52f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = alpha * 0.85f), Color.Transparent),
                    center = Offset(size.width * 0.90f, size.height * 0.82f),
                    radius = size.maxDimension * 0.52f,
                ),
                center = Offset(size.width * 0.90f, size.height * 0.82f),
                radius = size.maxDimension * 0.52f,
            )
        }

        ThemeStyle.PASTEL, ThemeStyle.SUNSET -> {
            val alpha = if (darkTheme) 0.12f else 0.14f
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        primary.copy(alpha = alpha * 0.55f),
                        Color.Transparent,
                        secondary.copy(alpha = alpha * 0.55f),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                ),
            )
        }

        ThemeStyle.IOS -> {
            val alpha = if (darkTheme) 0.14f else 0.10f
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        primary.copy(alpha = alpha * 0.5f),
                        Color.Transparent,
                        secondary.copy(alpha = alpha * 0.35f),
                    ),
                ),
            )
        }

        ThemeStyle.MATERIAL, ThemeStyle.NORDIC, ThemeStyle.OBSIDIAN -> Unit
    }
}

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

internal fun contrastingInk(bg: Color): Color =
    if (bg.luminance() > 0.42f) Color(0xFF10131A) else Color(0xFFFFFFFF)

private fun shiftLightness(color: Color, targetLightness: Float, satMultiplier: Float = 1f): Color {
    val hsl = FloatArray(3)
    AndroidColor.colorToHSV(color.toArgb(), hsl)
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

private fun applyTextAndStyleOverrides(
    scheme: ColorScheme,
    config: ThemeConfig,
    darkTheme: Boolean,
): ColorScheme {
    var result = scheme

    // Apply Glass / Aurora translucent frosted surface treatment & luminous borders
    if (config.themeStyle == ThemeStyle.GLASS) {
        result = if (darkTheme) {
            result.copy(
                surface = result.surface.copy(alpha = 0.66f),
                surfaceContainerLowest = result.surfaceContainerLowest.copy(alpha = 0.58f),
                surfaceContainerLow = result.surfaceContainerLow.copy(alpha = 0.60f),
                surfaceContainer = result.surfaceContainer.copy(alpha = 0.68f),
                surfaceContainerHigh = result.surfaceContainerHigh.copy(alpha = 0.78f),
                outline = Color.White.copy(alpha = 0.30f),
                outlineVariant = Color.White.copy(alpha = 0.18f),
            )
        } else {
            result.copy(
                surface = Color.White.copy(alpha = 0.72f),
                surfaceContainerLowest = Color.White.copy(alpha = 0.62f),
                surfaceContainerLow = Color.White.copy(alpha = 0.60f),
                surfaceContainer = Color.White.copy(alpha = 0.68f),
                surfaceContainerHigh = Color.White.copy(alpha = 0.82f),
                outline = Color.White.copy(alpha = 0.78f),
                outlineVariant = lerp(result.primary, Color.White, 0.68f).copy(alpha = 0.65f),
            )
        }
    } else if (config.themeStyle == ThemeStyle.AURORA) {
        result = if (darkTheme) {
            result.copy(
                surface = result.surface.copy(alpha = 0.80f),
                surfaceContainerLow = result.surfaceContainerLow.copy(alpha = 0.74f),
                surfaceContainer = result.surfaceContainer.copy(alpha = 0.82f),
                outlineVariant = lerp(result.outlineVariant, result.primary, 0.25f),
            )
        } else {
            result.copy(
                surface = result.surface.copy(alpha = 0.86f),
                surfaceContainerLow = result.surfaceContainerLow.copy(alpha = 0.80f),
                outlineVariant = lerp(result.outlineVariant, result.primary, 0.22f),
            )
        }
    } else if (config.themeStyle == ThemeStyle.IOS) {
        result = if (darkTheme) {
            result.copy(
                surface = result.surface.copy(alpha = 0.88f),
                surfaceContainerLow = result.surfaceContainerLow.copy(alpha = 0.86f),
                surfaceContainer = result.surfaceContainer.copy(alpha = 0.90f),
                outline = Color(0xFF48484A),
                outlineVariant = Color(0xFF38383A),
            )
        } else {
            result.copy(
                surface = Color.White.copy(alpha = 0.92f),
                surfaceContainerLow = Color.White.copy(alpha = 0.94f),
                surfaceContainer = Color(0xFFE9E9EE).copy(alpha = 0.92f),
                outline = Color(0xFFC6C6C8),
                outlineVariant = Color(0xFFD1D1D6),
            )
        }
    } else if (config.themeStyle == ThemeStyle.NEON && darkTheme) {
        result = result.copy(
            outline = lerp(result.outline, result.primary, 0.45f),
            outlineVariant = lerp(result.outlineVariant, result.primary, 0.32f),
        )
    }

    // Apply user's custom picked text color across primary & secondary text roles
    if (config.useCustomTextColor) {
        val customText = Color(config.customTextArgb)
        val secondaryText = customText.copy(alpha = 0.72f)
        result = result.copy(
            onBackground = customText,
            onSurface = customText,
            onSurfaceVariant = secondaryText,
            inverseOnSurface = customText,
        )
    }

    return result
}

private fun buildCustomColorScheme(
    config: ThemeConfig,
    darkTheme: Boolean,
): ColorScheme {
    val seedPrimary = Color(config.activePrimaryArgb)
    val seedSecondary = Color(config.activeSecondaryArgb)
    val seedTertiary = Color(config.activeTertiaryArgb)

    val useClassicCobalt = config.preset == ThemePreset.COBALT &&
        config.themeStyle == ThemeStyle.MATERIAL &&
        config.surfaceStyle == SurfaceStyle.WARM_PAPER &&
        !config.amoledPureBlack

    if (useClassicCobalt) {
        val base = if (darkTheme) FolioDarkColorScheme else FolioLightColorScheme
        return applyTextAndStyleOverrides(base, config, darkTheme)
    }

    val baseScheme = if (darkTheme) {
        val primaryLightness = when (config.themeStyle) {
            ThemeStyle.NEON -> 0.76f
            ThemeStyle.OBSIDIAN -> 0.74f
            else -> 0.72f
        }
        val primary = shiftLightness(seedPrimary, primaryLightness, if (config.themeStyle == ThemeStyle.NEON) 0.92f else 0.80f)
        val onPrimary = contrastingInk(primary)
        val primaryContainer = shiftLightness(seedPrimary, 0.24f, 0.90f)
        val onPrimaryContainer = lerp(primary, Color.White, 0.72f)

        val secondary = shiftLightness(seedSecondary, 0.74f, 0.82f)
        val onSecondary = contrastingInk(secondary)
        val secondaryContainer = shiftLightness(seedSecondary, 0.23f, 0.85f)
        val onSecondaryContainer = lerp(secondary, Color.White, 0.72f)

        val tertiary = shiftLightness(seedTertiary, 0.72f, 0.82f)
        val onTertiary = contrastingInk(tertiary)
        val tertiaryContainer = shiftLightness(seedTertiary, 0.22f, 0.85f)
        val onTertiaryContainer = lerp(tertiary, Color.White, 0.72f)

        val (bg, surf, surfLow, surfCont, surfHigh, surfHighest, outline, outlineVar, onSurfVar) = when {
            config.amoledPureBlack || config.themeStyle == ThemeStyle.OBSIDIAN -> SurfaceTokens(
                bg = Color(0xFF000000),
                surf = Color(0xFF0C0E13),
                surfLow = Color(0xFF10131A),
                surfCont = Color(0xFF161A24),
                surfHigh = Color(0xFF1E2432),
                surfHighest = Color(0xFF283042),
                outline = Color(0xFF39445C),
                outlineVar = Color(0xFF232A3A),
                onSurfVar = Color(0xFFA2ACC2),
            )
            config.themeStyle == ThemeStyle.NEON -> SurfaceTokens(
                bg = Color(0xFF070917),
                surf = Color(0xFF10142A),
                surfLow = Color(0xFF131833),
                surfCont = Color(0xFF192042),
                surfHigh = Color(0xFF222B56),
                surfHighest = Color(0xFF2C376B),
                outline = lerp(Color(0xFF3B487E), seedPrimary, 0.35f),
                outlineVar = lerp(Color(0xFF242D54), seedPrimary, 0.24f),
                onSurfVar = Color(0xFFAEBCE0),
            )
            config.themeStyle == ThemeStyle.IOS -> SurfaceTokens(
                bg = Color(0xFF000000),
                surf = Color(0xFF1C1C1E),
                surfLow = Color(0xFF1C1C1E),
                surfCont = Color(0xFF2C2C2E),
                surfHigh = Color(0xFF3A3A3C),
                surfHighest = Color(0xFF48484A),
                outline = Color(0xFF545458),
                outlineVar = Color(0xFF38383A),
                onSurfVar = Color(0xFF98989F),
            )
            config.surfaceStyle == SurfaceStyle.CRISP_NEUTRAL || config.themeStyle == ThemeStyle.NORDIC -> SurfaceTokens(
                bg = Color(0xFF0F131A),
                surf = Color(0xFF161B24),
                surfLow = Color(0xFF1A202B),
                surfCont = Color(0xFF212836),
                surfHigh = Color(0xFF293242),
                surfHighest = Color(0xFF343F52),
                outline = Color(0xFF47556B),
                outlineVar = Color(0xFF2D3647),
                onSurfVar = Color(0xFFA8B3C5),
            )
            config.surfaceStyle == SurfaceStyle.TINTED || config.themeStyle == ThemeStyle.GLASS || config.themeStyle == ThemeStyle.AURORA -> SurfaceTokens(
                bg = lerp(Color(0xFF0B1019), seedPrimary, 0.11f),
                surf = lerp(Color(0xFF141A26), seedPrimary, 0.13f),
                surfLow = lerp(Color(0xFF171E2C), seedPrimary, 0.14f),
                surfCont = lerp(Color(0xFF1E2637), seedPrimary, 0.16f),
                surfHigh = lerp(Color(0xFF263045), seedPrimary, 0.18f),
                surfHighest = lerp(Color(0xFF303C54), seedPrimary, 0.20f),
                outline = lerp(Color(0xFF3E4B66), seedPrimary, 0.25f),
                outlineVar = lerp(Color(0xFF293348), seedPrimary, 0.20f),
                onSurfVar = lerp(Color(0xFF9EA8BC), primary, 0.18f),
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

        darkColorScheme(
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

        val (bg, surf, surfLow, surfCont, surfHigh, surfHighest, outline, outlineVar, onSurfVar) = when {
            config.themeStyle == ThemeStyle.PASTEL -> SurfaceTokens(
                bg = lerp(Color(0xFFFDF8FC), seedPrimary, 0.045f),
                surf = Color(0xFFFFFFFF),
                surfLow = lerp(Color(0xFFFAF5FA), seedPrimary, 0.04f),
                surfCont = lerp(Color(0xFFF3ECF6), seedPrimary, 0.07f),
                surfHigh = lerp(Color(0xFFEBE2F0), seedPrimary, 0.10f),
                surfHighest = lerp(Color(0xFFE0D5E8), seedPrimary, 0.13f),
                outline = lerp(Color(0xFFD2C4DB), seedPrimary, 0.18f),
                outlineVar = lerp(Color(0xFFE6DCEB), seedPrimary, 0.12f),
                onSurfVar = Color(0xFF5D536B),
            )
            config.themeStyle == ThemeStyle.SUNSET -> SurfaceTokens(
                bg = Color(0xFFFFF8F3),
                surf = Color(0xFFFFFFFF),
                surfLow = Color(0xFFFFF3EA),
                surfCont = Color(0xFFFCE9DC),
                surfHigh = Color(0xFFF7DCCB),
                surfHighest = Color(0xFFEECAB5),
                outline = Color(0xFFDAB6A1),
                outlineVar = Color(0xFFF0D8C8),
                onSurfVar = Color(0xFF6B5347),
            )
            config.themeStyle == ThemeStyle.IOS -> SurfaceTokens(
                bg = Color(0xFFF2F2F7),
                surf = Color(0xFFFFFFFF),
                surfLow = Color(0xFFFFFFFF),
                surfCont = Color(0xFFE5E5EA),
                surfHigh = Color(0xFFD1D1D6),
                surfHighest = Color(0xFFC7C7CC),
                outline = Color(0xFFC6C6C8),
                outlineVar = Color(0xFFD1D1D6),
                onSurfVar = Color(0xFF636366),
            )
            config.surfaceStyle == SurfaceStyle.CRISP_NEUTRAL || config.themeStyle == ThemeStyle.NORDIC -> SurfaceTokens(
                bg = Color(0xFFF4F7FA),
                surf = Color(0xFFFFFFFF),
                surfLow = Color(0xFFEEF2F6),
                surfCont = Color(0xFFE5EBF2),
                surfHigh = Color(0xFFDCE3EC),
                surfHighest = Color(0xFFCFD8E4),
                outline = Color(0xFFB8C4D4),
                outlineVar = Color(0xFFD9E1EB),
                onSurfVar = Color(0xFF4D5B6E),
            )
            config.surfaceStyle == SurfaceStyle.TINTED || config.themeStyle == ThemeStyle.GLASS || config.themeStyle == ThemeStyle.AURORA -> SurfaceTokens(
                bg = lerp(Color(0xFFF6F8FC), seedPrimary, 0.06f),
                surf = lerp(Color(0xFFFFFFFF), seedPrimary, 0.015f),
                surfLow = lerp(Color(0xFFF3F5FA), seedPrimary, 0.05f),
                surfCont = lerp(Color(0xFFEBEEF7), seedPrimary, 0.09f),
                surfHigh = lerp(Color(0xFFE2E7F2), seedPrimary, 0.13f),
                surfHighest = lerp(Color(0xFFD9DFEE), seedPrimary, 0.16f),
                outline = lerp(Color(0xFFC5CDDD), seedPrimary, 0.20f),
                outlineVar = lerp(Color(0xFFDCE2EE), seedPrimary, 0.14f),
                onSurfVar = lerp(Color(0xFF4D5566), seedPrimary, 0.18f),
            )
            config.surfaceStyle == SurfaceStyle.HIGH_CONTRAST -> SurfaceTokens(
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
            else -> SurfaceTokens(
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

        lightColorScheme(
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

    return applyTextAndStyleOverrides(baseScheme, config, darkTheme)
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
                val amoledAdjusted = if (darkTheme && themeConfig.amoledPureBlack) {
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
                applyTextAndStyleOverrides(amoledAdjusted, themeConfig, darkTheme)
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
