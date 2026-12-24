package com.xianqi.music.ui.glass

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** 全局流体动效与触感标准（与灯影统一参数，融合 Mose 克制键帽曲线）。 */
object GlassMotion {
    val FluidEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val ExitEase = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)
    val MoseSnapEase = CubicBezierEasing(0.20f, 0.78f, 0.26f, 1.0f)
    val MoseSlideEase = CubicBezierEasing(0.18f, 0.84f, 0.22f, 1.0f)
    val MoseOvershootEase = CubicBezierEasing(0.18f, 1.37f, 0.31f, 1.0f)
    val HeartPopSpring = spring<Float>(dampingRatio = 0.48f, stiffness = 560f)
    val TactileSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 540f)
    val SnappySpring = spring<Float>(dampingRatio = 0.86f, stiffness = 440f)
    val BloomSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
    val ColorTween = tween<Color>(durationMillis = 220, easing = FastOutSlowInEasing)
}

fun HapticFeedback.tick() {
    runCatching { performHapticFeedback(HapticFeedbackType.TextHandleMove) }
}

fun HapticFeedback.confirm() {
    runCatching { performHapticFeedback(HapticFeedbackType.LongPress) }
}

fun Modifier.tactileClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    pressedAlpha: Float = 0.92f,
    haptic: Boolean = false,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val isPressed = enabled && pressed
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = GlassMotion.TactileSpring,
        label = "tactileScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) 75 else 150,
            easing = GlassMotion.MoseSnapEase,
        ),
        label = "tactileAlpha",
    )
    val haptics = LocalHapticFeedback.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
            val pressProgress = if (pressedScale < 1f) {
                ((1f - scale) / (1f - pressedScale)).coerceIn(0f, 1f)
            } else {
                0f
            }
            translationY = pressProgress * 0.6.dp.toPx()
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            role = role,
            onClick = {
                if (haptic) haptics.tick()
                onClick()
            },
        )
}
