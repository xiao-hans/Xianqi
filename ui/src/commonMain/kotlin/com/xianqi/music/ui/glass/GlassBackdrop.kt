package com.xianqi.music.ui.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

val NoopBackdrop: Backdrop = emptyBackdrop()
val LocalBackdrop = compositionLocalOf<Backdrop> { NoopBackdrop }
val LocalGlassInSampledContent = compositionLocalOf { false }

private data class AtmosphereBrushes(
    val base: Color,
    val topLeft: Brush,
    val topRight: Brush,
    val bottom: Brush,
)

private fun buildAtmosphereBrushes(
    w: Float,
    h: Float,
    isDark: Boolean,
    accent: Color,
): AtmosphereBrushes {
    val maxDim = maxOf(w, h, 1f)
    return if (isDark) {
        AtmosphereBrushes(
            base = Color(0xFF090A0E),
            topLeft = Brush.radialGradient(
                colors = listOf(Color(0xFF1A2236).copy(alpha = 0.44f), Color.Transparent),
                center = Offset(w * 0.12f, h * 0.04f),
                radius = maxDim * 0.85f,
            ),
            topRight = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.13f), Color.Transparent),
                center = Offset(w * 0.92f, h * 0.08f),
                radius = maxDim * 0.72f,
            ),
            bottom = Brush.radialGradient(
                colors = listOf(Color(0xFF151926).copy(alpha = 0.42f), Color.Transparent),
                center = Offset(w * 0.50f, h * 1.02f),
                radius = maxDim * 0.75f,
            ),
        )
    } else {
        AtmosphereBrushes(
            base = Color(0xFFF5F4F0),
            topLeft = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF).copy(alpha = 0.85f), Color.Transparent),
                center = Offset(w * 0.10f, h * 0.02f),
                radius = maxDim * 0.80f,
            ),
            topRight = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.09f), Color.Transparent),
                center = Offset(w * 0.94f, h * 0.06f),
                radius = maxDim * 0.78f,
            ),
            bottom = Brush.radialGradient(
                colors = listOf(Color(0xFFDDE3EE).copy(alpha = 0.26f), Color.Transparent),
                center = Offset(w * 0.50f, h * 1.00f),
                radius = maxDim * 0.75f,
            ),
        )
    }
}

internal fun DrawScope.drawPageAtmosphere(isDark: Boolean, accent: Color) {
    val b = buildAtmosphereBrushes(size.width, size.height, isDark, accent)
    drawRect(b.base)
    drawRect(b.topLeft)
    drawRect(b.topRight)
    drawRect(b.bottom)
}

private fun Modifier.cachedPageAtmosphere(isDark: Boolean, accent: Color): Modifier =
    drawWithCache {
        val b = buildAtmosphereBrushes(size.width, size.height, isDark, accent)
        onDrawBehind {
            drawRect(b.base)
            drawRect(b.topLeft)
            drawRect(b.topRight)
            drawRect(b.bottom)
        }
    }

/**
 * 液态玻璃页面骨架容器：底层内容经 `layerBackdrop` 录制，`overlay` 中的悬浮导航栏、
 * 播放舱和弹窗实时折射背后滚动内容。
 */
@Composable
fun GlassPage(
    modifier: Modifier = Modifier,
    backdropColor: Color = Palette.AppBg,
    overlay: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
    captureBackdrop: Boolean = true,
) {
    val isDark = Palette.IsDark
    val accent = Palette.Brand
    val pageBackdrop = rememberLayerBackdrop()

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (captureBackdrop) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                .cachedPageAtmosphere(isDark, accent),
        ) {
            CompositionLocalProvider(LocalGlassInSampledContent provides true) {
                content()
            }
        }
        CompositionLocalProvider(
            LocalBackdrop provides if (captureBackdrop) pageBackdrop else NoopBackdrop,
            LocalGlassInSampledContent provides false,
        ) {
            overlay()
        }
    }
}

@Composable
fun BoxScope.ScrollEdgeScrim(
    top: Boolean,
    height: Dp = if (top) 56.dp else 96.dp,
    modifier: Modifier = Modifier,
) {
    val bg = Palette.AppBg
    Box(
        modifier = modifier
            .align(if (top) Alignment.TopCenter else Alignment.BottomCenter)
            .fillMaxWidth()
            .height(height)
            .drawWithCache {
                val brush = Brush.verticalGradient(
                    if (top) {
                        listOf(bg.copy(alpha = 0.72f), bg.copy(alpha = 0.28f), Color.Transparent)
                    } else {
                        listOf(Color.Transparent, bg.copy(alpha = 0.30f), bg.copy(alpha = 0.78f))
                    },
                )
                onDrawBehind { drawRect(brush) }
            },
    )
}
