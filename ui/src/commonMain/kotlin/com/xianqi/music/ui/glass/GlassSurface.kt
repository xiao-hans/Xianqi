package com.xianqi.music.ui.glass

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.shadow.Shadow

/** 液态玻璃光学档位（对应 Apple HIG Liquid Glass 材质分层）。 */
enum class GlassVariant {
    Regular,
    Thick,
    Clear,
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    fill: Color = Glass.Fill,
    elevation: Dp = 8.dp,
    liquid: Boolean = true,
    variant: GlassVariant = GlassVariant.Regular,
    chromaticAberration: Boolean = false,
    backdrop: Backdrop = LocalBackdrop.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val inSampled = LocalGlassInSampledContent.current
    val isDark = Palette.IsDark
    val stdFill = Glass.Fill
    val darkFill = Glass.DarkFill
    val fillStrong = Glass.FillStrong

    val resolvedVariant = when {
        variant != GlassVariant.Regular -> variant
        fill == darkFill -> GlassVariant.Clear
        fill == fillStrong -> GlassVariant.Thick
        else -> GlassVariant.Regular
    }

    val useLiquid = liquid && !inSampled
    if (useLiquid) {
        val regularSurf = Glass.RegularSurface
        val thickSurf = Glass.ThickSurface
        val clearSurf = Glass.ClearSurface
        val highlightColor = Glass.HighlightColor
        val ambientShadow = Glass.AmbientShadow

        val surfaceTint = when {
            fill != stdFill && fill != darkFill && fill != fillStrong -> fill
            resolvedVariant == GlassVariant.Clear -> clearSurf
            resolvedVariant == GlassVariant.Thick -> thickSurf
            else -> regularSurf
        }

        val blurDp = when (resolvedVariant) {
            GlassVariant.Clear -> 4.dp
            GlassVariant.Regular -> if (isDark) 8.dp else 6.dp
            GlassVariant.Thick -> if (isDark) 14.dp else 18.dp
        }
        val refractHeightDp = when (resolvedVariant) {
            GlassVariant.Clear -> 10.dp
            GlassVariant.Regular -> 12.dp
            GlassVariant.Thick -> 18.dp
        }
        val refractAmountDp = when (resolvedVariant) {
            GlassVariant.Clear -> 20.dp
            GlassVariant.Regular -> 24.dp
            GlassVariant.Thick -> 34.dp
        }
        val highlightAlpha = when (resolvedVariant) {
            GlassVariant.Clear -> 0.80f
            GlassVariant.Regular -> if (isDark) 0.72f else 0.96f
            GlassVariant.Thick -> if (isDark) 0.58f else 0.85f
        }
        val hasRealBackdrop = backdrop !== NoopBackdrop
        val resolvedHighlightColor = if (resolvedVariant == GlassVariant.Clear) {
            Color.White.copy(alpha = 0.55f)
        } else {
            highlightColor
        }

        if (hasRealBackdrop) {
            val shapeProvider = remember(shape) { { shape } }
            val effectsBlock = remember(
                resolvedVariant,
                isDark,
                blurDp,
                refractHeightDp,
                refractAmountDp,
                chromaticAberration,
            ) {
                val block: BackdropEffectScope.() -> Unit = {
                    if (resolvedVariant == GlassVariant.Thick) {
                        colorControls(
                            brightness = if (isDark) 0f else 0.14f,
                            saturation = 1.45f,
                        )
                    } else {
                        vibrancy()
                    }
                    blur(blurDp.toPx())
                    val minHalf = (size.minDimension * 0.45f).coerceAtLeast(1f)
                    val rHeight = refractHeightDp.toPx().coerceAtMost(minHalf)
                    val rAmount = refractAmountDp.toPx().coerceAtMost(size.minDimension * 0.65f)
                    lens(
                        refractionHeight = rHeight,
                        refractionAmount = rAmount,
                        depthEffect = true,
                        chromaticAberration = chromaticAberration,
                    )
                }
                block
            }
            val highlightBlock = remember(highlightAlpha, resolvedHighlightColor) {
                val h = Highlight(
                    width = 0.65.dp,
                    blurRadius = 0.35.dp,
                    alpha = highlightAlpha,
                    style = HighlightStyle.Default(
                        color = resolvedHighlightColor,
                        angle = 45f,
                        falloff = 1.15f,
                    ),
                )
                val block: () -> Highlight = { h }
                block
            }
            val shadowBlock = remember(elevation, ambientShadow) {
                val s = if (elevation > 0.dp) {
                    Shadow(
                        radius = (elevation * 1.5f).coerceAtMost(28.dp),
                        offset = DpOffset(0.dp, (elevation * 0.35f).coerceAtMost(8.dp)),
                        color = ambientShadow,
                    )
                } else {
                    null
                }
                val block: () -> Shadow? = { s }
                block
            }
            val onDrawSurfaceBlock = remember(surfaceTint) {
                val block: DrawScope.() -> Unit = { drawRect(surfaceTint) }
                block
            }
            val backdropModifier = remember(
                backdrop,
                shapeProvider,
                effectsBlock,
                highlightBlock,
                shadowBlock,
                onDrawSurfaceBlock,
            ) {
                Modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = shapeProvider,
                    effects = effectsBlock,
                    highlight = highlightBlock,
                    shadow = shadowBlock,
                    onDrawSurface = onDrawSurfaceBlock,
                )
            }

            Box(
                modifier = modifier.then(backdropModifier),
                content = content,
            )
        } else {
            val rimColor = if (isRuntimeShaderSupported()) {
                resolvedHighlightColor.copy(alpha = 1f)
            } else {
                resolvedHighlightColor
            }
            Box(
                modifier = modifier
                    .then(
                        if (elevation > 0.dp) {
                            Modifier.shadow(
                                elevation = elevation,
                                shape = shape,
                                ambientColor = ambientShadow,
                                spotColor = ambientShadow,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clip(shape)
                    .drawWithCache {
                        val outline = shape.createOutline(size, layoutDirection, this)
                        // 外层已 clip(shape)，双倍线宽绘制后恰好保留 0.65.dp 内侧高光边
                        val strokeWidthPx = 0.65.dp.toPx() * 2f
                        val rimMidColor = rimColor.copy(alpha = rimColor.alpha * 0.45f)
                        val highlightBrush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to rimColor,
                                0.25f to rimMidColor,
                                0.5f to Color.Transparent,
                                0.75f to rimMidColor,
                                1.0f to rimColor,
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        )
                        onDrawWithContent {
                            drawOutline(outline, color = surfaceTint, style = Fill)
                            drawContent()
                            drawOutline(
                                outline = outline,
                                brush = highlightBrush,
                                alpha = highlightAlpha,
                                style = Stroke(strokeWidthPx),
                                blendMode = BlendMode.Plus,
                            )
                        }
                    },
                content = content,
            )
        }
    } else {
        val cardFill = if (fill == stdFill) Palette.CardBg else fill
        // 落地 Mose moseSurface 三层静态表面：柔和底部接触影 + 极细冷灰内描边 + 顶部约 1dp 环境内高光
        val contactAmbient = Color(0x141F2636)
        val contactSpot = Color(0x28192239)
        val cardElevation = if (isDark) 0.dp else (elevation * 0.52f).coerceAtMost(6.dp)
        val drawAmbientFillWash = cardFill.alpha > 0.05f

        Box(
            modifier = modifier
                .then(
                    if (cardElevation > 0.dp) {
                        Modifier.shadow(
                            elevation = cardElevation,
                            shape = shape,
                            ambientColor = contactAmbient,
                            spotColor = contactSpot,
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(shape)
                .drawWithCache {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val h = size.height.coerceAtLeast(1f)
                    // 由于外层已 clip(shape)，双倍线宽绘制后恰好保留完整内侧描边厚度
                    val innerBorderWidthPx = 0.85.dp.toPx() * 2f
                    val topRimWidthPx = 1.dp.toPx() * 2f
                    val topWashEndY = (h * 0.38f).coerceAtMost(20.dp.toPx()).coerceAtLeast(1f)
                    val topRimEndY = (h * 0.42f).coerceAtMost(16.dp.toPx()).coerceAtLeast(1f)
                    val bottomContactStartY = (h - 6.dp.toPx().coerceAtMost(h * 0.32f)).coerceAtLeast(0f)

                    val topAmbientWash = Brush.verticalGradient(
                        colors = listOf(
                            if (isDark) Color.White.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.20f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = topWashEndY,
                    )
                    val bottomContactWash = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            if (isDark) Color(0x2E000000) else Color(0x0A1F2636),
                        ),
                        startY = bottomContactStartY,
                        endY = h,
                    )
                    val coolInnerStroke = Brush.verticalGradient(
                        colorStops = if (isDark) {
                            arrayOf(
                                0.0f to Color(0x30FFFFFF),
                                0.26f to Color(0x268A90A6),
                                1.0f to Color(0x3005060A),
                            )
                        } else {
                            arrayOf(
                                0.0f to Color(0x14707385),
                                0.34f to Color(0x1C707385),
                                1.0f to Color(0x2A4D5368),
                            )
                        },
                        startY = 0f,
                        endY = h,
                    )
                    val topHighlightRim = Brush.verticalGradient(
                        colors = listOf(
                            if (isDark) Color.White.copy(alpha = 0.19f) else Color.White.copy(alpha = 0.88f),
                            Color.Transparent,
                        ),
                        startY = 0f,
                        endY = topRimEndY,
                    )

                    onDrawWithContent {
                        drawOutline(outline, color = cardFill, style = Fill)
                        if (drawAmbientFillWash) {
                            drawOutline(outline, brush = topAmbientWash, style = Fill)
                            drawOutline(outline, brush = bottomContactWash, style = Fill)
                        }
                        drawContent()
                        drawOutline(outline, brush = coolInnerStroke, style = Stroke(innerBorderWidthPx))
                        drawOutline(outline, brush = topHighlightRim, style = Stroke(topRimWidthPx))
                    }
                },
            content = content,
        )
    }
}

@Composable
fun GlassChip(
    text: String,
    selected: Boolean = false,
    quiet: Boolean = false,
    compact: Boolean = false,
    accentSelected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val isDark = Palette.IsDark
    val accent = Palette.Brand
    val accentSoft = Palette.AccentSoft
    val targetFill = when {
        selected && accentSelected -> accentSoft
        selected -> Glass.ChipSelectedFill
        quiet -> Color.Transparent
        else -> Glass.ChipFill
    }
    val targetBorder = when {
        selected && accentSelected -> accent.copy(alpha = if (isDark) 0.78f else 0.68f)
        selected -> if (isDark) Color(0x3298A0B8) else Color(0x24707385)
        quiet -> Color.Transparent
        else -> if (isDark) Color(0x228A90A6) else Color(0x1C707385)
    }
    val targetText = when {
        selected && accentSelected -> accent
        selected -> Palette.TextPrimary
        quiet -> Palette.TextSecondary
        else -> Palette.TextPrimary
    }
    val targetTopRimAlpha = when {
        selected && accentSelected -> if (isDark) 0.20f else 0.55f
        selected -> if (isDark) 0.20f else 0.88f
        quiet -> 0f
        else -> if (isDark) 0.08f else 0.48f
    }
    val chipColorSpec = tween<Color>(durationMillis = 200, easing = GlassMotion.MoseSnapEase)
    val animFill by animateColorAsState(targetFill, chipColorSpec, label = "chipFill")
    val animBorder by animateColorAsState(targetBorder, chipColorSpec, label = "chipBorder")
    val animText by animateColorAsState(targetText, chipColorSpec, label = "chipText")
    val animTopRim by animateColorAsState(
        Color.White.copy(alpha = targetTopRimAlpha),
        chipColorSpec,
        label = "chipTopRim",
    )
    val borderWidthDp = if (selected && accentSelected) 1.25.dp else 0.8.dp

    Box(
        modifier = modifier
            .height(if (compact) 30.dp else 34.dp)
            .tactileClickable(pressedScale = 0.945f, haptic = true, onClick = onClick)
            .then(
                if (selected && !accentSelected && !isDark) {
                    Modifier.shadow(
                        elevation = 3.dp,
                        shape = CapsuleShape,
                        ambientColor = Color(0x141F2636),
                        spotColor = Color(0x24192239),
                    )
                } else {
                    Modifier
                },
            )
            .clip(CapsuleShape)
            .background(animFill, CapsuleShape)
            .drawWithCache {
                val outline = CapsuleShape.createOutline(size, layoutDirection, this)
                val h = size.height.coerceAtLeast(1f)
                val rimStrokePx = 0.9.dp.toPx() * 2f
                val rimEndY = (h * 0.55f).coerceAtLeast(1f)
                val borderStrokePx = borderWidthDp.toPx() * 2f
                val topRimBrush = Brush.verticalGradient(
                    colors = listOf(Color.White, Color.Transparent),
                    startY = 0f,
                    endY = rimEndY,
                )
                onDrawWithContent {
                    drawContent()
                    if (animBorder.alpha > 0.01f) {
                        drawOutline(outline, color = animBorder, style = Stroke(borderStrokePx))
                    }
                    if (animTopRim.alpha > 0.01f) {
                        drawOutline(
                            outline = outline,
                            brush = topRimBrush,
                            alpha = animTopRim.alpha,
                            style = Stroke(rimStrokePx),
                        )
                    }
                }
            }
            .padding(horizontal = if (compact) 11.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                visible = selected && accentSelected,
                enter = fadeIn(tween(180, easing = GlassMotion.MoseSnapEase)) +
                    expandHorizontally(tween(200, easing = GlassMotion.MoseSnapEase)),
                exit = fadeOut(tween(120, easing = GlassMotion.MoseSnapEase)) +
                    shrinkHorizontally(tween(160, easing = GlassMotion.MoseSnapEase)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(accent, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                }
            }
            Text(
                text = text,
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = animText,
                maxLines = 1,
            )
        }
    }
}
