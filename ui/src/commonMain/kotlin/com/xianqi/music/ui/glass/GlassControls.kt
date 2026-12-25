package com.xianqi.music.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.xianqi.music.ui.XIcon
import com.xianqi.music.ui.XianqiIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

private val ControlSize = 44.dp
private val FieldShape = RoundedCornerShape(16.dp)
private val ControlCapsuleShape: () -> Shape = { CapsuleShape }
private val ControlNoopEffects: BackdropEffectScope.() -> Unit = {}
private val ModalShape = RoundedCornerShape(30.dp)
private val ModalShapeProvider: () -> Shape = { ModalShape }

@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CapsuleShape,
    enabled: Boolean = true,
    isInteractive: Boolean = true,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    dark: Boolean = false,
    backdrop: Backdrop = LocalBackdrop.current,
    content: @Composable RowScope.() -> Unit,
) {
    val inSampled = LocalGlassInSampledContent.current
    val isDark = Palette.IsDark
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) {
        InteractiveHighlight(animationScope = animationScope)
    }

    val resolvedSurface = when {
        surfaceColor.isSpecified -> surfaceColor
        dark -> Glass.ClearSurface
        tint.isSpecified -> Color.Unspecified
        else -> Glass.RegularSurface
    }
    val highlightColor = if (dark) Color.White.copy(alpha = 0.56f) else Glass.HighlightColor
    val shadowColor = Glass.AmbientShadow
    val useRealBackdrop = !inSampled && backdrop !== NoopBackdrop

    val drawMod = if (!inSampled) {
        val shapeProvider = remember(shape) { { shape } }
        val effectsBlock = remember(useRealBackdrop, dark) {
            val block: BackdropEffectScope.() -> Unit = {
                if (useRealBackdrop) {
                    vibrancy()
                    blur(if (dark) 4.dp.toPx() else 5.dp.toPx())
                    val minHalf = (size.minDimension * 0.45f).coerceAtLeast(1f)
                    lens(
                        refractionHeight = 11.dp.toPx().coerceAtMost(minHalf),
                        refractionAmount = 22.dp.toPx().coerceAtMost(size.minDimension * 0.6f),
                        depthEffect = true,
                    )
                }
            }
            block
        }
        val highlightBlock = remember(dark, isDark, highlightColor) {
            val h = Highlight(
                width = 0.65.dp,
                blurRadius = 0.35.dp,
                alpha = if (dark || isDark) 0.78f else 0.95f,
                style = HighlightStyle.Default(
                    color = highlightColor,
                    angle = 45f,
                    falloff = 1.15f,
                ),
            )
            val block: () -> Highlight = { h }
            block
        }
        val shadowBlock = remember(shadowColor) {
            val s = Shadow(
                radius = 14.dp,
                offset = DpOffset(0.dp, 4.dp),
                color = shadowColor,
            )
            val block: () -> Shadow = { s }
            block
        }
        val layerBlock = remember(interactiveHighlight, isInteractive, enabled) {
            if (isInteractive && enabled) {
                val block: GraphicsLayerScope.() -> Unit = {
                    val width = size.width.coerceAtLeast(1f)
                    val height = size.height.coerceAtLeast(1f)
                    val progress = interactiveHighlight.pressProgress
                    val scale = lerp(1f, 1f + 4.dp.toPx() / height, progress)
                    val maxOffset = size.minDimension.coerceAtLeast(1f)
                    val offset = interactiveHighlight.offset
                    translationX = maxOffset * tanh(0.05f * offset.x / maxOffset)
                    translationY = maxOffset * tanh(0.05f * offset.y / maxOffset)

                    val maxDragScale = 4.dp.toPx() / height
                    val offsetAngle = atan2(offset.y, offset.x)
                    val maxDim = size.maxDimension.coerceAtLeast(1f)
                    scaleX = scale + maxDragScale * abs(cos(offsetAngle) * offset.x / maxDim) *
                        (width / height).fastCoerceAtMost(1f)
                    scaleY = scale + maxDragScale * abs(sin(offsetAngle) * offset.y / maxDim) *
                        (height / width).fastCoerceAtMost(1f)
                }
                block
            } else {
                null
            }
        }
        val onDrawSurfaceBlock = remember(tint, useRealBackdrop, resolvedSurface) {
            val block: DrawScope.() -> Unit = {
                if (tint.isSpecified) {
                    if (useRealBackdrop) {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.80f))
                    } else {
                        drawRect(tint)
                    }
                }
                if (resolvedSurface.isSpecified) {
                    drawRect(resolvedSurface)
                }
            }
            block
        }
        val backdropMod = remember(
            backdrop,
            shapeProvider,
            effectsBlock,
            highlightBlock,
            shadowBlock,
            layerBlock,
            onDrawSurfaceBlock,
        ) {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = shapeProvider,
                effects = effectsBlock,
                highlight = highlightBlock,
                shadow = shadowBlock,
                layerBlock = layerBlock,
                onDrawSurface = onDrawSurfaceBlock,
            )
        }
        backdropMod
            .then(if (isInteractive && enabled) interactiveHighlight.modifier else Modifier)
            .then(if (isInteractive && enabled) interactiveHighlight.gestureModifier else Modifier)
    } else {
        val fallbackBg = when {
            tint.isSpecified -> tint
            dark -> Glass.ClearSurface
            else -> Palette.SearchBg
        }
        val isLightSurface = when {
            tint.isSpecified -> fallbackBg.luminance() > 0.55f
            dark -> false
            else -> !isDark
        }
        val restRingColor = when {
            tint.isSpecified && !isLightSurface -> Color.White.copy(alpha = 0.28f)
            isLightSurface -> Color(0x22707385)
            else -> Color(0x2A8A90A6)
        }
        val restTopHighlightAlpha = when {
            tint.isSpecified && !isLightSurface -> 0.42f
            isLightSurface -> 0.78f
            else -> 0.24f
        }
        val restBottomEdgeColor = if (isLightSurface) Color(0x16111322) else Color(0x2C000000)
        val pressedInnerShadowColor = if (isLightSurface) Color(0x24141524) else Color(0x42000000)
        Modifier
            .then(
                if (isInteractive && enabled) {
                    Modifier.graphicsLayer {
                        val p = interactiveHighlight.pressProgress
                        val s = lerp(1f, 0.955f, p)
                        scaleX = s
                        scaleY = s
                        translationY = lerp(0f, 0.9.dp.toPx(), p)
                    }
                } else {
                    Modifier
                },
            )
            .then(
                when {
                    !isDark && tint.isSpecified -> Modifier.shadow(
                        elevation = 6.dp,
                        shape = shape,
                        ambientColor = tint.copy(alpha = 0.24f),
                        spotColor = tint.copy(alpha = 0.32f),
                    )
                    !isDark && !dark -> Modifier.shadow(
                        elevation = 2.dp,
                        shape = shape,
                        ambientColor = Color(0x121F2636),
                        spotColor = Color(0x1E192239),
                    )
                    else -> Modifier
                },
            )
            .clip(shape)
            .background(fallbackBg, shape)
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                val h = size.height.coerceAtLeast(1f)
                val ringWidthPx = 0.85.dp.toPx() * 2f
                val topRimWidthPx = 1.dp.toPx() * 2f
                val bottomRimWidthPx = 1.1.dp.toPx() * 2f
                val pressedShadowWidthPx = 3.2.dp.toPx() * 2f
                val topRimEndY = (h * 0.48f).coerceAtMost(12.dp.toPx()).coerceAtLeast(1f)
                val bottomRimStartY = (h * 0.56f).coerceAtLeast(h - 10.dp.toPx()).coerceAtLeast(0f)
                val pressedShadowEndY = (h * 0.52f).coerceAtMost(14.dp.toPx()).coerceAtLeast(1f)

                val topHighlightBrush = Brush.verticalGradient(
                    colors = listOf(Color.White, Color.Transparent),
                    startY = 0f,
                    endY = topRimEndY,
                )
                val bottomBevelBrush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, restBottomEdgeColor),
                    startY = bottomRimStartY,
                    endY = h,
                )
                val pressedTopRecessBrush = Brush.verticalGradient(
                    colors = listOf(pressedInnerShadowColor, Color.Transparent),
                    startY = 0f,
                    endY = pressedShadowEndY,
                )
                onDrawWithContent {
                    drawContent()
                    val p = if (isInteractive && enabled) {
                        interactiveHighlight.pressProgress.fastCoerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    // 常态：顶部环境高光 + 底部轻暗边 + 极细内环，呈现微凸键帽层次
                    if (p < 0.99f) {
                        val restFade = 1f - p
                        drawOutline(
                            outline = outline,
                            brush = bottomBevelBrush,
                            alpha = restFade,
                            style = Stroke(bottomRimWidthPx),
                        )
                        drawOutline(
                            outline = outline,
                            brush = topHighlightBrush,
                            alpha = restTopHighlightAlpha * restFade,
                            style = Stroke(topRimWidthPx),
                        )
                    }
                    // 按压态：切换为顶部柔和内凹暗影，模拟键帽轻压反馈
                    if (p > 0.01f) {
                        drawOutline(
                            outline = outline,
                            brush = pressedTopRecessBrush,
                            alpha = p,
                            style = Stroke(pressedShadowWidthPx),
                        )
                    }
                    drawOutline(
                        outline = outline,
                        color = restRingColor,
                        style = Stroke(ringWidthPx),
                    )
                }
            }
            .then(if (isInteractive && enabled) interactiveHighlight.modifier else Modifier)
            .then(if (isInteractive && enabled) interactiveHighlight.gestureModifier else Modifier)
    }

    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .then(drawMod)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.tick()
                    onClick()
                },
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun GlassCircleButton(
    icon: XIcon,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ControlSize,
    dark: Boolean = false,
    tint: Color = if (dark) Color.White else Palette.TextPrimary,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
    accentFill: Color = Color.Unspecified,
) {
    LiquidGlassButton(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = CircleShape,
        enabled = enabled,
        dark = dark,
        tint = accentFill,
    ) {
        XianqiIcon(
            icon = icon,
            color = if (enabled) tint else tint.copy(alpha = 0.38f),
            size = iconSize,
            contentDescription = contentDescription,
        )
    }
}

@Composable
internal fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Search,
    onSearch: (() -> Unit)? = null,
    leadingIcon: XIcon? = XIcon.Search,
    trailingIcon: XIcon? = null,
    onTrailingClick: (() -> Unit)? = null,
    label: String? = null,
) {
    val inSampled = LocalGlassInSampledContent.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val focusColorSpec = tween<Color>(durationMillis = 200, easing = GlassMotion.MoseSnapEase)
    val focusRing by animateColorAsState(
        targetValue = if (focused) Palette.Brand.copy(alpha = 0.78f) else Color.Transparent,
        animationSpec = focusColorSpec,
        label = "fieldFocusRing",
    )
    val focusProgress by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = GlassMotion.MoseSnapEase),
        label = "fieldFocusProgress",
    )
    val leadingColor by animateColorAsState(
        targetValue = if (focused) Palette.Brand else Palette.TextSecondary,
        animationSpec = focusColorSpec,
        label = "fieldLeadingColor",
    )
    val shape = if (!inSampled) CapsuleShape else FieldShape

    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(start = 6.dp, bottom = 5.dp),
            )
        }
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .then(
                    if (focusRing.alpha > 0.01f) {
                        Modifier.border(
                            width = lerp(0.85f, 1.5f, focusProgress).dp,
                            color = focusRing,
                            shape = shape,
                        )
                    } else {
                        Modifier
                    },
                ),
            shape = shape,
            fill = if (inSampled) Palette.SearchBg else Glass.Fill,
            elevation = if (inSampled) 0.dp else 8.dp,
            liquid = !inSampled,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    XianqiIcon(
                        icon = leadingIcon,
                        color = leadingColor,
                        size = 18.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.TextPrimary),
                        cursorBrush = SolidColor(Palette.Brand),
                        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                        keyboardActions = KeyboardActions(
                            onSearch = { onSearch?.invoke() },
                            onDone = { onSearch?.invoke() },
                        ),
                        interactionSource = interactionSource,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (trailingIcon != null && onTrailingClick != null) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onTrailingClick,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(icon = trailingIcon, color = Palette.TextSecondary, size = 16.dp, contentDescription = "清空")
                    }
                }
            }
        }
    }
}

@Composable
fun GlassActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    height: Dp = 42.dp,
) {
    val bgTint = if (prominent) {
        if (enabled) Glass.ActionFill else Glass.ActionFill.copy(alpha = 0.45f)
    } else {
        Color.Unspecified
    }
    val fg = if (prominent) Glass.ActionText else Palette.TextPrimary

    LiquidGlassButton(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = CapsuleShape,
        enabled = enabled,
        tint = bgTint,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leadingIcon?.invoke()
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun LiquidToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = Palette.IsDark
    val accentColor = Palette.Brand
    val trackColor = if (isDark) Color(0xFF787880).copy(alpha = 0.36f) else Color(0xFF787880).copy(alpha = 0.22f)
    val outerBackdrop = if (LocalGlassInSampledContent.current) NoopBackdrop else LocalBackdrop.current

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20f.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    val latestChecked by rememberUpdatedState(checked)
    val latestOnCheckedChange by rememberUpdatedState(onCheckedChange)
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    val dampedDragAnimation = remember(animationScope, isLtr, dragWidth) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.42f,
            onDragStarted = {},
            onDragStopped = {
                if (didDrag) {
                    val next = targetValue >= 0.5f
                    if (next != latestChecked) haptics.tick()
                    fraction = if (next) 1f else 0f
                    latestOnCheckedChange(next)
                    didDrag = false
                } else {
                    val next = fraction < 0.5f
                    haptics.tick()
                    fraction = if (next) 1f else 0f
                    latestOnCheckedChange(next)
                }
            },
            onDrag = { _, dragAmount ->
                if (!didDrag && abs(dragAmount.x) > 1.5f) {
                    didDrag = true
                }
                val delta = dragAmount.x / dragWidth
                fraction =
                    if (isLtr) (fraction + delta).fastCoerceIn(0f, 1f)
                    else (fraction - delta).fastCoerceIn(0f, 1f)
            },
        )
    }

    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { fraction }.collectLatest { f ->
            dampedDragAnimation.updateValue(f)
        }
    }
    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (abs(target - fraction) > 0.01f) {
            fraction = target
            dampedDragAnimation.animateToValue(target)
        }
    }

    val trackBackdrop = rememberLayerBackdrop()
    val trackDrawBehind = remember(dampedDragAnimation, trackColor, accentColor) {
        val block: DrawScope.() -> Unit = {
            val f = dampedDragAnimation.value
            drawRect(lerp(trackColor, accentColor, f))
        }
        block
    }
    val thumbBackdropDraw = remember(dampedDragAnimation) {
        val block: DrawScope.(DrawScope.() -> Unit) -> Unit = { drawBackdrop ->
            val p = dampedDragAnimation.pressProgress
            val sx = lerp(2f / 3f, 0.78f, p)
            val sy = lerp(0f, 0.78f, p)
            scale(sx, sy) { drawBackdrop() }
        }
        block
    }
    val combinedBackdrop = rememberCombinedBackdrop(
        outerBackdrop,
        rememberBackdrop(trackBackdrop, thumbBackdropDraw),
    )
    val thumbEffects = remember(dampedDragAnimation) {
        val block: BackdropEffectScope.() -> Unit = {
            val p = dampedDragAnimation.pressProgress
            blur(6f.dp.toPx() * (1f - p))
            lens(
                refractionHeight = 5f.dp.toPx() * p,
                refractionAmount = 10f.dp.toPx() * p,
                chromaticAberration = true,
            )
        }
        block
    }
    val thumbHighlight = remember(dampedDragAnimation) {
        val baseWidth = Highlight.Ambient.width / 1.4f
        val baseBlur = Highlight.Ambient.blurRadius / 1.4f
        val block: () -> Highlight = {
            val p = dampedDragAnimation.pressProgress
            Highlight.Ambient.copy(
                width = baseWidth,
                blurRadius = baseBlur,
                alpha = p,
            )
        }
        block
    }
    val thumbShadow = remember {
        val s = Shadow(
            radius = 5.dp,
            offset = DpOffset(0.dp, 2.dp),
            color = Color.Black.copy(alpha = 0.14f),
        )
        val block: () -> Shadow = { s }
        block
    }
    val thumbInnerShadow = remember(dampedDragAnimation) {
        val block: () -> InnerShadow = {
            val p = dampedDragAnimation.pressProgress
            InnerShadow(radius = 4f.dp * p, alpha = p)
        }
        block
    }
    val thumbLayerBlock = remember(dampedDragAnimation) {
        val block: GraphicsLayerScope.() -> Unit = {
            scaleX = dampedDragAnimation.scaleX
            scaleY = dampedDragAnimation.scaleY
            val velocity = dampedDragAnimation.velocity / 50f
            scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
            scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
        }
        block
    }
    val thumbOnDrawSurface = remember(dampedDragAnimation) {
        val block: DrawScope.() -> Unit = {
            val p = dampedDragAnimation.pressProgress
            drawRect(Color.White.copy(alpha = 1f - p * 0.92f))
        }
        block
    }
    val thumbBackdropModifier = remember(
        combinedBackdrop,
        thumbEffects,
        thumbHighlight,
        thumbShadow,
        thumbInnerShadow,
        thumbLayerBlock,
        thumbOnDrawSurface,
    ) {
        Modifier.drawBackdrop(
            backdrop = combinedBackdrop,
            shape = ControlCapsuleShape,
            effects = thumbEffects,
            highlight = thumbHighlight,
            shadow = thumbShadow,
            innerShadow = thumbInnerShadow,
            layerBlock = thumbLayerBlock,
            onDrawSurface = thumbOnDrawSurface,
        )
    }

    Box(
        modifier = modifier.height(32.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .layerBackdrop(trackBackdrop)
                .clip(CapsuleShape)
                .drawBehind(trackDrawBehind)
                .size(58.dp, 28.dp),
        )

        Box(
            Modifier
                .graphicsLayer {
                    val f = dampedDragAnimation.value
                    val pad = 2f.dp.toPx()
                    translationX =
                        if (isLtr) lerp(pad, pad + dragWidth, f)
                        else lerp(-pad, -(pad + dragWidth), f)
                }
                .semantics { role = Role.Switch }
                .then(dampedDragAnimation.modifier)
                .then(thumbBackdropModifier)
                .size(34.dp, 24.dp),
        )
    }
}

@Composable
fun LiquidSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 42.dp,
    floating: Boolean = false,
) {
    if (items.isEmpty()) return

    val isDark = Palette.IsDark
    val inSampled = LocalGlassInSampledContent.current
    val outerBackdrop = if (floating && !inSampled) LocalBackdrop.current else NoopBackdrop
    val hasOuterBackdrop = outerBackdrop !== NoopBackdrop

    val trackFill = if (floating && !inSampled) Glass.RegularSurface else Palette.SearchBg
    val pillFill = if (isDark) Color(0xFF2B2F3D) else Color.White
    val highlightColor = Glass.HighlightColor
    val shadowColor = Glass.AmbientShadow
    val count = items.size
    val clampedIdx = selectedIndex.coerceIn(0, count - 1)

    val trackBackdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()
    val latestOnSelect by rememberUpdatedState(onSelect)
    var currentIdx by remember { mutableIntStateOf(clampedIdx) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        contentAlignment = Alignment.CenterStart,
    ) {
        val innerPadPx = with(density) { 3.dp.toPx() }
        val cellWidthPx = ((constraints.maxWidth.toFloat() - innerPadPx * 2f) / count).coerceAtLeast(1f)

        val haptics = LocalHapticFeedback.current
        var lastHovered by remember { mutableIntStateOf(clampedIdx) }
        val dragAnim = remember(animationScope, count, cellWidthPx, isLtr) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = clampedIdx.toFloat(),
                valueRange = 0f..(count - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.09f,
                onDragStarted = {
                    lastHovered = targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
                },
                onDragStopped = {
                    val target = targetValue.fastRoundToInt().fastCoerceIn(0, count - 1)
                    if (target != currentIdx) haptics.tick()
                    currentIdx = target
                    animateToValue(target.toFloat())
                    latestOnSelect(target)
                },
                onDrag = { _, dragAmount ->
                    val next = (targetValue + dragAmount.x / cellWidthPx * if (isLtr) 1f else -1f)
                        .fastCoerceIn(0f, (count - 1).toFloat())
                    val hovered = next.fastRoundToInt().fastCoerceIn(0, count - 1)
                    if (hovered != lastHovered) {
                        lastHovered = hovered
                        haptics.tick()
                    }
                    updateValue(next)
                },
            )
        }

        LaunchedEffect(clampedIdx, dragAnim) {
            if (currentIdx != clampedIdx || abs(dragAnim.targetValue - clampedIdx.toFloat()) > 0.01f) {
                currentIdx = clampedIdx
                dragAnim.animateToValue(clampedIdx.toFloat())
            }
        }

        val isInteracting by remember(dragAnim) {
            derivedStateOf {
                dragAnim.isUserDragging ||
                    dragAnim.pressProgress > 0.001f ||
                    abs(dragAnim.velocity) > 0.05f
            }
        }
        val useLiquidPill = floating || isInteracting

        val trackMod = if (hasOuterBackdrop) {
            val trackEffects = remember {
                val block: BackdropEffectScope.() -> Unit = {
                    vibrancy()
                    blur(6.dp.toPx())
                    lens(12.dp.toPx(), 20.dp.toPx(), depthEffect = true)
                }
                block
            }
            val trackHighlight = remember(isDark, highlightColor) {
                val h = Highlight(
                    width = 0.65.dp,
                    blurRadius = 0.3.dp,
                    alpha = if (isDark) 0.72f else 0.92f,
                    style = HighlightStyle.Default(color = highlightColor),
                )
                val block: () -> Highlight = { h }
                block
            }
            val trackShadow = remember(shadowColor) {
                val s = Shadow(
                    radius = 16.dp,
                    offset = DpOffset(0.dp, 5.dp),
                    color = shadowColor,
                )
                val block: () -> Shadow = { s }
                block
            }
            val trackOnDrawSurface = remember(trackFill) {
                val block: DrawScope.() -> Unit = { drawRect(trackFill) }
                block
            }
            remember(
                outerBackdrop,
                trackEffects,
                trackHighlight,
                trackShadow,
                trackOnDrawSurface,
            ) {
                Modifier.drawBackdrop(
                    backdrop = outerBackdrop,
                    shape = ControlCapsuleShape,
                    effects = trackEffects,
                    highlight = trackHighlight,
                    shadow = trackShadow,
                    onDrawSurface = trackOnDrawSurface,
                )
            }
        } else {
            Modifier
                .clip(CapsuleShape)
                .background(trackFill, CapsuleShape)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (useLiquidPill) Modifier.layerBackdrop(trackBackdrop) else Modifier)
                .then(trackMod),
        )

        val pillLayerBlock = remember(dragAnim) {
            val block: GraphicsLayerScope.() -> Unit = {
                scaleX = dragAnim.scaleX
                scaleY = dragAnim.scaleY
                val stretch = (abs(dragAnim.velocity) / 12f).fastCoerceIn(0f, 0.18f)
                scaleX /= 1f - stretch
                scaleY *= 1f - stretch * 0.34f
            }
            block
        }
        val combinedBackdrop = rememberCombinedBackdrop(outerBackdrop, trackBackdrop)
        val pillEffects = remember(dragAnim) {
            val block: BackdropEffectScope.() -> Unit = {
                val p = dragAnim.pressProgress
                lens(
                    refractionHeight = 7.dp.toPx() * p,
                    refractionAmount = 12.dp.toPx() * p,
                    chromaticAberration = true,
                )
            }
            block
        }
        val pillHighlight = remember(dragAnim, isDark, highlightColor) {
            val restAlpha = if (isDark) 0.5f else 0.85f
            val style = HighlightStyle.Default(color = highlightColor)
            val block: () -> Highlight = {
                val p = dragAnim.pressProgress
                Highlight(
                    width = 0.6.dp,
                    blurRadius = 0.3.dp,
                    alpha = lerp(restAlpha, 1f, p),
                    style = style,
                )
            }
            block
        }
        val pillShadow = remember(isDark, shadowColor) {
            val s = Shadow(
                radius = 8.dp,
                offset = DpOffset(0.dp, 2.dp),
                color = shadowColor,
                alpha = if (isDark) 0.55f else 0.65f,
            )
            val block: () -> Shadow = { s }
            block
        }
        val pillInnerShadow = remember(dragAnim) {
            val block: () -> InnerShadow = {
                val p = dragAnim.pressProgress
                InnerShadow(radius = 5.dp * p, alpha = p * 0.7f)
            }
            block
        }
        val pillOnDrawSurface = remember(dragAnim, pillFill) {
            val block: DrawScope.() -> Unit = {
                val p = dragAnim.pressProgress
                drawRect(pillFill.copy(alpha = lerp(0.94f, 0.28f, p)))
            }
            block
        }
        val pillBackdropMod = remember(
            combinedBackdrop,
            pillEffects,
            pillHighlight,
            pillShadow,
            pillInnerShadow,
            pillLayerBlock,
            pillOnDrawSurface,
        ) {
            Modifier.drawBackdrop(
                backdrop = combinedBackdrop,
                shape = ControlCapsuleShape,
                effects = pillEffects,
                highlight = pillHighlight,
                shadow = pillShadow,
                innerShadow = pillInnerShadow,
                layerBlock = pillLayerBlock,
                onDrawSurface = pillOnDrawSurface,
            )
        }
        val restHighlight = remember(isDark, highlightColor) {
            val h = Highlight(
                width = 0.6.dp,
                blurRadius = 0.3.dp,
                alpha = if (isDark) 0.5f else 0.85f,
                style = HighlightStyle.Default(color = highlightColor),
            )
            val block: () -> Highlight = { h }
            block
        }
        val restOnDrawSurface = remember(pillFill) {
            val color = pillFill.copy(alpha = 0.94f)
            val block: DrawScope.() -> Unit = { drawRect(color) }
            block
        }
        val restPillMod = remember(restHighlight, pillShadow, restOnDrawSurface) {
            Modifier.drawBackdrop(
                backdrop = NoopBackdrop,
                shape = ControlCapsuleShape,
                effects = ControlNoopEffects,
                highlight = restHighlight,
                shadow = pillShadow,
                onDrawSurface = restOnDrawSurface,
            )
        }

        Box(
            modifier = Modifier
                .padding(horizontal = 3.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dragAnim.value * cellWidthPx
                        else size.width - (dragAnim.value + 1f) * cellWidthPx
                }
                .then(dragAnim.modifier)
                .height(height - 6.dp)
                .fillMaxWidth(1f / count),
        ) {
            if (useLiquidPill) {
                Box(modifier = Modifier.fillMaxSize().then(pillBackdropMod))
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(pillLayerBlock)
                        .then(restPillMod),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { idx, label ->
                val active = idx == clampedIdx
                val labelColor by animateColorAsState(
                    targetValue = if (active) Palette.Brand else Palette.TextSecondary,
                    animationSpec = GlassMotion.ColorTween,
                    label = "segLabelColor",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (currentIdx != idx) haptics.tick()
                            currentIdx = idx
                            dragAnim.animateToValue(idx.toFloat())
                            onSelect(idx)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun LiquidProgressSlider(
    fraction: Float,
    enabled: Boolean,
    onSeekCommit: (Float) -> Unit,
    onScrubbing: (dragging: Boolean, fraction: Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    height: Dp = 26.dp,
    accentColor: Color = Palette.Brand,
    inactiveColor: Color = Color.White.copy(alpha = 0.26f),
    isPlaying: Boolean = false,
) {
    val trackBackdrop = rememberLayerBackdrop()
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val haptics = LocalHapticFeedback.current
    val animationScope = rememberCoroutineScope()
    val latestOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val latestOnScrubbing by rememberUpdatedState(onScrubbing)
    var scrubbing by remember { mutableStateOf(false) }

    val waveAmpState = animateFloatAsState(
        targetValue = if (enabled && isPlaying && !scrubbing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 240f),
        label = "sliderWaveAmp",
    )
    val waveActive by remember(waveAmpState) {
        derivedStateOf { waveAmpState.value > 0.005f }
    }
    var wavePhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(waveActive) {
        if (!waveActive) return@LaunchedEffect
        var lastNanos = 0L
        val twoPi = (2.0 * PI).toFloat()
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = frameNanos
                wavePhase = (wavePhase + dt * 5.2f) % twoPi
            }
        }
    }

    val trackStrokeDpState = animateFloatAsState(
        targetValue = if (scrubbing) 5.8f else 3.4f,
        animationSpec = GlassMotion.TactileSpring,
        label = "sliderTrackStroke",
    )
    val scrubGlowState = animateFloatAsState(
        targetValue = if (enabled && scrubbing) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (scrubbing) 140 else 260,
            easing = GlassMotion.MoseSnapEase,
        ),
        label = "sliderScrubGlow",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth = constraints.maxWidth.coerceAtLeast(1)

        val dragAnim = remember(animationScope, trackWidth, isLtr, enabled) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = fraction.fastCoerceIn(0f, 1f),
                valueRange = 0f..1f,
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 1.56f,
                onDragStarted = {
                    if (enabled) {
                        scrubbing = true
                        haptics.tick()
                        latestOnScrubbing(true, value)
                    }
                },
                onDragStopped = {
                    if (enabled && scrubbing) {
                        scrubbing = false
                        latestOnScrubbing(false, targetValue)
                        latestOnSeekCommit(targetValue)
                    }
                },
                onDrag = { _, dragAmount ->
                    if (!enabled) return@DampedDragAnimation
                    val dir = if (isLtr) 1f else -1f
                    val delta = dragAmount.x / trackWidth * dir
                    val prev = targetValue
                    val next = (prev + delta).fastCoerceIn(0f, 1f)
                    if (prev > 0f && prev < 1f && (next == 0f || next == 1f)) {
                        haptics.tick()
                    }
                    updateValue(next)
                    latestOnScrubbing(true, next)
                },
            )
        }

        LaunchedEffect(fraction, scrubbing) {
            if (!scrubbing) {
                dragAnim.snapValue(fraction.fastCoerceIn(0f, 1f))
            }
        }

        val wavePath = remember { Path() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (enabled) Modifier.layerBackdrop(trackBackdrop) else Modifier)
                .then(
                    if (!enabled) {
                        Modifier
                    } else {
                        Modifier.pointerInput(trackWidth, isLtr) {
                            detectTapGestures { pos ->
                                val ratio = (pos.x / trackWidth).fastCoerceIn(0f, 1f)
                                val target = if (isLtr) ratio else 1f - ratio
                                haptics.tick()
                                dragAnim.animateToValue(target)
                                latestOnSeekCommit(target)
                            }
                        }
                    },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
            ) {
                val cy = size.height / 2f
                val strokePx = trackStrokeDpState.value.dp.toPx()
                val scrubGlow = scrubGlowState.value
                val waveAmp = waveAmpState.value
                val glowExtraPx = lerp(3.0f, 7.5f, scrubGlow).dp.toPx()
                val glowAlpha = lerp(0.24f, 0.42f, scrubGlow)
                val activeW = (size.width * dragAnim.progress).fastCoerceIn(0f, size.width)

                drawLine(
                    color = inactiveColor,
                    start = Offset(0f, cy),
                    end = Offset(size.width, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )

                if (activeW > 0.5f) {
                    if (waveAmp <= 0.01f) {
                        drawLine(
                            color = accentColor.copy(alpha = glowAlpha),
                            start = Offset(0f, cy),
                            end = Offset(activeW, cy),
                            strokeWidth = strokePx + glowExtraPx,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = accentColor,
                            start = Offset(0f, cy),
                            end = Offset(activeW, cy),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                        // 细微镜面丝光，强化液态轨道质感
                        val sheenY = cy - strokePx * 0.22f
                        drawLine(
                            color = Color.White.copy(alpha = lerp(0.22f, 0.50f, scrubGlow)),
                            start = Offset(0f, sheenY),
                            end = Offset(activeW, sheenY),
                            strokeWidth = (strokePx * 0.26f).coerceAtLeast(0.8.dp.toPx()),
                            cap = StrokeCap.Round,
                        )
                    } else {
                        val ampPx = 2.3.dp.toPx() * waveAmp
                        val waveLenPx = 22.dp.toPx().coerceAtLeast(12f)
                        val k = (2.0 * PI / waveLenPx).toFloat()
                        val taperPx = 8.dp.toPx()
                        val stepPx = 3.dp.toPx().coerceAtLeast(2f)

                        wavePath.reset()
                        var x = 0f
                        var first = true
                        while (x <= activeW) {
                            val edgeStart = (x / taperPx).fastCoerceIn(0f, 1f)
                            val edgeEnd = ((activeW - x) / taperPx).fastCoerceIn(0f, 1f)
                            val envelope = edgeStart * edgeEnd
                            val y = cy + sin(x * k - wavePhase) * ampPx * envelope
                            if (first) {
                                wavePath.moveTo(x, y)
                                first = false
                            } else {
                                wavePath.lineTo(x, y)
                            }
                            if (x == activeW) break
                            x = (x + stepPx).coerceAtMost(activeW)
                        }

                        drawPath(
                            path = wavePath,
                            color = accentColor.copy(alpha = glowAlpha),
                            style = Stroke(
                                width = strokePx + glowExtraPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                        drawPath(
                            path = wavePath,
                            color = accentColor,
                            style = Stroke(
                                width = strokePx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    // 拖拽时在当前把手处绽放柔和微光尾迹
                    if (scrubGlow > 0.01f) {
                        val tipRadius = lerp(9f, 18f, scrubGlow).dp.toPx()
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.28f * scrubGlow),
                                    accentColor.copy(alpha = 0.36f * scrubGlow),
                                    Color.Transparent,
                                ),
                                center = Offset(activeW, cy),
                                radius = tipRadius,
                            ),
                            radius = tipRadius,
                            center = Offset(activeW, cy),
                        )
                    }
                }
            }
        }

        if (enabled) {
            val thumbBackdropDraw = remember(dragAnim) {
                val block: DrawScope.(DrawScope.() -> Unit) -> Unit = { drawBackdrop ->
                    val p = dragAnim.pressProgress
                    scale(lerp(0.75f, 1.15f, p), lerp(0f, 1.15f, p)) { drawBackdrop() }
                }
                block
            }
            val thumbBackdrop = rememberBackdrop(trackBackdrop, thumbBackdropDraw)
            val thumbEffects = remember(dragAnim) {
                val block: BackdropEffectScope.() -> Unit = {
                    val p = dragAnim.pressProgress
                    blur(4f.dp.toPx() * (1f - p))
                    lens(
                        refractionHeight = 6f.dp.toPx() * p,
                        refractionAmount = 10f.dp.toPx() * p,
                        chromaticAberration = true,
                    )
                }
                block
            }
            val thumbHighlight = remember(dragAnim) {
                val block: () -> Highlight = {
                    val p = dragAnim.pressProgress
                    Highlight.Ambient.copy(
                        width = 0.7.dp,
                        blurRadius = 0.35.dp,
                        alpha = lerp(0.62f, 1f, p),
                    )
                }
                block
            }
            val thumbShadow = remember(dragAnim) {
                val block: () -> Shadow = {
                    val p = dragAnim.pressProgress
                    Shadow(
                        radius = (lerp(6f, 10f, p)).dp,
                        offset = DpOffset(0.dp, lerp(2f, 3f, p).dp),
                        color = Color.Black.copy(alpha = lerp(0.30f, 0.42f, p)),
                    )
                }
                block
            }
            val thumbInnerShadow = remember(dragAnim) {
                val block: () -> InnerShadow = {
                    val p = dragAnim.pressProgress
                    InnerShadow(radius = 3.dp * p, alpha = p * 0.85f)
                }
                block
            }
            val thumbLayerBlock = remember(dragAnim) {
                val block: GraphicsLayerScope.() -> Unit = {
                    scaleX = dragAnim.scaleX
                    scaleY = dragAnim.scaleY
                    val stretch = (abs(dragAnim.velocity) / 11f).fastCoerceIn(0f, 0.24f)
                    scaleX /= 1f - stretch
                    scaleY *= 1f - stretch * 0.32f
                }
                block
            }
            val thumbOnDrawSurface = remember(dragAnim, accentColor) {
                val block: DrawScope.() -> Unit = {
                    val p = dragAnim.pressProgress
                    drawRect(Color.White.copy(alpha = 1f - p * 0.82f))
                    if (p > 0.01f) {
                        drawRect(accentColor.copy(alpha = 0.14f * p))
                    }
                }
                block
            }
            val thumbBackdropMod = remember(
                thumbBackdrop,
                thumbEffects,
                thumbHighlight,
                thumbShadow,
                thumbInnerShadow,
                thumbLayerBlock,
                thumbOnDrawSurface,
            ) {
                Modifier.drawBackdrop(
                    backdrop = thumbBackdrop,
                    shape = ControlCapsuleShape,
                    effects = thumbEffects,
                    highlight = thumbHighlight,
                    shadow = thumbShadow,
                    innerShadow = thumbInnerShadow,
                    layerBlock = thumbLayerBlock,
                    onDrawSurface = thumbOnDrawSurface,
                )
            }
            Box(
                Modifier
                    .graphicsLayer {
                        val rawX = -size.width / 2f + trackWidth * dragAnim.progress
                        translationX = rawX.fastCoerceIn(
                            -size.width / 4f,
                            trackWidth - size.width * 3f / 4f,
                        ) * if (isLtr) 1f else -1f
                    }
                    .then(dragAnim.modifier)
                    .then(thumbBackdropMod)
                    .size(20.dp, 13.dp),
            )
        }
    }
}

private fun shouldDismissSwipe(
    dragOffsetPx: Float,
    velocityPxPerSec: Float,
    containerSizePx: Float,
): Boolean = dragOffsetPx > containerSizePx * 0.28f || velocityPxPerSec > 1100f

@Composable
fun LiquidModalContainer(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 480.dp,
    backdrop: Backdrop = LocalBackdrop.current,
    swipeToDismiss: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val dimAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(0.90f) }
    val dragOffsetY = remember { Animatable(0f) }
    var dialogHeightPx by remember { mutableFloatStateOf(360f) }
    var dismissing by remember { mutableStateOf(false) }

    fun dismissSmooth(initialVelocity: Float = 0f) {
        if (dismissing) return
        dismissing = true
        scope.launch {
            launch { dimAnim.animateTo(0f, tween(durationMillis = 160, easing = GlassMotion.ExitEase)) }
            if (initialVelocity > 0f || dragOffsetY.value > 12f) {
                launch {
                    dragOffsetY.animateTo(
                        targetValue = (dialogHeightPx * 0.85f).coerceAtLeast(240f),
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 420f),
                        initialVelocity = initialVelocity,
                    )
                }
            } else {
                launch { scaleAnim.animateTo(0.93f, tween(durationMillis = 160, easing = GlassMotion.ExitEase)) }
            }
            delay(155)
            latestOnDismiss()
        }
    }

    LaunchedEffect(Unit) {
        dimAnim.animateTo(1f, tween(durationMillis = 190, easing = GlassMotion.FluidEase))
    }
    LaunchedEffect(Unit) {
        scaleAnim.animateTo(1f, GlassMotion.BloomSpring)
    }

    val dimBase = Glass.DialogDim
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val dragDismissProgress = (dragOffsetY.value / dialogHeightPx.coerceAtLeast(1f)).fastCoerceIn(0f, 1f)
                val effectiveAlpha = dimBase.alpha * dimAnim.value * (1f - dragDismissProgress * 0.65f)
                drawRect(dimBase.copy(alpha = effectiveAlpha.fastCoerceIn(0f, 1f)))
            }
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { dismissSmooth() },
            )
            .padding(horizontal = 20.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        val isDark = Palette.IsDark
        val hasBackdrop = backdrop !== NoopBackdrop
        val surfaceTint = Glass.ThickSurface
        val highlightColor = Glass.HighlightColor
        val shadowColor = Glass.AmbientShadow
        val modalEffects = remember(hasBackdrop, isDark) {
            val block: BackdropEffectScope.() -> Unit = {
                if (hasBackdrop) {
                    colorControls(
                        brightness = if (isDark) 0f else 0.16f,
                        saturation = 1.5f,
                    )
                    blur(if (isDark) 14f.dp.toPx() else 18f.dp.toPx())
                    lens(22f.dp.toPx(), 42f.dp.toPx(), depthEffect = true)
                }
            }
            block
        }
        val modalHighlight = remember(isDark, highlightColor) {
            val h = Highlight(
                width = 0.75.dp,
                blurRadius = 0.4.dp,
                alpha = if (isDark) 0.68f else 0.92f,
                style = HighlightStyle.Default(
                    color = highlightColor,
                    angle = 45f,
                    falloff = 1.15f,
                ),
            )
            val block: () -> Highlight = { h }
            block
        }
        val modalShadow = remember(shadowColor) {
            val s = Shadow(
                radius = 32.dp,
                offset = DpOffset(0.dp, 12.dp),
                color = shadowColor,
            )
            val block: () -> Shadow = { s }
            block
        }
        val modalOnDrawSurface = remember(surfaceTint) {
            val block: DrawScope.() -> Unit = { drawRect(surfaceTint) }
            block
        }
        val modalBackdropMod = remember(
            backdrop,
            modalEffects,
            modalHighlight,
            modalShadow,
            modalOnDrawSurface,
        ) {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = ModalShapeProvider,
                effects = modalEffects,
                highlight = modalHighlight,
                shadow = modalShadow,
                onDrawSurface = modalOnDrawSurface,
            )
        }

        Column(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .onSizeChanged { dialogHeightPx = it.height.toFloat().coerceAtLeast(180f) }
                .graphicsLayer {
                    val dragDismissProgress = (dragOffsetY.value / dialogHeightPx.coerceAtLeast(1f)).fastCoerceIn(0f, 1f)
                    val s = scaleAnim.value * (1f - dragDismissProgress * 0.045f)
                    scaleX = s
                    scaleY = s
                    translationY = dragOffsetY.value
                    alpha = (dimAnim.value * (1f - dragDismissProgress * 0.35f)).fastCoerceIn(0f, 1f)
                }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .pointerInput(swipeToDismiss) {
                    if (!swipeToDismiss) return@pointerInput
                    val velocityTracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { velocityTracker.resetTracking() },
                        onVerticalDrag = { change, dragAmount ->
                            if (dismissing) return@detectVerticalDragGestures
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val current = dragOffsetY.value
                            val next = if (current + dragAmount < 0f) {
                                (current + dragAmount * 0.24f).coerceAtLeast(-42f)
                            } else {
                                current + dragAmount
                            }
                            scope.launch { dragOffsetY.snapTo(next) }
                        },
                        onDragCancel = {
                            scope.launch { dragOffsetY.animateTo(0f, GlassMotion.BloomSpring) }
                        },
                        onDragEnd = {
                            if (dismissing) return@detectVerticalDragGestures
                            val velY = velocityTracker.calculateVelocity().y
                            if (shouldDismissSwipe(dragOffsetY.value, velY, dialogHeightPx)) {
                                dismissSmooth(initialVelocity = velY.coerceAtLeast(0f))
                            } else {
                                scope.launch {
                                    dragOffsetY.animateTo(0f, GlassMotion.BloomSpring, initialVelocity = velY)
                                }
                            }
                        },
                    )
                }
                .then(modalBackdropMod)
                .padding(horizontal = 22.dp, vertical = 18.dp),
        ) {
            if (swipeToDismiss) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CapsuleShape)
                        .background(
                            if (isDark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.16f),
                        ),
                )
            }
            content()
        }
    }
}

@Composable
fun ThemeAccentOrb(
    accent: ThemeAccent,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val isDark = Palette.IsDark
    val orbColor = if (isDark) accent.swatchDark else accent.swatchLight
    val checkTint = if (isDark) accent.darkOnBrand else accent.lightOnBrand
    val ringColor by animateColorAsState(
        targetValue = if (selected) orbColor else Color.Transparent,
        animationSpec = tween(180),
        label = "accentOrbRing",
    )
    val orbScale by animateFloatAsState(
        targetValue = if (selected) 1.0f else 0.92f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "accentOrbScale",
    )
    val sheen = remember(orbColor) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.40f),
                Color.White.copy(alpha = 0.06f),
                Color.Transparent,
            ),
        )
    }

    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .size(size + 8.dp)
            .clip(CircleShape)
            .border(width = 2.dp, color = ringColor, shape = CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!selected) haptics.tick()
                onClick()
            }
            .semantics {
                contentDescription = accent.label
                this.selected = selected
                role = Role.RadioButton
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale
                }
                .clip(CircleShape)
                .background(orbColor, CircleShape)
                .background(sheen, CircleShape)
                .border(
                    width = 0.6.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.30f else 0.48f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Canvas(modifier = Modifier.size(size * 0.48f)) {
                    val path = Path().apply {
                        moveTo(this@Canvas.size.width * 0.16f, this@Canvas.size.height * 0.52f)
                        lineTo(this@Canvas.size.width * 0.42f, this@Canvas.size.height * 0.78f)
                        lineTo(this@Canvas.size.width * 0.86f, this@Canvas.size.height * 0.24f)
                    }
                    drawPath(
                        path = path,
                        color = checkTint,
                        style = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
        }
    }
}
