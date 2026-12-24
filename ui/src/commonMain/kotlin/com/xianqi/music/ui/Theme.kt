package com.xianqi.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.ThemeAccent
import com.xianqi.music.ui.glass.XianqiGlassTheme

internal val XianqiHeartRed = Color(0xffe24a5c)

@Composable
internal fun XianqiTheme(
    themeMode: ThemeMode,
    accent: ThemeAccent = ThemeAccent.EMERALD,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
        ThemeMode.System -> isSystemInDarkTheme()
    }
    XianqiGlassTheme(darkTheme = useDark, accent = accent, content = content)
}

@Composable
internal fun xianqiChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    containerColor = MaterialTheme.colorScheme.surface,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
internal fun xianqiSliderColors(
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) = SliderDefaults.colors(
    thumbColor = activeColor,
    activeTrackColor = activeColor,
    inactiveTrackColor = trackColor,
    disabledThumbColor = MaterialTheme.colorScheme.outline,
    disabledActiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
    disabledInactiveTrackColor = trackColor,
)

internal val XianqiCardShape = RoundedCornerShape(16.dp)
internal val XianqiSmallShape = RoundedCornerShape(12.dp)
internal val XianqiPillShape = RoundedCornerShape(50)

@Composable
internal fun XianqiEmblem(
    modifier: Modifier = Modifier,
    backgroundColor: Color = Color(0xFF10192A),
    waveColor: Color = Color(0xFFF8FAFC),
    cornerRadiusFraction: Float = 0.28f,
    accentColor: Color = Palette.Brand,
) {
    val isDark = Palette.IsDark
    val cornerPercent = (cornerRadiusFraction * 100f).toInt().coerceIn(0, 50)
    val tileShape = RoundedCornerShape(percent = cornerPercent)
    val shadowMod = if (!isDark) {
        Modifier.shadow(
            elevation = 3.dp,
            shape = tileShape,
            ambientColor = Color(0x380A1424),
            spotColor = Color(0x380A1424),
        )
    } else {
        Modifier
    }

    Canvas(modifier = modifier.then(shadowMod).clip(tileShape)) {
        val d = size.minDimension
        val ox = (size.width - d) * 0.5f
        val oy = (size.height - d) * 0.5f
        // Map the unified 18..90 (72x72) window from the 108x108 adaptive-icon grid.
        fun gx(v: Float) = ox + ((v - 18f) / 72f) * d
        fun gy(v: Float) = oy + ((v - 18f) / 72f) * d
        fun gr(v: Float) = (v / 72f) * d

        val radius = d * cornerRadiusFraction
        val topLeftTint = lerp(backgroundColor, Color(0xFF1E2E47), 0.75f)
        val midTint = lerp(backgroundColor, Color(0xFF10192A), 0.75f)
        val botRightTint = lerp(backgroundColor, Color(0xFF080D16), 0.85f)
        val labelLight = lerp(accentColor, Color.White, 0.36f)
        val labelDeep = lerp(accentColor, Color(0xFF0A1628), 0.38f)
        val glowColor = lerp(accentColor, Color(0xFF5EB0FF), 0.5f)
        val center = Offset(gx(54f), gy(54f))

        // Layer 1: Midnight obsidian-indigo glass backdrop + upper-left ambient bloom
        drawRoundRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to topLeftTint,
                    0.52f to midTint,
                    1f to botRightTint,
                ),
                start = Offset(ox, oy),
                end = Offset(ox + d, oy + d),
            ),
            topLeft = Offset(ox, oy),
            size = Size(d, d),
            cornerRadius = CornerRadius(radius, radius),
        )
        drawRoundRect(
            brush = Brush.radialGradient(
                colors = listOf(glowColor.copy(alpha = 0.30f), Color.Transparent),
                center = Offset(gx(34f), gy(30f)),
                radius = gr(38f),
            ),
            topLeft = Offset(ox, oy),
            size = Size(d, d),
            cornerRadius = CornerRadius(radius, radius),
        )

        // Layer 2: Sculpted dark satin vinyl platter + microgrooves + opposing sheen arcs
        drawCircle(
            color = Color(0x5502060E),
            radius = gr(26.5f),
            center = Offset(gx(54f), gy(56f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to Color(0xFF253247),
                    0.62f to Color(0xFF0D131E),
                    1f to Color(0xFF161F2E),
                ),
                center = Offset(gx(50f), gy(49f)),
                radius = gr(32f),
            ),
            radius = gr(26.5f),
            center = center,
        )
        drawCircle(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.White.copy(alpha = 0.25f),
                    0.5f to Color.White.copy(alpha = 0.06f),
                    1f to Color(0xFF60A5FA).copy(alpha = 0.10f),
                ),
                start = Offset(gx(34f), gy(34f)),
                end = Offset(gx(74f), gy(74f)),
            ),
            radius = gr(26.5f),
            center = center,
            style = Stroke(width = gr(0.95f).coerceAtLeast(0.75f)),
        )
        val grooveStroke = Stroke(width = gr(0.55f).coerceAtLeast(0.45f))
        for (grooveR in floatArrayOf(23.6f, 19.2f, 14.8f)) {
            drawCircle(
                color = Color.White.copy(alpha = 0.09f),
                radius = gr(grooveR),
                center = center,
                style = grooveStroke,
            )
        }
        val sheenOuter = Stroke(width = gr(1.75f).coerceAtLeast(1.1f), cap = StrokeCap.Round)
        val sheenInner = Stroke(width = gr(1.25f).coerceAtLeast(0.8f), cap = StrokeCap.Round)
        drawArc(
            color = Color(0x4DE0F2FE),
            startAngle = -132f,
            sweepAngle = 64f,
            useCenter = false,
            topLeft = Offset(center.x - gr(21.5f), center.y - gr(21.5f)),
            size = Size(gr(43f), gr(43f)),
            style = sheenOuter,
        )
        drawArc(
            color = Color(0x4DE0F2FE),
            startAngle = 48f,
            sweepAngle = 64f,
            useCenter = false,
            topLeft = Offset(center.x - gr(21.5f), center.y - gr(21.5f)),
            size = Size(gr(43f), gr(43f)),
            style = sheenOuter,
        )
        drawArc(
            color = Color(0x2BE0F2FE),
            startAngle = -132f,
            sweepAngle = 64f,
            useCenter = false,
            topLeft = Offset(center.x - gr(16.8f), center.y - gr(16.8f)),
            size = Size(gr(33.6f), gr(33.6f)),
            style = sheenInner,
        )
        drawArc(
            color = Color(0x2BE0F2FE),
            startAngle = 48f,
            sweepAngle = 64f,
            useCenter = false,
            topLeft = Offset(center.x - gr(16.8f), center.y - gr(16.8f)),
            size = Size(gr(33.6f), gr(33.6f)),
            style = sheenInner,
        )

        // Layer 3: Luminous liquid-glass center vinyl label + spindle hole
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.34f), Color.Transparent),
                center = center,
                radius = gr(14.5f),
            ),
            radius = gr(14.5f),
            center = center,
        )
        drawCircle(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to labelLight,
                    0.5f to accentColor,
                    1f to labelDeep,
                ),
                start = Offset(gx(45f), gy(45f)),
                end = Offset(gx(63f), gy(63f)),
            ),
            radius = gr(11.2f),
            center = center,
        )
        drawArc(
            color = Color.White.copy(alpha = 0.48f),
            startAngle = -155f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(center.x - gr(8.4f), center.y - gr(8.4f)),
            size = Size(gr(16.8f), gr(16.8f)),
            style = Stroke(width = gr(1.25f).coerceAtLeast(0.8f), cap = StrokeCap.Round),
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.32f),
            radius = gr(11.2f),
            center = center,
            style = Stroke(width = gr(0.75f).coerceAtLeast(0.55f)),
        )
        drawCircle(
            color = Color(0xFF0A101C),
            radius = gr(3.5f),
            center = center,
        )
        drawCircle(
            color = waveColor.copy(alpha = 0.60f),
            radius = gr(3.5f),
            center = center,
            style = Stroke(width = gr(0.7f).coerceAtLeast(0.55f)),
        )

        // Layer 4: Signature platinum floating tonearm / string
        val armShadowPath = Path().apply {
            moveTo(gx(74.8f), gy(35.6f))
            quadraticTo(gx(76.2f), gy(46.9f), gx(73.4f), gy(53.6f))
            lineTo(gx(67.2f), gy(62.4f))
        }
        drawPath(
            path = armShadowPath,
            color = Color(0x66050912),
            style = Stroke(width = gr(3.0f).coerceAtLeast(1.6f), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = Color(0x66050912),
            start = Offset(gx(67.6f), gy(61.8f)),
            end = Offset(gx(64.6f), gy(65.9f)),
            strokeWidth = gr(4.4f).coerceAtLeast(2.2f),
            cap = StrokeCap.Round,
        )
        val pivotCenter = Offset(gx(73.8f), gy(34.2f))
        drawCircle(
            color = Color(0xFF233046),
            radius = gr(4.4f),
            center = pivotCenter,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.34f),
            radius = gr(4.4f),
            center = pivotCenter,
            style = Stroke(width = gr(0.85f).coerceAtLeast(0.6f)),
        )
        val armPath = Path().apply {
            moveTo(gx(73.8f), gy(34.2f))
            quadraticTo(gx(75.2f), gy(45.5f), gx(72.4f), gy(52.2f))
            lineTo(gx(66.2f), gy(61.0f))
        }
        drawPath(
            path = armPath,
            brush = Brush.linearGradient(
                colors = listOf(waveColor, lerp(waveColor, Color(0xFFC8D8F0), 1f)),
                start = pivotCenter,
                end = Offset(gx(66.2f), gy(61.0f)),
            ),
            style = Stroke(width = gr(2.3f).coerceAtLeast(1.25f), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLine(
            color = Color(0xFFF1F5F9),
            start = Offset(gx(66.6f), gy(60.4f)),
            end = Offset(gx(63.6f), gy(64.5f)),
            strokeWidth = gr(3.9f).coerceAtLeast(2.0f),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = labelLight,
            radius = gr(1.05f).coerceAtLeast(0.7f),
            center = Offset(gx(63.6f), gy(64.5f)),
        )
        drawCircle(
            color = waveColor,
            radius = gr(2.0f).coerceAtLeast(1.0f),
            center = pivotCenter,
        )

        // Outer glass inner-rim highlight (keeps squircle crisp on both dark & light themes)
        val rimStroke = 0.85.dp.toPx()
        val rimInset = rimStroke * 0.5f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f),
                ),
                startY = oy,
                endY = oy + d,
            ),
            topLeft = Offset(ox + rimInset, oy + rimInset),
            size = Size(d - rimStroke, d - rimStroke),
            cornerRadius = CornerRadius((radius - rimInset).coerceAtLeast(0f), (radius - rimInset).coerceAtLeast(0f)),
            style = Stroke(width = rimStroke),
        )
    }
}

internal enum class XIcon {
    Home, Library, Playlist, Profile, Search, Plus, Folder,
    Play, Pause, SkipPrev, SkipNext,
    RepeatOff, RepeatAll, RepeatOne, Shuffle,
    HeartOutline, HeartFilled, QueueList, MoreVert,
    ChevronDown, ChevronRight, Expand, Timer,
    AddToPlaylist, PlayNext, Lyrics, Equalizer,
    Edit, Trash, ArrowUp, ArrowDown, Close,
    Check, CheckCircle, Sun, Moon, History, SwitchSource,
}

@Composable
internal fun XianqiIcon(
    icon: XIcon,
    color: Color = LocalContentColor.current,
    size: Dp = 22.dp,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val semModifier = if (contentDescription != null) {
        modifier.size(size).semantics { this.contentDescription = contentDescription }
    } else {
        modifier.size(size)
    }
    Canvas(modifier = semModifier) {
        val w = this.size.width
        val h = this.size.height
        val sw = (w * 0.085f).coerceAtLeast(1.6f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawXIcon(icon, w, h, sw, stroke, color)
    }
}

private fun DrawScope.drawXIcon(
    icon: XIcon,
    w: Float,
    h: Float,
    sw: Float,
    stroke: Stroke,
    color: Color,
) {
    when (icon) {
        XIcon.Home -> {
            val roof = Path().apply {
                moveTo(w * 0.16f, h * 0.48f)
                lineTo(w * 0.5f, h * 0.18f)
                lineTo(w * 0.84f, h * 0.48f)
            }
            val body = Path().apply {
                moveTo(w * 0.25f, h * 0.46f)
                lineTo(w * 0.25f, h * 0.82f)
                lineTo(w * 0.75f, h * 0.82f)
                lineTo(w * 0.75f, h * 0.46f)
            }
            drawPath(roof, color, style = stroke)
            drawPath(body, color, style = stroke)
            drawLine(color, Offset(w * 0.43f, h * 0.82f), Offset(w * 0.43f, h * 0.62f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.57f, h * 0.82f), Offset(w * 0.57f, h * 0.62f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.43f, h * 0.62f), Offset(w * 0.57f, h * 0.62f), sw, StrokeCap.Round)
        }
        XIcon.Library -> {
            drawCircle(color, radius = w * 0.11f, center = Offset(w * 0.30f, h * 0.72f), style = stroke)
            drawCircle(color, radius = w * 0.11f, center = Offset(w * 0.70f, h * 0.65f), style = stroke)
            drawLine(color, Offset(w * 0.41f, h * 0.72f), Offset(w * 0.41f, h * 0.26f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.81f, h * 0.65f), Offset(w * 0.81f, h * 0.19f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.41f, h * 0.26f), Offset(w * 0.81f, h * 0.19f), sw * 1.15f, StrokeCap.Round)
        }
        XIcon.Playlist -> {
            drawLine(color, Offset(w * 0.18f, h * 0.30f), Offset(w * 0.72f, h * 0.30f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.62f, h * 0.50f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.18f, h * 0.70f), Offset(w * 0.52f, h * 0.70f), sw, StrokeCap.Round)
            val tri = Path().apply {
                moveTo(w * 0.66f, h * 0.54f)
                lineTo(w * 0.86f, h * 0.66f)
                lineTo(w * 0.66f, h * 0.78f)
                close()
            }
            drawPath(tri, color)
        }
        XIcon.Profile -> {
            drawCircle(color, radius = w * 0.17f, center = Offset(w * 0.5f, h * 0.34f), style = stroke)
            val body = Path().apply {
                moveTo(w * 0.20f, h * 0.82f)
                cubicTo(w * 0.20f, h * 0.58f, w * 0.80f, h * 0.58f, w * 0.80f, h * 0.82f)
            }
            drawPath(body, color, style = stroke)
        }
        XIcon.Search -> {
            drawCircle(color, radius = w * 0.26f, center = Offset(w * 0.44f, h * 0.44f), style = stroke)
            drawLine(color, Offset(w * 0.64f, h * 0.64f), Offset(w * 0.84f, h * 0.84f), sw, StrokeCap.Round)
        }
        XIcon.Plus -> {
            drawLine(color, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.5f, h * 0.8f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.8f, h * 0.5f), sw, StrokeCap.Round)
        }
        XIcon.Folder -> {
            val path = Path().apply {
                moveTo(w * 0.15f, h * 0.30f)
                lineTo(w * 0.40f, h * 0.30f)
                lineTo(w * 0.49f, h * 0.40f)
                lineTo(w * 0.85f, h * 0.40f)
                lineTo(w * 0.85f, h * 0.78f)
                lineTo(w * 0.15f, h * 0.78f)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        XIcon.Play -> {
            val p = Path().apply {
                moveTo(w * 0.28f, h * 0.18f)
                lineTo(w * 0.82f, h * 0.50f)
                lineTo(w * 0.28f, h * 0.82f)
                close()
            }
            drawPath(p, color)
        }
        XIcon.Pause -> {
            val bw = w * 0.18f
            val r = CornerRadius(bw * 0.35f, bw * 0.35f)
            drawRoundRect(color, Offset(w * 0.25f, h * 0.20f), Size(bw, h * 0.60f), r)
            drawRoundRect(color, Offset(w * 0.57f, h * 0.20f), Size(bw, h * 0.60f), r)
        }
        XIcon.SkipPrev -> {
            drawRoundRect(color, Offset(w * 0.20f, h * 0.22f), Size(w * 0.10f, h * 0.56f), CornerRadius(w * 0.04f))
            val p = Path().apply {
                moveTo(w * 0.78f, h * 0.22f)
                lineTo(w * 0.34f, h * 0.50f)
                lineTo(w * 0.78f, h * 0.78f)
                close()
            }
            drawPath(p, color)
        }
        XIcon.SkipNext -> {
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.22f)
                lineTo(w * 0.66f, h * 0.50f)
                lineTo(w * 0.22f, h * 0.78f)
                close()
            }
            drawPath(p, color)
            drawRoundRect(color, Offset(w * 0.70f, h * 0.22f), Size(w * 0.10f, h * 0.56f), CornerRadius(w * 0.04f))
        }
        XIcon.RepeatOff, XIcon.RepeatAll, XIcon.RepeatOne -> {
            val top = Path().apply {
                moveTo(w * 0.18f, h * 0.44f)
                lineTo(w * 0.18f, h * 0.34f)
                lineTo(w * 0.76f, h * 0.34f)
                lineTo(w * 0.65f, h * 0.22f)
            }
            val bot = Path().apply {
                moveTo(w * 0.82f, h * 0.56f)
                lineTo(w * 0.82f, h * 0.66f)
                lineTo(w * 0.24f, h * 0.66f)
                lineTo(w * 0.35f, h * 0.78f)
            }
            val alpha = if (icon == XIcon.RepeatOff) 0.45f else 1f
            drawPath(top, color.copy(alpha = alpha), style = stroke)
            drawPath(bot, color.copy(alpha = alpha), style = stroke)
            if (icon == XIcon.RepeatOne) {
                drawLine(color, Offset(w * 0.50f, h * 0.40f), Offset(w * 0.50f, h * 0.60f), sw, StrokeCap.Round)
            }
        }
        XIcon.Shuffle -> {
            val p1 = Path().apply {
                moveTo(w * 0.16f, h * 0.30f)
                lineTo(w * 0.36f, h * 0.30f)
                lineTo(w * 0.66f, h * 0.70f)
                lineTo(w * 0.84f, h * 0.70f)
            }
            val p2 = Path().apply {
                moveTo(w * 0.16f, h * 0.70f)
                lineTo(w * 0.36f, h * 0.70f)
                lineTo(w * 0.66f, h * 0.30f)
                lineTo(w * 0.84f, h * 0.30f)
            }
            drawPath(p1, color, style = stroke)
            drawPath(p2, color, style = stroke)
            drawLine(color, Offset(w * 0.75f, h * 0.22f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.75f, h * 0.78f), Offset(w * 0.84f, h * 0.70f), sw, StrokeCap.Round)
        }
        XIcon.HeartOutline, XIcon.HeartFilled -> {
            val heart = Path().apply {
                moveTo(w * 0.50f, h * 0.82f)
                cubicTo(w * 0.15f, h * 0.58f, w * 0.10f, h * 0.22f, w * 0.34f, h * 0.22f)
                cubicTo(w * 0.44f, h * 0.22f, w * 0.49f, h * 0.30f, w * 0.50f, h * 0.35f)
                cubicTo(w * 0.51f, h * 0.30f, w * 0.56f, h * 0.22f, w * 0.66f, h * 0.22f)
                cubicTo(w * 0.90f, h * 0.22f, w * 0.85f, h * 0.58f, w * 0.50f, h * 0.82f)
                close()
            }
            if (icon == XIcon.HeartFilled) {
                drawPath(heart, color)
            } else {
                drawPath(heart, color, style = stroke)
            }
        }
        XIcon.QueueList -> {
            drawLine(color, Offset(w * 0.18f, h * 0.28f), Offset(w * 0.82f, h * 0.28f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.18f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.18f, h * 0.72f), Offset(w * 0.64f, h * 0.72f), sw, StrokeCap.Round)
        }
        XIcon.MoreVert -> {
            val r = w * 0.068f
            drawCircle(color, r, Offset(w * 0.5f, h * 0.24f))
            drawCircle(color, r, Offset(w * 0.5f, h * 0.50f))
            drawCircle(color, r, Offset(w * 0.5f, h * 0.76f))
        }
        XIcon.ChevronDown -> {
            val p = Path().apply {
                moveTo(w * 0.20f, h * 0.36f)
                lineTo(w * 0.50f, h * 0.66f)
                lineTo(w * 0.80f, h * 0.36f)
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.ChevronRight -> {
            val p = Path().apply {
                moveTo(w * 0.36f, h * 0.22f)
                lineTo(w * 0.66f, h * 0.50f)
                lineTo(w * 0.36f, h * 0.78f)
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.Expand -> {
            val p1 = Path().apply {
                moveTo(w * 0.22f, h * 0.44f); lineTo(w * 0.22f, h * 0.22f); lineTo(w * 0.44f, h * 0.22f)
            }
            val p2 = Path().apply {
                moveTo(w * 0.56f, h * 0.78f); lineTo(w * 0.78f, h * 0.78f); lineTo(w * 0.78f, h * 0.56f)
            }
            drawPath(p1, color, style = stroke)
            drawPath(p2, color, style = stroke)
        }
        XIcon.Timer -> {
            drawCircle(color, radius = w * 0.30f, center = Offset(w * 0.50f, h * 0.55f), style = stroke)
            drawLine(color, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.50f, h * 0.55f), Offset(w * 0.50f, h * 0.39f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.50f, h * 0.55f), Offset(w * 0.64f, h * 0.55f), sw, StrokeCap.Round)
        }
        XIcon.AddToPlaylist -> {
            drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.70f, h * 0.30f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.16f, h * 0.52f), Offset(w * 0.60f, h * 0.52f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.16f, h * 0.74f), Offset(w * 0.46f, h * 0.74f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.74f, h * 0.56f), Offset(w * 0.74f, h * 0.84f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.60f, h * 0.70f), Offset(w * 0.88f, h * 0.70f), sw, StrokeCap.Round)
        }
        XIcon.PlayNext -> {
            val tri = Path().apply {
                moveTo(w * 0.18f, h * 0.24f)
                lineTo(w * 0.56f, h * 0.50f)
                lineTo(w * 0.18f, h * 0.76f)
                close()
            }
            drawPath(tri, color)
            drawLine(color, Offset(w * 0.66f, h * 0.34f), Offset(w * 0.86f, h * 0.34f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.66f, h * 0.54f), Offset(w * 0.86f, h * 0.54f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.66f, h * 0.74f), Offset(w * 0.86f, h * 0.74f), sw, StrokeCap.Round)
        }
        XIcon.Lyrics -> {
            drawRoundRect(color, Offset(w * 0.18f, h * 0.16f), Size(w * 0.64f, h * 0.68f), CornerRadius(w * 0.10f), style = stroke)
            drawLine(color, Offset(w * 0.32f, h * 0.36f), Offset(w * 0.68f, h * 0.36f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.32f, h * 0.52f), Offset(w * 0.68f, h * 0.52f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.32f, h * 0.68f), Offset(w * 0.54f, h * 0.68f), sw, StrokeCap.Round)
        }
        XIcon.Equalizer -> {
            drawLine(color, Offset(w * 0.24f, h * 0.20f), Offset(w * 0.24f, h * 0.80f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.50f, h * 0.20f), Offset(w * 0.50f, h * 0.80f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.76f, h * 0.20f), Offset(w * 0.76f, h * 0.80f), sw, StrokeCap.Round)
            drawCircle(color, w * 0.085f, Offset(w * 0.24f, h * 0.38f))
            drawCircle(color, w * 0.085f, Offset(w * 0.50f, h * 0.64f))
            drawCircle(color, w * 0.085f, Offset(w * 0.76f, h * 0.44f))
        }
        XIcon.Edit -> {
            val p = Path().apply {
                moveTo(w * 0.20f, h * 0.80f)
                lineTo(w * 0.26f, h * 0.60f)
                lineTo(w * 0.66f, h * 0.20f)
                lineTo(w * 0.80f, h * 0.34f)
                lineTo(w * 0.40f, h * 0.74f)
                close()
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.Trash -> {
            drawLine(color, Offset(w * 0.20f, h * 0.28f), Offset(w * 0.80f, h * 0.28f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.38f, h * 0.20f), Offset(w * 0.62f, h * 0.20f), sw, StrokeCap.Round)
            val box = Path().apply {
                moveTo(w * 0.28f, h * 0.28f)
                lineTo(w * 0.32f, h * 0.82f)
                lineTo(w * 0.68f, h * 0.82f)
                lineTo(w * 0.72f, h * 0.28f)
            }
            drawPath(box, color, style = stroke)
        }
        XIcon.ArrowUp -> {
            drawLine(color, Offset(w * 0.50f, h * 0.78f), Offset(w * 0.50f, h * 0.24f), sw, StrokeCap.Round)
            val p = Path().apply {
                moveTo(w * 0.28f, h * 0.46f); lineTo(w * 0.50f, h * 0.24f); lineTo(w * 0.72f, h * 0.46f)
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.ArrowDown -> {
            drawLine(color, Offset(w * 0.50f, h * 0.22f), Offset(w * 0.50f, h * 0.76f), sw, StrokeCap.Round)
            val p = Path().apply {
                moveTo(w * 0.28f, h * 0.54f); lineTo(w * 0.50f, h * 0.76f); lineTo(w * 0.72f, h * 0.54f)
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.Close -> {
            drawLine(color, Offset(w * 0.25f, h * 0.25f), Offset(w * 0.75f, h * 0.75f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.75f, h * 0.25f), Offset(w * 0.25f, h * 0.75f), sw, StrokeCap.Round)
        }
        XIcon.Check -> {
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.52f); lineTo(w * 0.42f, h * 0.72f); lineTo(w * 0.80f, h * 0.30f)
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.CheckCircle -> {
            drawCircle(color, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            val p = Path().apply {
                moveTo(w * 0.34f, h * 0.52f); lineTo(w * 0.46f, h * 0.64f); lineTo(w * 0.68f, h * 0.38f)
            }
            drawPath(p, color, style = stroke)
        }
        XIcon.Sun -> {
            drawCircle(color, radius = w * 0.19f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
            listOf(
                0.5f to 0.14f to (0.5f to 0.24f),
                0.5f to 0.76f to (0.5f to 0.86f),
                0.14f to 0.5f to (0.24f to 0.5f),
                0.76f to 0.5f to (0.86f to 0.5f),
                0.24f to 0.24f to (0.31f to 0.31f),
                0.69f to 0.69f to (0.76f to 0.76f),
                0.24f to 0.76f to (0.31f to 0.69f),
                0.69f to 0.31f to (0.76f to 0.24f),
            ).forEach { (s, e) ->
                drawLine(color, Offset(w * s.first, h * s.second), Offset(w * e.first, h * e.second), sw, StrokeCap.Round)
            }
        }
        XIcon.Moon -> {
            val moon = Path().apply {
                moveTo(w * 0.62f, h * 0.20f)
                cubicTo(w * 0.28f, h * 0.22f, w * 0.18f, h * 0.62f, w * 0.48f, h * 0.80f)
                cubicTo(w * 0.66f, h * 0.86f, w * 0.80f, h * 0.76f, w * 0.84f, h * 0.62f)
                cubicTo(w * 0.56f, h * 0.68f, w * 0.42f, h * 0.42f, w * 0.62f, h * 0.20f)
                close()
            }
            drawPath(moon, color, style = stroke)
        }
        XIcon.History -> {
            drawCircle(color, radius = w * 0.32f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
            drawLine(color, Offset(w * 0.50f, h * 0.32f), Offset(w * 0.50f, h * 0.52f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.50f, h * 0.52f), Offset(w * 0.65f, h * 0.60f), sw, StrokeCap.Round)
        }
        XIcon.SwitchSource -> {
            drawLine(color, Offset(w * 0.22f, h * 0.36f), Offset(w * 0.78f, h * 0.36f), sw, StrokeCap.Round)
            val rightHead = Path().apply {
                moveTo(w * 0.62f, h * 0.22f)
                lineTo(w * 0.78f, h * 0.36f)
                lineTo(w * 0.62f, h * 0.50f)
            }
            drawPath(rightHead, color, style = stroke)
            drawLine(color, Offset(w * 0.78f, h * 0.64f), Offset(w * 0.22f, h * 0.64f), sw, StrokeCap.Round)
            val leftHead = Path().apply {
                moveTo(w * 0.38f, h * 0.50f)
                lineTo(w * 0.22f, h * 0.64f)
                lineTo(w * 0.38f, h * 0.78f)
            }
            drawPath(leftHead, color, style = stroke)
        }
    }
}

@Composable
internal fun PlayingEqualizerBars(
    isPlaying: Boolean,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier.size(18.dp),
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val b1 by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b1",
    )
    val b2 by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 0.32f,
        animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b2",
    )
    val b3 by transition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(370, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "b3",
    )
    Canvas(modifier = modifier) {
        val heights = if (isPlaying) listOf(b1, b2, b3) else listOf(0.36f, 0.62f, 0.42f)
        val barWidth = size.width * 0.19f
        val spacing = (size.width - barWidth * 3f) / 2f
        heights.forEachIndexed { i, fraction ->
            val bh = size.height * fraction
            val x = i * (barWidth + spacing)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - bh),
                size = Size(barWidth, bh),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}
