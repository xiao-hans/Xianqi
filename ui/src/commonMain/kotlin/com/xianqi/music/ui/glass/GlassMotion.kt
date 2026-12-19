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

/** 全局流体动效与触感标准（与灯影统一参数）。 */
object GlassMotion {
    val FluidEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val ExitEase = CubicBezierEasing(0.32f, 0f, 0.67f, 0f)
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
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = GlassMotion.TactileSpring,
        label = "tactileScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedAlpha else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "tactileAlpha",
    )
    val haptics = LocalHapticFeedback.current
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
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
