package com.xianqi.music.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.xianqi.music.ui.XIcon
import com.xianqi.music.ui.XianqiEmblem
import com.xianqi.music.ui.XianqiIcon
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private val DockCapsuleShape: () -> Shape = { CapsuleShape }
private val DockNoopEffects: BackdropEffectScope.() -> Unit = {}

internal data class GlassNavItem(
    val key: String,
    val label: String,
    val icon: XIcon,
)

/**
 * 宽屏左侧悬浮液态玻璃导航栏（对标灯影 SideRail）。
 * 放在 [GlassPage] 的 `overlay` 层实时折射右侧滚动内容。
 */
@Composable
internal fun GlassSideRail(
    items: List<GlassNavItem>,
    selectedKey: String,
    onSelect: (GlassNavItem) -> Unit,
    onImportAudio: (() -> Unit)?,
    modifier: Modifier = Modifier,
    reservedWidth: Dp = 96.dp,
) {
    val density = LocalDensity.current
    val navBottom = WindowInsets.navigationBars.getBottom(density)
        .let { with(density) { it.toDp() } }
        .coerceAtMost(56.dp)
    val panelWidth = reservedWidth - 14.dp
    val haptics = LocalHapticFeedback.current

    GlassSurface(
        modifier = modifier
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(bottom = navBottom)
            .width(panelWidth)
            .fillMaxHeight(),
        shape = RoundedCornerShape(28.dp),
        elevation = 16.dp,
        liquid = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 6.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            XianqiEmblem(
                modifier = Modifier.size(24.dp),
                waveColor = Palette.Brand,
                bare = true,
            )
            Spacer(Modifier.height(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items.forEach { item ->
                    val selected = item.key == selectedKey
                    val shape = RoundedCornerShape(20.dp)
                    val interaction = remember(item.key) { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .clip(shape)
                            .background(if (selected) Glass.DockHighlight else Color.Transparent)
                            .then(if (selected) Modifier.border(0.8.dp, Glass.Border, shape) else Modifier)
                            .clickable(interactionSource = interaction, indication = null) {
                                if (!selected) haptics.tick()
                                onSelect(item)
                            }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        XianqiIcon(
                            icon = item.icon,
                            color = if (selected) Palette.Brand else Palette.TextSecondary,
                            size = 21.dp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Palette.Brand else Palette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (onImportAudio != null) {
                LiquidGlassButton(
                    onClick = onImportAudio,
                    shape = RoundedCornerShape(20.dp),
                    tint = Palette.Brand,
                    modifier = Modifier.size(46.dp),
                ) {
                    XianqiIcon(
                        icon = XIcon.Plus,
                        color = Palette.OnBrand,
                        size = 20.dp,
                        contentDescription = "导入音频",
                    )
                }
            }
        }
    }
}

/**
 * 窄屏底部悬浮胶囊液态玻璃导航栏（对标灯影 BottomDock，含可拖拽色散折射透镜指示器）。
 */
@Composable
internal fun GlassBottomDock(
    items: List<GlassNavItem>,
    selectedKey: String,
    onSelect: (GlassNavItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val navBottom = WindowInsets.navigationBars.getBottom(density)
        .let { with(density) { it.toDp() } }
        .coerceAtMost(56.dp)

    val isDark = Palette.IsDark
    val accentColor = Palette.Brand
    val containerColor = Glass.RegularSurface.let { it.copy(alpha = it.alpha * 0.88f) }
    val lensRestColor = Glass.LensRestSurface
    val highlightColor = Glass.HighlightColor
    val shadowColor = Glass.AmbientShadow
    val inactiveTint = Palette.TextSecondary
    val pageBackdrop = LocalBackdrop.current
    val hasPageBackdrop = pageBackdrop !== NoopBackdrop

    val tabsBackdrop = rememberLayerBackdrop()
    val tabsCount = items.size
    val selectedIndex = items.indexOfFirst { it.key == selectedKey }.coerceIn(0, tabsCount - 1)
    val latestItems by rememberUpdatedState(items)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)

    Box(
        modifier = modifier
            .padding(bottom = navBottom)
            .padding(horizontal = 20.dp)
            .padding(bottom = 10.dp, top = 4.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterStart,
        ) {
            val tabWidthPx = with(density) {
                ((constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount).coerceAtLeast(1f)
            }

            val offsetAnimation = remember { Animatable(0f) }
            val panelOffset by remember(density, constraints.maxWidth) {
                derivedStateOf {
                    val maxW = constraints.maxWidth.coerceAtLeast(1)
                    val fraction = (offsetAnimation.value / maxW).fastCoerceIn(-1f, 1f)
                    with(density) {
                        4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                    }
                }
            }

            val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
            val animationScope = rememberCoroutineScope()
            var lastHapticIndex by remember { mutableIntStateOf(selectedIndex) }

            val dampedDragAnimation = remember(animationScope, tabsCount, tabWidthPx, isLtr) {
                DampedDragAnimation(
                    animationScope = animationScope,
                    initialValue = latestSelectedIndex.toFloat(),
                    valueRange = 0f..(tabsCount - 1).toFloat(),
                    visibilityThreshold = 0.001f,
                    initialScale = 1f,
                    pressedScale = 1.18f,
                    onDragStarted = {
                        lastHapticIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                        haptics.tick()
                    },
                    onDragStopped = {
                        val currentItems = latestItems
                        val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, currentItems.lastIndex)
                        val changed = latestSelectedIndex != targetIndex
                        animateToValue(targetIndex.toFloat())
                        if (changed) haptics.tick()
                        latestOnSelect(currentItems[targetIndex])
                        animationScope.launch {
                            offsetAnimation.animateTo(0f, spring(0.84f, 360f, 0.5f))
                        }
                    },
                    onDrag = { _, dragAmount ->
                        val next = (targetValue + dragAmount.x / tabWidthPx * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                        val hovered = next.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                        if (hovered != lastHapticIndex) {
                            lastHapticIndex = hovered
                            haptics.tick()
                        }
                        updateValue(next)
                        animationScope.launch {
                            offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                        }
                    },
                )
            }

            LaunchedEffect(selectedIndex) {
                if (!dampedDragAnimation.isUserDragging && abs(dampedDragAnimation.targetValue - selectedIndex) > 0.01f) {
                    dampedDragAnimation.animateToValue(selectedIndex.toFloat())
                }
            }

            val interactiveHighlight = remember(animationScope, tabWidthPx, isLtr) {
                InteractiveHighlight(
                    animationScope = animationScope,
                    position = { size, _ ->
                        Offset(
                            if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidthPx + panelOffset
                            else size.width - (dampedDragAnimation.value + 0.5f) * tabWidthPx + panelOffset,
                            size.height / 2f,
                        )
                    },
                )
            }

            val isInteracting by remember(dampedDragAnimation) {
                derivedStateOf {
                    dampedDragAnimation.isUserDragging ||
                        dampedDragAnimation.pressProgress > 0.001f ||
                        abs(dampedDragAnimation.velocity) > 0.05f
                }
            }

            val row1Effects = remember(hasPageBackdrop) {
                val block: BackdropEffectScope.() -> Unit = {
                    if (hasPageBackdrop) {
                        vibrancy()
                        blur(3.5f.dp.toPx())
                        lens(20f.dp.toPx(), 24f.dp.toPx(), depthEffect = true)
                    }
                }
                block
            }
            val row1Highlight = remember(isDark, highlightColor) {
                val h = Highlight(
                    width = 0.7.dp,
                    blurRadius = 0.35.dp,
                    alpha = if (isDark) 0.72f else 0.96f,
                    style = HighlightStyle.Default(
                        color = highlightColor,
                        angle = 45f,
                        falloff = 1.15f,
                    ),
                )
                val block: () -> Highlight = { h }
                block
            }
            val row1Shadow = remember(shadowColor) {
                val s = Shadow(
                    radius = 24.dp,
                    offset = DpOffset(0.dp, 8.dp),
                    color = shadowColor,
                )
                val block: () -> Shadow = { s }
                block
            }
            val row1LayerBlock = remember(dampedDragAnimation) {
                val block: GraphicsLayerScope.() -> Unit = {
                    val progress = dampedDragAnimation.pressProgress
                    val scale = lerp(1f, 1f + 12f.dp.toPx() / size.width.coerceAtLeast(1f), progress)
                    scaleX = scale
                    scaleY = scale
                }
                block
            }
            val row1OnDrawSurface = remember(containerColor) {
                val block: DrawScope.() -> Unit = { drawRect(containerColor) }
                block
            }
            val row1BackdropModifier = remember(
                pageBackdrop,
                row1Effects,
                row1Highlight,
                row1Shadow,
                row1LayerBlock,
                row1OnDrawSurface,
            ) {
                Modifier.drawBackdrop(
                    backdrop = pageBackdrop,
                    shape = DockCapsuleShape,
                    effects = row1Effects,
                    highlight = row1Highlight,
                    shadow = row1Shadow,
                    layerBlock = row1LayerBlock,
                    onDrawSurface = row1OnDrawSurface,
                )
            }

            Row(
                modifier = Modifier
                    .graphicsLayer { translationX = panelOffset }
                    .then(row1BackdropModifier)
                    .then(interactiveHighlight.modifier)
                    .height(62.dp)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    val tabTint by animateColorAsState(
                        targetValue = if (isSelected) accentColor else inactiveTint,
                        animationSpec = GlassMotion.ColorTween,
                        label = "dockTabTint",
                    )
                    DockTabCell(
                        item = item,
                        tint = tabTint,
                        bold = isSelected,
                        scale = { 1f },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                            ) {
                                if (latestSelectedIndex != index) haptics.tick()
                                dampedDragAnimation.animateToValue(index.toFloat())
                                latestOnSelect(item)
                            },
                    )
                }
            }

            val row2Effects = remember(hasPageBackdrop, dampedDragAnimation) {
                val block: BackdropEffectScope.() -> Unit = {
                    if (hasPageBackdrop) {
                        val progress = dampedDragAnimation.pressProgress
                        vibrancy()
                        blur(3.5f.dp.toPx())
                        lens(20f.dp.toPx() * progress, 22f.dp.toPx() * progress)
                    }
                }
                block
            }
            val row2Highlight = remember(dampedDragAnimation) {
                val block: () -> Highlight = {
                    val progress = dampedDragAnimation.pressProgress
                    Highlight.Default.copy(alpha = progress)
                }
                block
            }
            val row2BackdropModifier = remember(
                pageBackdrop,
                row2Effects,
                row2Highlight,
                row1OnDrawSurface,
            ) {
                Modifier.drawBackdrop(
                    backdrop = pageBackdrop,
                    shape = DockCapsuleShape,
                    effects = row2Effects,
                    highlight = row2Highlight,
                    onDrawSurface = row1OnDrawSurface,
                )
            }
            val indicatorLayerBlock = remember(dampedDragAnimation) {
                val block: GraphicsLayerScope.() -> Unit = {
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    val stretch = (abs(dampedDragAnimation.velocity) / 11f).fastCoerceIn(0f, 0.22f)
                    scaleX /= 1f - stretch
                    scaleY *= 1f - stretch * 0.34f
                }
                block
            }
            val combinedBackdrop = rememberCombinedBackdrop(pageBackdrop, tabsBackdrop)
            val indicatorEffects = remember(dampedDragAnimation) {
                val block: BackdropEffectScope.() -> Unit = {
                    val progress = dampedDragAnimation.pressProgress
                    lens(
                        refractionHeight = 10f.dp.toPx() * progress,
                        refractionAmount = 14f.dp.toPx() * progress,
                        chromaticAberration = true,
                    )
                }
                block
            }
            val indicatorHighlight = remember(dampedDragAnimation, isDark, highlightColor) {
                val restAlpha = if (isDark) 0.42f else 0.72f
                val style = HighlightStyle.Default(color = highlightColor, angle = 45f)
                val block: () -> Highlight = {
                    val progress = dampedDragAnimation.pressProgress
                    Highlight(
                        width = 0.65.dp,
                        blurRadius = 0.35.dp,
                        alpha = lerp(restAlpha, 1f, progress),
                        style = style,
                    )
                }
                block
            }
            val indicatorShadow = remember(dampedDragAnimation, shadowColor) {
                val block: () -> Shadow = {
                    val progress = dampedDragAnimation.pressProgress
                    Shadow(
                        radius = 14.dp,
                        offset = DpOffset(0.dp, 4.dp),
                        color = shadowColor,
                        alpha = lerp(0.30f, 1f, progress),
                    )
                }
                block
            }
            val indicatorInnerShadow = remember(dampedDragAnimation) {
                val block: () -> InnerShadow = {
                    val progress = dampedDragAnimation.pressProgress
                    InnerShadow(radius = 8f.dp * progress, alpha = progress * 0.85f)
                }
                block
            }
            val indicatorOnDrawSurface = remember(dampedDragAnimation, lensRestColor) {
                val block: DrawScope.() -> Unit = {
                    val progress = dampedDragAnimation.pressProgress
                    drawRect(lensRestColor, alpha = 1f - progress)
                    drawRect(Color.Black.copy(alpha = 0.03f * progress))
                }
                block
            }
            val indicatorBackdropModifier = remember(
                combinedBackdrop,
                indicatorEffects,
                indicatorHighlight,
                indicatorShadow,
                indicatorInnerShadow,
                indicatorLayerBlock,
                indicatorOnDrawSurface,
            ) {
                Modifier.drawBackdrop(
                    backdrop = combinedBackdrop,
                    shape = DockCapsuleShape,
                    effects = indicatorEffects,
                    highlight = indicatorHighlight,
                    shadow = indicatorShadow,
                    innerShadow = indicatorInnerShadow,
                    layerBlock = indicatorLayerBlock,
                    onDrawSurface = indicatorOnDrawSurface,
                )
            }
            val restHighlight = remember(isDark, highlightColor) {
                val h = Highlight(
                    width = 0.65.dp,
                    blurRadius = 0.35.dp,
                    alpha = if (isDark) 0.42f else 0.72f,
                    style = HighlightStyle.Default(color = highlightColor, angle = 45f),
                )
                val block: () -> Highlight = { h }
                block
            }
            val restShadow = remember(shadowColor) {
                val s = Shadow(
                    radius = 14.dp,
                    offset = DpOffset(0.dp, 4.dp),
                    color = shadowColor,
                    alpha = 0.30f,
                )
                val block: () -> Shadow = { s }
                block
            }
            val restOnDrawSurface = remember(lensRestColor) {
                val block: DrawScope.() -> Unit = { drawRect(lensRestColor) }
                block
            }
            val restBackdropModifier = remember(restHighlight, restShadow, restOnDrawSurface) {
                Modifier.drawBackdrop(
                    backdrop = NoopBackdrop,
                    shape = DockCapsuleShape,
                    effects = DockNoopEffects,
                    highlight = restHighlight,
                    shadow = restShadow,
                    onDrawSurface = restOnDrawSurface,
                )
            }

            if (isInteracting) {
                Row(
                    modifier = Modifier
                        .clearAndSetSemantics {}
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .graphicsLayer { translationX = panelOffset }
                        .then(row2BackdropModifier)
                        .then(interactiveHighlight.modifier)
                        .height(54.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { item ->
                        DockTabCell(
                            item = item,
                            tint = Color.White,
                            bold = true,
                            scale = { lerp(1f, 1.16f, dampedDragAnimation.pressProgress) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .graphicsLayer {
                        translationX =
                            if (isLtr) dampedDragAnimation.value * tabWidthPx + panelOffset
                            else size.width - (dampedDragAnimation.value + 1f) * tabWidthPx + panelOffset
                    }
                    .then(interactiveHighlight.gestureModifier)
                    .then(dampedDragAnimation.modifier)
                    .height(54.dp)
                    .fillMaxWidth(1f / tabsCount),
            ) {
                if (isInteracting) {
                    Box(modifier = Modifier.fillMaxSize().then(indicatorBackdropModifier))
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(indicatorLayerBlock)
                            .then(restBackdropModifier),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockTabCell(
    item: GlassNavItem,
    tint: Color,
    bold: Boolean,
    scale: () -> Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.graphicsLayer {
            val s = scale()
            scaleX = s
            scaleY = s
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        XianqiIcon(icon = item.icon, color = tint, size = 21.dp)
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}
