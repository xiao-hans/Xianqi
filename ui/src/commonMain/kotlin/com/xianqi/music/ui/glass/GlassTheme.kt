package com.xianqi.music.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 主题强调色枚举（对标灯影双主题 WCAG AA 对比度色板，默认翡翠绿契合弦栖品牌）。
 */
enum class ThemeAccent(
    val key: String,
    val label: String,
    val swatchLight: Color,
    val swatchDark: Color,
    val lightBrand: Color,
    val lightOnBrand: Color,
    val lightSecondary: Color,
    val lightAccentSoft: Color,
    val darkBrand: Color,
    val darkOnBrand: Color,
    val darkSecondary: Color,
    val darkAccentSoft: Color,
) {
    EMERALD(
        key = "emerald",
        label = "翡翠绿",
        swatchLight = Color(0xFF15995E),
        swatchDark = Color(0xFF3DDC97),
        lightBrand = Color(0xFF0B7A4B),
        lightOnBrand = Color(0xFFFFFFFF),
        lightSecondary = Color(0xFF085E39),
        lightAccentSoft = Color(0x1A0B7A4B),
        darkBrand = Color(0xFF3DDC97),
        darkOnBrand = Color(0xFF061A11),
        darkSecondary = Color(0xFF78E9B7),
        darkAccentSoft = Color(0x263DDC97),
    ),
    BLUE(
        key = "blue",
        label = "晴空蓝",
        swatchLight = Color(0xFF007AFF),
        swatchDark = Color(0xFF5EB0FF),
        lightBrand = Color(0xFF0060D6),
        lightOnBrand = Color(0xFFFFFFFF),
        lightSecondary = Color(0xFF0049A8),
        lightAccentSoft = Color(0x1A0060D6),
        darkBrand = Color(0xFF5EB0FF),
        darkOnBrand = Color(0xFF071324),
        darkSecondary = Color(0xFF8CC8FF),
        darkAccentSoft = Color(0x265EB0FF),
    ),
    AMBER(
        key = "amber",
        label = "琥珀金",
        swatchLight = Color(0xFFC96A00),
        swatchDark = Color(0xFFF5B041),
        lightBrand = Color(0xFFA65000),
        lightOnBrand = Color(0xFFFFFFFF),
        lightSecondary = Color(0xFF843E00),
        lightAccentSoft = Color(0x1AA65000),
        darkBrand = Color(0xFFF5B041),
        darkOnBrand = Color(0xFF120E06),
        darkSecondary = Color(0xFFF8C978),
        darkAccentSoft = Color(0x26F5B041),
    ),
    CRIMSON(
        key = "crimson",
        label = "绯樱红",
        swatchLight = Color(0xFFE03E52),
        swatchDark = Color(0xFFFF7082),
        lightBrand = Color(0xFFC2253E),
        lightOnBrand = Color(0xFFFFFFFF),
        lightSecondary = Color(0xFF9A1B30),
        lightAccentSoft = Color(0x1AC2253E),
        darkBrand = Color(0xFFFF7082),
        darkOnBrand = Color(0xFF21070C),
        darkSecondary = Color(0xFFFF9AA7),
        darkAccentSoft = Color(0x26FF7082),
    ),
    VIOLET(
        key = "violet",
        label = "暮光紫",
        swatchLight = Color(0xFF7752F2),
        swatchDark = Color(0xFFA98BFF),
        lightBrand = Color(0xFF623CE0),
        lightOnBrand = Color(0xFFFFFFFF),
        lightSecondary = Color(0xFF4C2BB8),
        lightAccentSoft = Color(0x1A623CE0),
        darkBrand = Color(0xFFA98BFF),
        darkOnBrand = Color(0xFF120929),
        darkSecondary = Color(0xFFC7B4FF),
        darkAccentSoft = Color(0x26A98BFF),
    ),
    GRAPHITE(
        key = "graphite",
        label = "极简墨",
        swatchLight = Color(0xFF2C2E35),
        swatchDark = Color(0xFFD8DCE6),
        lightBrand = Color(0xFF1C1D22),
        lightOnBrand = Color(0xFFFFFFFF),
        lightSecondary = Color(0xFF464852),
        lightAccentSoft = Color(0x141C1D22),
        darkBrand = Color(0xFFECEEF2),
        darkOnBrand = Color(0xFF101116),
        darkSecondary = Color(0xFFC8CCD4),
        darkAccentSoft = Color(0x24ECEEF2),
    ),
    ;

    companion object {
        fun fromKey(key: String?): ThemeAccent =
            entries.firstOrNull { it.key == key } ?: EMERALD
    }
}

@Immutable
data class PaletteScheme(
    val isDark: Boolean,
    val brand: Color,
    val onBrand: Color,
    val brandSecondary: Color,
    val accentSoft: Color,
    val stageAccent: Color,
    val onStageAccent: Color,
    val appBg: Color,
    val cardBg: Color,
    val searchBg: Color,
    val cardBorder: Color,
    val cardShadow: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val danger: Color,
    val dangerSoft: Color,
)

fun lightPaletteFor(accent: ThemeAccent): PaletteScheme = PaletteScheme(
    isDark = false,
    brand = accent.lightBrand,
    onBrand = accent.lightOnBrand,
    brandSecondary = accent.lightSecondary,
    accentSoft = accent.lightAccentSoft,
    stageAccent = accent.darkBrand,
    onStageAccent = accent.darkOnBrand,
    appBg = Color(0xFFF5F4F0),
    cardBg = Color(0xFFFFFFFF),
    searchBg = Color(0xFFECEAE4),
    cardBorder = Color(0x14111110),
    cardShadow = Color(0x1412100C),
    textPrimary = Color(0xFF111110),
    textSecondary = Color(0xFF5C5A54),
    divider = Color(0xFFE3E1DA),
    danger = Color(0xFFC8231A),
    dangerSoft = Color(0x16C8231A),
)

fun darkPaletteFor(accent: ThemeAccent): PaletteScheme = PaletteScheme(
    isDark = true,
    brand = accent.darkBrand,
    onBrand = accent.darkOnBrand,
    brandSecondary = accent.darkSecondary,
    accentSoft = accent.darkAccentSoft,
    stageAccent = accent.darkBrand,
    onStageAccent = accent.darkOnBrand,
    appBg = Color(0xFF090A0E),
    cardBg = Color(0xFF14161D),
    searchBg = Color(0xFF1E212B),
    cardBorder = Color(0x1CFFFFFF),
    cardShadow = Color(0x4D000000),
    textPrimary = Color(0xFFF4F3EF),
    textSecondary = Color(0xFFA6A8B3),
    divider = Color(0xFF242834),
    danger = Color(0xFFFF6B63),
    dangerSoft = Color(0x22FF6B63),
)

val LightPalette = lightPaletteFor(ThemeAccent.EMERALD)
val DarkPalette = darkPaletteFor(ThemeAccent.EMERALD)

val LocalPalette = staticCompositionLocalOf { LightPalette }

object Palette {
    val IsDark: Boolean @Composable get() = LocalPalette.current.isDark
    val Brand: Color @Composable get() = LocalPalette.current.brand
    val OnBrand: Color @Composable get() = LocalPalette.current.onBrand
    val BrandSecondary: Color @Composable get() = LocalPalette.current.brandSecondary
    val AccentSoft: Color @Composable get() = LocalPalette.current.accentSoft
    val StageAccent: Color @Composable get() = LocalPalette.current.stageAccent
    val OnStageAccent: Color @Composable get() = LocalPalette.current.onStageAccent
    val AppBg: Color @Composable get() = LocalPalette.current.appBg
    val CardBg: Color @Composable get() = LocalPalette.current.cardBg
    val SearchBg: Color @Composable get() = LocalPalette.current.searchBg
    val CardBorder: Color @Composable get() = LocalPalette.current.cardBorder
    val CardShadow: Color @Composable get() = LocalPalette.current.cardShadow
    val TextPrimary: Color @Composable get() = LocalPalette.current.textPrimary
    val TextSecondary: Color @Composable get() = LocalPalette.current.textSecondary
    val Divider: Color @Composable get() = LocalPalette.current.divider
    val Danger: Color @Composable get() = LocalPalette.current.danger
    val DangerSoft: Color @Composable get() = LocalPalette.current.dangerSoft
}

@Immutable
data class GlassScheme(
    val regularSurface: Color,
    val thickSurface: Color,
    val clearSurface: Color,
    val lensRestSurface: Color,
    val highlightColor: Color,
    val ambientShadow: Color,
    val dialogDim: Color,
    val fill: Color,
    val fillStrong: Color,
    val darkFill: Color,
    val border: Color,
    val actionFill: Color,
    val actionText: Color,
    val chipFill: Color,
    val chipSelectedFill: Color,
    val dockHighlight: Color,
    val sheenAlpha: Float,
)

fun lightGlassFor(accent: ThemeAccent): GlassScheme = GlassScheme(
    regularSurface = Color(0x88FAF9F6),
    thickSurface = Color(0xCCFCFBF8),
    clearSurface = Color(0x590C0E14),
    lensRestSurface = Color(0x1A111110),
    highlightColor = Color(0xB8FFFFFF),
    ambientShadow = Color(0x1A12100C),
    dialogDim = Color(0x3D1C1B18),
    fill = Color(0xFFFFFFFF),
    fillStrong = Color(0xE8FCFBF8),
    darkFill = Color(0x660B0D13),
    border = Color(0x16111110),
    actionFill = accent.lightBrand,
    actionText = accent.lightOnBrand,
    chipFill = Color(0xFFECEAE4),
    chipSelectedFill = Color(0xFFFFFFFF),
    dockHighlight = Color(0xE6FFFFFF),
    sheenAlpha = 0.22f,
)

fun darkGlassFor(accent: ThemeAccent): GlassScheme = GlassScheme(
    regularSurface = Color(0x8A1A1D26),
    thickSurface = Color(0xD1161922),
    clearSurface = Color(0x590C0E14),
    lensRestSurface = Color(0x24FFFFFF),
    highlightColor = Color(0x70FFFFFF),
    ambientShadow = Color(0x59000000),
    dialogDim = Color(0x8F050609),
    fill = Color(0xFF14161D),
    fillStrong = Color(0xE6161922),
    darkFill = Color(0x660B0D13),
    border = Color(0x1EFFFFFF),
    actionFill = accent.darkBrand,
    actionText = accent.darkOnBrand,
    chipFill = Color(0xFF1E212B),
    chipSelectedFill = Color(0xFF2B2F3D),
    dockHighlight = Color(0x2EFFFFFF),
    sheenAlpha = 0.08f,
)

val LightGlass = lightGlassFor(ThemeAccent.EMERALD)
val DarkGlass = darkGlassFor(ThemeAccent.EMERALD)

val LocalGlassScheme = staticCompositionLocalOf { LightGlass }

object Glass {
    val RegularSurface: Color @Composable get() = LocalGlassScheme.current.regularSurface
    val ThickSurface: Color @Composable get() = LocalGlassScheme.current.thickSurface
    val ClearSurface: Color @Composable get() = LocalGlassScheme.current.clearSurface
    val LensRestSurface: Color @Composable get() = LocalGlassScheme.current.lensRestSurface
    val HighlightColor: Color @Composable get() = LocalGlassScheme.current.highlightColor
    val AmbientShadow: Color @Composable get() = LocalGlassScheme.current.ambientShadow
    val DialogDim: Color @Composable get() = LocalGlassScheme.current.dialogDim
    val Fill: Color @Composable get() = LocalGlassScheme.current.fill
    val FillStrong: Color @Composable get() = LocalGlassScheme.current.fillStrong
    val DarkFill: Color @Composable get() = LocalGlassScheme.current.darkFill
    val Border: Color @Composable get() = LocalGlassScheme.current.border
    val ActionFill: Color @Composable get() = LocalGlassScheme.current.actionFill
    val ActionText: Color @Composable get() = LocalGlassScheme.current.actionText
    val ChipFill: Color @Composable get() = LocalGlassScheme.current.chipFill
    val ChipSelectedFill: Color @Composable get() = LocalGlassScheme.current.chipSelectedFill
    val DockHighlight: Color @Composable get() = LocalGlassScheme.current.dockHighlight
    val SheenAlpha: Float @Composable get() = LocalGlassScheme.current.sheenAlpha
}

/** 全局关闭默认灰色按压波纹：液态控件由 InteractiveHighlight 与弹性缩放承担交互反馈。 */
private object NoIndication : IndicationNodeFactory {
    private class NoIndicationNode : androidx.compose.ui.Modifier.Node(), DrawModifierNode {
        override fun ContentDrawScope.draw() {
            drawContent()
        }
    }

    override fun create(interactionSource: InteractionSource): DelegatableNode = NoIndicationNode()
    override fun hashCode(): Int = 0
    override fun equals(other: Any?): Boolean = other === this
}

private val GlassTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 31.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
    ),
)

private fun lightColors(p: PaletteScheme) = lightColorScheme(
    primary = p.brand,
    onPrimary = p.onBrand,
    primaryContainer = p.accentSoft.copy(alpha = 0.14f).let { Color(0xFFE3F0EB) }.takeIf { p.brand == ThemeAccent.EMERALD.lightBrand } ?: p.searchBg,
    onPrimaryContainer = p.textPrimary,
    secondary = p.brandSecondary,
    onSecondary = p.onBrand,
    secondaryContainer = p.searchBg,
    onSecondaryContainer = p.textPrimary,
    background = p.appBg,
    onBackground = p.textPrimary,
    surface = p.cardBg,
    onSurface = p.textPrimary,
    surfaceVariant = p.searchBg,
    onSurfaceVariant = p.textSecondary,
    outline = p.divider,
    outlineVariant = p.divider,
    error = p.danger,
)

private fun darkColors(p: PaletteScheme) = darkColorScheme(
    primary = p.brand,
    onPrimary = p.onBrand,
    primaryContainer = p.searchBg,
    onPrimaryContainer = p.textPrimary,
    secondary = p.brandSecondary,
    onSecondary = p.onBrand,
    secondaryContainer = p.searchBg,
    onSecondaryContainer = p.textPrimary,
    background = p.appBg,
    onBackground = p.textPrimary,
    surface = p.cardBg,
    onSurface = p.textPrimary,
    surfaceVariant = p.searchBg,
    onSurfaceVariant = p.textSecondary,
    outline = p.divider,
    outlineVariant = p.divider,
    error = p.danger,
)

@Composable
fun XianqiGlassTheme(
    darkTheme: Boolean,
    accent: ThemeAccent = ThemeAccent.EMERALD,
    content: @Composable () -> Unit,
) {
    val targetPalette = if (darkTheme) darkPaletteFor(accent) else lightPaletteFor(accent)
    val targetGlass = if (darkTheme) darkGlassFor(accent) else lightGlassFor(accent)
    val spec = tween<Color>(durationMillis = 240, easing = GlassMotion.FluidEase)

    val brand by animateColorAsState(targetPalette.brand, spec, label = "themeBrand")
    val onBrand by animateColorAsState(targetPalette.onBrand, spec, label = "themeOnBrand")
    val brandSecondary by animateColorAsState(targetPalette.brandSecondary, spec, label = "themeBrandSec")
    val accentSoft by animateColorAsState(targetPalette.accentSoft, spec, label = "themeAccentSoft")
    val stageAccent by animateColorAsState(targetPalette.stageAccent, spec, label = "themeStageAccent")
    val appBg by animateColorAsState(targetPalette.appBg, spec, label = "themeAppBg")
    val cardBg by animateColorAsState(targetPalette.cardBg, spec, label = "themeCardBg")
    val searchBg by animateColorAsState(targetPalette.searchBg, spec, label = "themeSearchBg")
    val textPrimary by animateColorAsState(targetPalette.textPrimary, spec, label = "themeTextPri")
    val textSecondary by animateColorAsState(targetPalette.textSecondary, spec, label = "themeTextSec")
    val divider by animateColorAsState(targetPalette.divider, spec, label = "themeDivider")

    val palette = targetPalette.copy(
        brand = brand,
        onBrand = onBrand,
        brandSecondary = brandSecondary,
        accentSoft = accentSoft,
        stageAccent = stageAccent,
        appBg = appBg,
        cardBg = cardBg,
        searchBg = searchBg,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        divider = divider,
    )
    val glass = targetGlass.copy(
        actionFill = brand,
        actionText = onBrand,
    )

    CompositionLocalProvider(
        LocalPalette provides palette,
        LocalGlassScheme provides glass,
        LocalIndication provides NoIndication,
        LocalRippleConfiguration provides null,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) darkColors(palette) else lightColors(palette),
            typography = GlassTypography,
            content = content,
        )
    }
}
