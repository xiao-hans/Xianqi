package com.xianqi.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.library.Library
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.ui.glass.GlassMotion
import kotlin.math.abs

/** Precomputed uneven concentric LP microgroove radii (fraction of minDimension). */
private val VinylGrooveRadii = floatArrayOf(
    0.268f, 0.276f, 0.285f, 0.293f, 0.303f, 0.312f,
    0.339f, 0.347f, 0.354f, 0.363f, 0.371f, 0.378f, 0.384f,
    0.406f, 0.413f, 0.420f, 0.428f, 0.435f, 0.443f, 0.450f,
)

/** Subtle groove brightness variance so spinning feels tactile without harsh banding. */
private val VinylGrooveAlphas = floatArrayOf(
    0.048f, 0.068f, 0.040f, 0.075f, 0.052f, 0.062f,
    0.044f, 0.072f, 0.036f, 0.064f, 0.078f, 0.046f, 0.058f,
    0.050f, 0.074f, 0.042f, 0.066f, 0.048f, 0.076f, 0.056f,
)
private val VinylGrooveColors = Array(VinylGrooveAlphas.size) { Color.White.copy(alpha = VinylGrooveAlphas[it]) }
private val VinylGrooveGapColor = Color(0xff060708).copy(alpha = 0.68f)
private val VinylGrooveBevelColor = Color.White.copy(alpha = 0.045f)

private val ArtworkBarX = floatArrayOf(0.22f, 0.36f, 0.50f, 0.64f, 0.78f)
private val ArtworkBarHeights = floatArrayOf(0.44f, 0.60f, 0.34f, 0.60f, 0.44f)

private val ZeroCornerShape = RoundedCornerShape(0.dp)
private val CornerShape9 = RoundedCornerShape(9.dp)
private val CornerShape10 = RoundedCornerShape(10.dp)
private val CornerShape12 = RoundedCornerShape(12.dp)
private val CornerShape14 = RoundedCornerShape(14.dp)
private val CornerShape21 = RoundedCornerShape(21.dp)
private val CornerShape22 = RoundedCornerShape(22.dp)
private val CornerShapeRound = RoundedCornerShape(999.dp)

@Composable
private fun cachedRoundedShape(cornerRadius: Dp): RoundedCornerShape = when (cornerRadius) {
    0.dp -> ZeroCornerShape
    9.dp -> CornerShape9
    10.dp -> CornerShape10
    12.dp -> CornerShape12
    14.dp -> CornerShape14
    21.dp -> CornerShape21
    22.dp -> CornerShape22
    999.dp -> CornerShapeRound
    else -> remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
}

/** Two darker track-gap bands dividing the LP into three visual song bands. */
private val VinylTrackGapRadii = floatArrayOf(0.326f, 0.394f)

internal data class CoverStyle(
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val accent: Color,
)

private val CoverPalettes = listOf(
    CoverStyle(Color(0xff0f5b4d), Color(0xff1e8f76), Color(0xff4de0bc), Color(0xffd7fff3)), // 松烟青
    CoverStyle(Color(0xff1c3558), Color(0xff315e91), Color(0xff6aa8f2), Color(0xffe1eeff)), // 远山海蓝
    CoverStyle(Color(0xff7e4621), Color(0xffc27236), Color(0xfff5b164), Color(0xffffecd4)), // 琥珀金
    CoverStyle(Color(0xff6e2537), Color(0xffb5435b), Color(0xfff08498), Color(0xffffe3e8)), // 赤陶绯
    CoverStyle(Color(0xff2c335c), Color(0xff4e5996), Color(0xff8e99e8), Color(0xffe7e9ff)), // 暮光靛
    CoverStyle(Color(0xff33423c), Color(0xff526e62), Color(0xff8cc2ab), Color(0xffe5f5ed)), // 苔雾绿
)

internal fun coverStyleFor(seed: Long, title: String = ""): CoverStyle {
    val hash = abs(seed * 31L + title.hashCode().toLong())
    return CoverPalettes[(hash % CoverPalettes.size).toInt()]
}

internal fun displayTitle(track: Track): String {
    val t = track.title.trim()
    if (t.isBlank()) return "未知曲目"
    val exts = listOf(".mp3", ".m4a", ".flac", ".wav", ".ogg", ".aac", ".opus")
    val lower = t.lowercase()
    val matched = exts.firstOrNull { lower.endsWith(it) && t.length > it.length }
    return if (matched != null && t.equals(track.filename, ignoreCase = true)) {
        t.dropLast(matched.length)
    } else {
        t
    }
}

@Composable
internal fun TrackArtwork(
    trackId: Long,
    title: String,
    bitmap: ImageBitmap? = null,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    showMonogram: Boolean = true,
) {
    val style = coverStyleFor(trackId, title)
    val shape = cachedRoundedShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val bgBrush = Brush.linearGradient(listOf(style.primary, style.secondary))
                onDrawBehind {
                    drawRect(brush = bgBrush)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Spacer(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val glowBrush = Brush.radialGradient(
                            colors = listOf(style.glow.copy(alpha = 0.42f), Color.Transparent),
                            center = Offset(w * 0.25f, h * 0.20f),
                            radius = w.coerceAtLeast(h) * 0.85f,
                        )
                        val ringColor = Color.White.copy(alpha = 0.10f)
                        val ringRadius = w.coerceAtMost(h) * 0.56f
                        val ringCenter = Offset(w * 0.86f, h * 0.88f)
                        val ringStroke = Stroke(width = (w * 0.04f).coerceAtLeast(1.2f))
                        val barStroke = (w.coerceAtMost(h) * 0.075f).coerceAtLeast(2f)
                        val barColor = style.accent.copy(alpha = 0.85f)
                        onDrawBehind {
                            drawCircle(brush = glowBrush)
                            drawCircle(
                                color = ringColor,
                                radius = ringRadius,
                                center = ringCenter,
                                style = ringStroke,
                            )
                            if (!showMonogram) {
                                for (i in ArtworkBarX.indices) {
                                    val x = w * ArtworkBarX[i]
                                    val halfH = h * (ArtworkBarHeights[i] * 0.5f)
                                    drawLine(
                                        color = barColor,
                                        start = Offset(x, h * 0.5f - halfH),
                                        end = Offset(x, h * 0.5f + halfH),
                                        strokeWidth = barStroke,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    },
            )
            if (showMonogram) {
                val letter = remember(title) {
                    title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
                }
                Text(
                    letter,
                    color = style.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                )
            }
        }
    }
}

@Composable
internal fun PlaylistCoverArt(
    playlist: Playlist,
    library: Library,
    coverBitmap: (Long) -> ImageBitmap?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    showPlayBadge: Boolean = false,
) {
    val distinctTracks = remember(playlist.items, library) {
        playlist.items.mapNotNull { library.track(it.trackId) }.distinctBy { it.id }
    }
    Box(
        modifier = modifier.clip(cachedRoundedShape(cornerRadius)),
    ) {
        if (distinctTracks.size >= 4) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    TrackArtwork(distinctTracks[0].id, displayTitle(distinctTracks[0]), coverBitmap(distinctTracks[0].id), Modifier.weight(1f).fillMaxHeight(), cornerRadius = 0.dp)
                    TrackArtwork(distinctTracks[1].id, displayTitle(distinctTracks[1]), coverBitmap(distinctTracks[1].id), Modifier.weight(1f).fillMaxHeight(), cornerRadius = 0.dp)
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    TrackArtwork(distinctTracks[2].id, displayTitle(distinctTracks[2]), coverBitmap(distinctTracks[2].id), Modifier.weight(1f).fillMaxHeight(), cornerRadius = 0.dp)
                    TrackArtwork(distinctTracks[3].id, displayTitle(distinctTracks[3]), coverBitmap(distinctTracks[3].id), Modifier.weight(1f).fillMaxHeight(), cornerRadius = 0.dp)
                }
            }
        } else {
            val lead = distinctTracks.firstOrNull()
            TrackArtwork(
                trackId = lead?.id ?: playlist.id,
                title = lead?.let(::displayTitle) ?: playlist.name,
                bitmap = lead?.let { coverBitmap(it.id) },
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
                showMonogram = lead != null,
            )
        }
        if (showPlayBadge && playlist.items.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                XianqiIcon(XIcon.Play, color = Color.White, size = 14.dp)
            }
        }
    }
}

/** Halo-inspired rotating vinyl record with precomputed microgrooves, dual sheen, fixed spindle, and tonearm. */
@Composable
internal fun RotatingVinylDisc(
    trackId: Long,
    title: String,
    bitmap: ImageBitmap?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                val target = angle.value + 360f
                angle.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 18_000, easing = LinearEasing),
                )
                angle.snapTo(angle.value % 360f)
            }
        }
    }
    val tonearmAngle = animateFloatAsState(
        targetValue = if (isPlaying) 14f else -8f,
        animationSpec = tween(durationMillis = 420, easing = GlassMotion.MoseSnapEase),
        label = "tonearm",
    )
    val style = coverStyleFor(trackId, title)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Stationary outer ambient ring + base black vinyl record
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val d = size.minDimension
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val discRadius = d * 0.462f
                    val outerRingBrush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.14f),
                            Color.White.copy(alpha = 0.03f),
                        ),
                        center = center,
                        radius = d * 0.495f,
                    )
                    val vinylBaseBrush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color(0xff0b0d0d),
                            0.55f to Color(0xff141819),
                            0.74f to Color(0xff1d2224),
                            0.92f to Color(0xff121516),
                            1.0f to Color(0xff0a0c0d),
                        ),
                        center = center,
                        radius = discRadius,
                    )
                    onDrawBehind {
                        drawCircle(brush = outerRingBrush, radius = d * 0.492f, center = center)
                        drawCircle(brush = vinylBaseBrush, radius = discRadius, center = center)
                    }
                },
        )

        // Rotating record body: subtle grain + 20 uneven grooves + 2 track-gap bands (pure GPU layer rotation)
        Spacer(
            Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = angle.value }
                .drawWithCache {
                    val d = size.minDimension
                    val center = Offset(size.width / 2f, size.height / 2f)
                    // Inner micro-texture rotates subtly with the pressed record.
                    val innerSpinBrush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.14f to Color.White.copy(alpha = 0.032f),
                            0.28f to Color.Transparent,
                            0.47f to Color.Black.copy(alpha = 0.06f),
                            0.62f to Color.White.copy(alpha = 0.026f),
                            0.79f to Color.Transparent,
                            0.92f to Color.Black.copy(alpha = 0.05f),
                            1.00f to Color.Transparent,
                        ),
                        center = center,
                    )
                    val sheenTopLeft = Offset(center.x - d * 0.456f, center.y - d * 0.456f)
                    val sheenSize = Size(d * 0.912f, d * 0.912f)
                    val grooveStroke = Stroke(width = (d * 0.0028f).coerceAtLeast(0.85f))
                    val gapWidth = (d * 0.010f).coerceAtLeast(2.2f)
                    val gapStroke = Stroke(width = gapWidth)
                    val gapBevelStroke = Stroke(width = (d * 0.0025f).coerceAtLeast(0.75f))
                    onDrawBehind {
                        drawArc(
                            brush = innerSpinBrush,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = true,
                            topLeft = sheenTopLeft,
                            size = sheenSize,
                        )
                        for (i in VinylTrackGapRadii.indices) {
                            val r = d * VinylTrackGapRadii[i]
                            drawCircle(
                                color = VinylGrooveGapColor,
                                radius = r,
                                center = center,
                                style = gapStroke,
                            )
                            drawCircle(
                                color = VinylGrooveBevelColor,
                                radius = r + gapWidth * 0.46f,
                                center = center,
                                style = gapBevelStroke,
                            )
                        }
                        for (i in VinylGrooveRadii.indices) {
                            drawCircle(
                                color = VinylGrooveColors[i],
                                radius = d * VinylGrooveRadii[i],
                                center = center,
                                style = grooveStroke,
                            )
                        }
                    }
                },
        )

        // Fixed bidirectional light sheen + outer lip bevel + run-out collar (does NOT spin)
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val d = size.minDimension
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val discRadius = d * 0.462f
                    // Outer bidirectional conical sheen stays locked to the fixed light source.
                    val fixedSheenBrush = Brush.sweepGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.08f to Color.White.copy(alpha = 0.04f),
                            0.16f to Color.White.copy(alpha = 0.145f),
                            0.24f to Color.White.copy(alpha = 0.035f),
                            0.38f to Color.Transparent,
                            0.56f to Color.White.copy(alpha = 0.025f),
                            0.66f to Color.White.copy(alpha = 0.115f),
                            0.74f to Color.White.copy(alpha = 0.03f),
                            0.88f to Color.Transparent,
                            1.00f to Color.Transparent,
                        ),
                        center = center,
                    )
                    val rimTopHighlight = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.06f),
                            Color.Black.copy(alpha = 0.32f),
                        ),
                        start = Offset(center.x - discRadius, center.y - discRadius),
                        end = Offset(center.x + discRadius, center.y + discRadius),
                    )
                    val sheenTopLeft = Offset(center.x - d * 0.456f, center.y - d * 0.456f)
                    val sheenSize = Size(d * 0.912f, d * 0.912f)
                    val lipStroke = Stroke(width = (d * 0.006f).coerceAtLeast(1.2f))
                    val labelOuterRadius = d * 0.258f
                    val labelOuterStroke = Stroke(width = (d * 0.011f).coerceAtLeast(2f))
                    val labelOuterColor = Color.Black.copy(alpha = 0.62f)
                    val labelCollarRadius = d * 0.253f
                    val labelCollarStroke = Stroke(width = (d * 0.0035f).coerceAtLeast(1f))
                    val labelCollarColor = Color(0xfff5f1e8).copy(alpha = 0.24f)
                    onDrawBehind {
                        rotate(degrees = -34f, pivot = center) {
                            drawArc(
                                brush = fixedSheenBrush,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = true,
                                topLeft = sheenTopLeft,
                                size = sheenSize,
                            )
                        }
                        drawCircle(
                            brush = rimTopHighlight,
                            radius = discRadius,
                            center = center,
                            style = lipStroke,
                        )
                        drawCircle(
                            color = labelOuterColor,
                            radius = labelOuterRadius,
                            center = center,
                            style = labelOuterStroke,
                        )
                        drawCircle(
                            color = labelCollarColor,
                            radius = labelCollarRadius,
                            center = center,
                            style = labelCollarStroke,
                        )
                    }
                },
        )

        // Rotating center paper label & album art
        Box(
            Modifier
                .fillMaxSize(0.50f)
                .graphicsLayer { rotationZ = angle.value }
                .clip(CircleShape)
                .background(style.primary)
                .border(1.dp, Color(0xfff7f3eb).copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            TrackArtwork(
                trackId = trackId,
                title = title,
                bitmap = bitmap,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 999.dp,
                showMonogram = false,
            )
            // Subtle pressed paper ring near inner edge of label (rotates with label)
            Box(
                Modifier
                    .fillMaxSize(0.92f)
                    .border(0.75.dp, Color.Black.copy(alpha = 0.16f), CircleShape),
            )
        }

        // Fixed recessed collar + metallic center spindle highlight (does NOT rotate)
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val d = size.minDimension
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val collarR = d * 0.044f
                    val washerR = d * 0.030f
                    val spindleR = d * 0.014f
                    val collarBrush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.64f),
                            Color.Black.copy(alpha = 0.34f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = collarR,
                    )
                    val metalWasherBrush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xfff2f5f7),
                            Color(0xff9aa5ab),
                            Color(0xffdce3e7),
                        ),
                        start = Offset(center.x - washerR, center.y - washerR),
                        end = Offset(center.x + washerR, center.y + washerR),
                    )
                    val spindleBrush = Brush.radialGradient(
                        colors = listOf(
                            Color.White,
                            Color(0xffd2dae0),
                            Color(0xff6b757d),
                        ),
                        center = Offset(center.x - spindleR * 0.32f, center.y - spindleR * 0.32f),
                        radius = spindleR * 1.45f,
                    )
                    onDrawBehind {
                        drawCircle(brush = collarBrush, radius = collarR, center = center)
                        drawCircle(brush = metalWasherBrush, radius = washerR, center = center)
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.45f),
                            radius = washerR,
                            center = center,
                            style = Stroke(width = (d * 0.003f).coerceAtLeast(0.8f)),
                        )
                        drawCircle(brush = spindleBrush, radius = spindleR, center = center)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.90f),
                            radius = spindleR * 0.28f,
                            center = Offset(center.x - spindleR * 0.28f, center.y - spindleR * 0.28f),
                        )
                    }
                },
        )

        // Counterweighted tonearm with gimbal pedestal and micro-shadow (cached brushes & geometry)
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val d = size.minDimension
                    val pivot = Offset(size.width * 0.81f, size.height * 0.13f)
                    val armEnd = Offset(size.width * 0.90f, size.height * 0.41f)
                    val armVec = armEnd - pivot
                    val counterStart = pivot - armVec * 0.08f
                    val counterEnd = pivot - armVec * 0.21f
                    val shadowOffset = Offset(d * 0.010f, d * 0.018f)
                    val tubeWidth = d * 0.019f
                    val baseShadowColor = Color.Black.copy(alpha = 0.34f)
                    val baseShadowCenter = pivot + Offset(d * 0.008f, d * 0.014f)
                    val baseShadowRadius = d * 0.064f
                    val baseBrush = Brush.radialGradient(
                        colors = listOf(Color(0xff424c50), Color(0xff1e2427), Color(0xff101416)),
                        center = Offset(pivot.x - d * 0.014f, pivot.y - d * 0.014f),
                        radius = d * 0.064f,
                    )
                    val baseRadius = d * 0.058f
                    val baseRimColor = Color.White.copy(alpha = 0.18f)
                    val baseRimRadius = d * 0.057f
                    val baseRimStroke = Stroke(width = (d * 0.003f).coerceAtLeast(0.9f))
                    val armShadowColor = Color.Black.copy(alpha = 0.26f)
                    val armShadowStart = counterEnd + shadowOffset
                    val armShadowEnd = armEnd + shadowOffset
                    val armShadowWidth = tubeWidth * 1.15f
                    val counterBrush = Brush.linearGradient(
                        colors = listOf(Color(0xff525d62), Color(0xff232a2d), Color(0xff3e474b)),
                        start = counterEnd - Offset(d * 0.018f, 0f),
                        end = counterEnd + Offset(d * 0.018f, 0f),
                    )
                    val counterWidth = d * 0.044f
                    val tubeBrush = Brush.linearGradient(
                        colors = listOf(Color(0xfff4f7f8), Color(0xffb9c4c8), Color(0xffe6edf0)),
                        start = pivot,
                        end = armEnd,
                    )
                    val gimbalBrush = Brush.radialGradient(
                        colors = listOf(Color(0xfff0f5f7), Color(0xff9aa6ac), Color(0xff3b4448)),
                        center = Offset(pivot.x - d * 0.009f, pivot.y - d * 0.009f),
                        radius = d * 0.036f,
                    )
                    val gimbalRadius = d * 0.033f
                    val gimbalPinColor = Color(0xff202629)
                    val gimbalPinRadius = d * 0.012f
                    val headW = d * 0.048f
                    val headH = d * 0.078f
                    val headSize = Size(headW, headH)
                    val headCorner = CornerRadius(d * 0.012f, d * 0.012f)
                    val headTopLeft = Offset(armEnd.x - headW * 0.52f, armEnd.y - headH * 0.18f)
                    val headShadowTopLeft = headTopLeft + Offset(d * 0.007f, d * 0.013f)
                    val headShadowColor = Color.Black.copy(alpha = 0.30f)
                    val headBrush = Brush.linearGradient(
                        colors = listOf(Color(0xfff3f6f7), Color(0xffc7d1d5)),
                        start = headTopLeft,
                        end = Offset(headTopLeft.x + headW, headTopLeft.y + headH),
                    )
                    val cartColor = Color(0xff2b3236).copy(alpha = 0.72f)
                    val cartTopLeft = Offset(headTopLeft.x + headW * 0.24f, headTopLeft.y + headH * 0.58f)
                    val cartSize = Size(headW * 0.52f, headH * 0.26f)
                    val cartCorner = CornerRadius(d * 0.006f, d * 0.006f)

                    onDrawBehind {
                        drawCircle(color = baseShadowColor, radius = baseShadowRadius, center = baseShadowCenter)
                        drawCircle(brush = baseBrush, radius = baseRadius, center = pivot)
                        drawCircle(color = baseRimColor, radius = baseRimRadius, center = pivot, style = baseRimStroke)

                        rotate(degrees = tonearmAngle.value, pivot = pivot) {
                            drawLine(
                                color = armShadowColor,
                                start = armShadowStart,
                                end = armShadowEnd,
                                strokeWidth = armShadowWidth,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                brush = counterBrush,
                                start = counterStart,
                                end = counterEnd,
                                strokeWidth = counterWidth,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                brush = tubeBrush,
                                start = pivot,
                                end = armEnd,
                                strokeWidth = tubeWidth,
                                cap = StrokeCap.Round,
                            )
                            drawCircle(brush = gimbalBrush, radius = gimbalRadius, center = pivot)
                            drawCircle(color = gimbalPinColor, radius = gimbalPinRadius, center = pivot)
                            rotate(degrees = 22f, pivot = armEnd) {
                                drawRoundRect(
                                    color = headShadowColor,
                                    topLeft = headShadowTopLeft,
                                    size = headSize,
                                    cornerRadius = headCorner,
                                )
                                drawRoundRect(
                                    brush = headBrush,
                                    topLeft = headTopLeft,
                                    size = headSize,
                                    cornerRadius = headCorner,
                                )
                                drawRoundRect(
                                    color = cartColor,
                                    topLeft = cartTopLeft,
                                    size = cartSize,
                                    cornerRadius = cartCorner,
                                )
                            }
                        }
                    }
                },
        )
    }
}
