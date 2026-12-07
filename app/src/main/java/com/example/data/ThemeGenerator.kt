package com.example.data

import android.graphics.Color as AndroidColor
import com.example.model.CornerStyle
import com.example.model.SurfaceStyle
import com.example.model.ThemeConfig
import com.example.model.ThemeMode
import com.example.model.ThemePreset
import com.example.model.ThemeStyle
import kotlin.random.Random

/**
 * Generates cohesive, eye-pleasing themes for each visual [ThemeStyle] (Material, Glass, Aurora,
 * Cyber Neon, Soft Pastel, Nordic Frost, Warm Sunset, Obsidian Luxe) using color-harmony math.
 */
object ThemeGenerator {

    private data class PaletteTriad(
        val primary: Long,
        val secondary: Long,
        val tertiary: Long,
        val suggestedIcon: Long = primary,
    )

    private val materialCurated = listOf(
        PaletteTriad(0xFF1D4ED8L, 0xFF0F766EL, 0xFFD97706L),
        PaletteTriad(0xFF047857L, 0xFF0284C7L, 0xFFB45309L),
        PaletteTriad(0xFF6D28D9L, 0xFF0D9488L, 0xFFDB2777L),
        PaletteTriad(0xFFB91C1CL, 0xFF0369A1L, 0xFFD97706L),
        PaletteTriad(0xFF0369A1L, 0xFF7C3AEDL, 0xFF059669L),
    )

    private val glassCurated = listOf(
        PaletteTriad(0xFF0284C7L, 0xFF7C3AEDL, 0xFF06B6D4L),
        PaletteTriad(0xFF6366F1L, 0xFFEC4899L, 0xFF14B8A6L),
        PaletteTriad(0xFF0891B2L, 0xFF3B82F6L, 0xFF8B5CF6L),
        PaletteTriad(0xFF7C3AEDL, 0xFF0EA5E9L, 0xFFF43F5EL),
    )

    private val iosCurated = listOf(
        PaletteTriad(0xFF007AFFL, 0xFF5856D6L, 0xFF34C759L),
        PaletteTriad(0xFF5856D6L, 0xFF007AFFL, 0xFFAF52DEL),
        PaletteTriad(0xFF30B0C7L, 0xFF007AFFL, 0xFF34C759L),
        PaletteTriad(0xFFFF2D55L, 0xFF5856D6L, 0xFFFF9500L),
    )

    private val auroraCurated = listOf(
        PaletteTriad(0xFF0D9488L, 0xFF6366F1L, 0xFF10B981L),
        PaletteTriad(0xFF2563EBL, 0xFF14B8A6L, 0xFFA855F7L),
        PaletteTriad(0xFF059669L, 0xFF8B5CF6L, 0xFF06B6D4L),
        PaletteTriad(0xFF4F46E5L, 0xFF06B6D4L, 0xFFEC4899L),
    )

    private val neonCurated = listOf(
        PaletteTriad(0xFF06B6D4L, 0xFFEC4899L, 0xFF8B5CF6L),
        PaletteTriad(0xFFA855F7L, 0xFF22D3EEL, 0xFFF43F5EL),
        PaletteTriad(0xFF10B981L, 0xFF38BDF8L, 0xFFF59E0BL),
        PaletteTriad(0xFFEC4899L, 0xFF38BDF8L, 0xFFA855F7L),
    )

    private val pastelCurated = listOf(
        PaletteTriad(0xFF7C6AE6L, 0xFFE07A9FL, 0xFF4EA8A0L),
        PaletteTriad(0xFF5B8FD9L, 0xFFE58C72L, 0xFF7BB686L),
        PaletteTriad(0xFFB368B8L, 0xFF5FA8C9L, 0xFFE29B63L),
        PaletteTriad(0xFF4FA695L, 0xFF9F7ADBL, 0xFFE37E8AL),
    )

    private val nordicCurated = listOf(
        PaletteTriad(0xFF3B6E8CL, 0xFF5E81ACL, 0xFF4C8B87L),
        PaletteTriad(0xFF475569L, 0xFF3B82A6L, 0xFF5C8A72L),
        PaletteTriad(0xFF2F5D7CL, 0xFF64748BL, 0xFF7C6F9FL),
        PaletteTriad(0xFF3E6B6AL, 0xFF4C6A88L, 0xFF8E6D5BL),
    )

    private val sunsetCurated = listOf(
        PaletteTriad(0xFFEA580CL, 0xFFE11D48L, 0xFFD97706L),
        PaletteTriad(0xFFC2410CL, 0xFFDB2777L, 0xFFCA8A04L),
        PaletteTriad(0xFFD94660L, 0xFFF97316L, 0xFF7C3AEDL),
        PaletteTriad(0xFFB45309L, 0xFFDC2626L, 0xFF0D9488L),
    )

    private val obsidianCurated = listOf(
        PaletteTriad(0xFFD97706L, 0xFF94A3B8L, 0xFF0EA5E9L),
        PaletteTriad(0xFFC084FCL, 0xFF94A3B8L, 0xFF38BDF8L),
        PaletteTriad(0xFF10B981L, 0xFFA1A1AAL, 0xFFF59E0BL),
        PaletteTriad(0xFFF43F5EL, 0xFF94A3B8L, 0xFF6366F1L),
    )

    /**
     * Applies the curated signature look for a [ThemeStyle] while keeping the user's font scale
     * and compact density intact.
     */
    fun applyStyleSignature(style: ThemeStyle, current: ThemeConfig): ThemeConfig {
        val triad = curatedListFor(style).first()
        return buildStyledConfig(
            style = style,
            current = current,
            primary = triad.primary,
            secondary = triad.secondary,
            tertiary = triad.tertiary,
            resetCustomOverrides = false,
        )
    }

    /**
     * Generates a fresh, harmonious variation within [style]. Uses curated palettes for the first
     * few variations and procedural HSV color-harmony synthesis thereafter so every tap feels new.
     */
    fun generateVariation(
        style: ThemeStyle,
        current: ThemeConfig,
        variationIndex: Int,
    ): ThemeConfig {
        val curated = curatedListFor(style)
        val triad = if (variationIndex in 1 until curated.size) {
            curated[variationIndex]
        } else {
            synthesizeHarmonyTriad(style, Random(System.nanoTime() + variationIndex * 7919L))
        }
        return buildStyledConfig(
            style = style,
            current = current,
            primary = triad.primary,
            secondary = triad.secondary,
            tertiary = triad.tertiary,
            resetCustomOverrides = false,
        )
    }

    private fun buildStyledConfig(
        style: ThemeStyle,
        current: ThemeConfig,
        primary: Long,
        secondary: Long,
        tertiary: Long,
        resetCustomOverrides: Boolean,
    ): ThemeConfig {
        val (mode, surface, corner, amoled) = when (style) {
            ThemeStyle.MATERIAL -> Quad(current.themeMode, SurfaceStyle.TINTED, CornerStyle.BALANCED, false)
            ThemeStyle.GLASS -> Quad(current.themeMode, SurfaceStyle.TINTED, CornerStyle.ROUNDED, false)
            ThemeStyle.IOS -> Quad(current.themeMode, SurfaceStyle.CRISP_NEUTRAL, CornerStyle.ROUNDED, false)
            ThemeStyle.AURORA -> Quad(current.themeMode, SurfaceStyle.TINTED, CornerStyle.ROUNDED, false)
            ThemeStyle.NEON -> Quad(ThemeMode.DARK, SurfaceStyle.TINTED, CornerStyle.SHARP, false)
            ThemeStyle.PASTEL -> Quad(ThemeMode.LIGHT, SurfaceStyle.WARM_PAPER, CornerStyle.ROUNDED, false)
            ThemeStyle.NORDIC -> Quad(current.themeMode, SurfaceStyle.CRISP_NEUTRAL, CornerStyle.BALANCED, false)
            ThemeStyle.SUNSET -> Quad(current.themeMode, SurfaceStyle.WARM_PAPER, CornerStyle.ROUNDED, false)
            ThemeStyle.OBSIDIAN -> Quad(ThemeMode.DARK, SurfaceStyle.HIGH_CONTRAST, CornerStyle.SHARP, true)
        }
        return current.copy(
            themeMode = mode,
            themeStyle = style,
            preset = ThemePreset.CUSTOM,
            useDynamicColor = false,
            amoledPureBlack = amoled,
            customPrimaryArgb = primary,
            customSecondaryArgb = secondary,
            customTertiaryArgb = tertiary,
            surfaceStyle = surface,
            cornerStyle = corner,
            useCustomIconColor = if (resetCustomOverrides) false else current.useCustomIconColor,
            useCustomTextColor = if (resetCustomOverrides) false else current.useCustomTextColor,
        )
    }

    private fun curatedListFor(style: ThemeStyle): List<PaletteTriad> = when (style) {
        ThemeStyle.MATERIAL -> materialCurated
        ThemeStyle.GLASS -> glassCurated
        ThemeStyle.IOS -> iosCurated
        ThemeStyle.AURORA -> auroraCurated
        ThemeStyle.NEON -> neonCurated
        ThemeStyle.PASTEL -> pastelCurated
        ThemeStyle.NORDIC -> nordicCurated
        ThemeStyle.SUNSET -> sunsetCurated
        ThemeStyle.OBSIDIAN -> obsidianCurated
    }

    private fun synthesizeHarmonyTriad(style: ThemeStyle, rng: Random): PaletteTriad {
        val baseHue = when (style) {
            ThemeStyle.GLASS -> rng.nextFloat() * 140f + 175f // cool cyan -> indigo -> violet
            ThemeStyle.IOS -> listOf(211f, 241f, 192f, 142f, 280f, 348f, 32f)[rng.nextInt(7)] + rng.nextFloat() * 8f
            ThemeStyle.AURORA -> rng.nextFloat() * 155f + 135f // emerald -> teal -> blue -> violet
            ThemeStyle.NEON -> listOf(185f, 275f, 320f, 155f, 200f, 340f)[rng.nextInt(6)] + rng.nextFloat() * 18f
            ThemeStyle.NORDIC -> rng.nextFloat() * 65f + 185f // arctic steel / slate blues
            ThemeStyle.SUNSET -> (rng.nextFloat() * 68f + 345f) % 360f // rose -> coral -> orange -> amber
            ThemeStyle.OBSIDIAN -> listOf(35f, 45f, 200f, 265f, 160f, 345f)[rng.nextInt(6)] + rng.nextFloat() * 12f
            else -> rng.nextFloat() * 360f
        }

        val (satRange, valRange, secOffset, terOffset) = when (style) {
            ThemeStyle.MATERIAL -> HarmonyParams(0.68f..0.84f, 0.56f..0.76f, 140f, 220f)
            ThemeStyle.GLASS -> HarmonyParams(0.70f..0.88f, 0.68f..0.88f, 42f, 310f)
            ThemeStyle.IOS -> HarmonyParams(0.78f..0.96f, 0.78f..0.96f, 32f, 290f)
            ThemeStyle.AURORA -> HarmonyParams(0.72f..0.90f, 0.64f..0.86f, 58f, 128f)
            ThemeStyle.NEON -> HarmonyParams(0.84f..0.98f, 0.82f..0.96f, 130f, 240f)
            ThemeStyle.PASTEL -> HarmonyParams(0.38f..0.54f, 0.72f..0.86f, 45f, 165f)
            ThemeStyle.NORDIC -> HarmonyParams(0.32f..0.52f, 0.48f..0.66f, 28f, 195f)
            ThemeStyle.SUNSET -> HarmonyParams(0.74f..0.90f, 0.72f..0.88f, 330f, 34f)
            ThemeStyle.OBSIDIAN -> HarmonyParams(0.65f..0.88f, 0.74f..0.90f, 180f, 215f)
        }

        val pSat = satRange.start + rng.nextFloat() * (satRange.endInclusive - satRange.start)
        val pVal = valRange.start + rng.nextFloat() * (valRange.endInclusive - valRange.start)
        val sHue = (baseHue + secOffset) % 360f
        val tHue = (baseHue + terOffset) % 360f

        val primary = hsvToArgbLong(baseHue, pSat, pVal)
        val secondary = hsvToArgbLong(
            sHue,
            if (style == ThemeStyle.OBSIDIAN) 0.22f else (pSat * 0.92f).coerceIn(0.25f, 0.96f),
            (pVal * 0.96f).coerceIn(0.45f, 0.94f),
        )
        val tertiary = hsvToArgbLong(
            tHue,
            (pSat * 0.88f).coerceIn(0.28f, 0.94f),
            (pVal * 0.94f).coerceIn(0.45f, 0.92f),
        )
        return PaletteTriad(primary, secondary, tertiary)
    }

    private fun hsvToArgbLong(h: Float, s: Float, v: Float): Long {
        val colorInt = AndroidColor.HSVToColor(floatArrayOf(h % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))
        return colorInt.toLong() and 0xFFFFFFFFL
    }

    private data class Quad(
        val mode: ThemeMode,
        val surface: SurfaceStyle,
        val corner: CornerStyle,
        val amoled: Boolean,
    )

    private data class HarmonyParams(
        val satRange: ClosedFloatingPointRange<Float>,
        val valRange: ClosedFloatingPointRange<Float>,
        val secOffset: Float,
        val terOffset: Float,
    )
}
