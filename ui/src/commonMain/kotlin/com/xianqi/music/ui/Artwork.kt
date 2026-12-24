package com.xianqi.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import kotlin.math.abs

private val MoseSnapEase = CubicBezierEasing(0.20f, 0.78f, 0.26f, 1.0f)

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
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(listOf(style.primary, style.secondary))),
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
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(style.glow.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(w * 0.25f, h * 0.20f),
                        radius = w.coerceAtLeast(h) * 0.85f,
                    ),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.10f),
                    radius = w.coerceAtMost(h) * 0.56f,
                    center = Offset(w * 0.86f, h * 0.88f),
                    style = Stroke(width = (w * 0.04f).coerceAtLeast(1.2f)),
                )
                if (!showMonogram) {
                    val stroke = (w.coerceAtMost(h) * 0.075f).coerceAtLeast(2f)
                    listOf(
                        0.22f to 0.44f,
                        0.36f to 0.60f,
                        0.50f to 0.34f,
                        0.64f to 0.60f,
                        0.78f to 0.44f,
                    ).forEach { (x, heightFraction) ->
                        drawLine(
                            style.accent.copy(alpha = 0.85f),
                            Offset(w * x, h * (0.5f - heightFraction / 2f)),
                            Offset(w * x, h * (0.5f + heightFraction / 2f)),
                            stroke,
                            StrokeCap.Round,
                        )
                    }
                }
            }
            if (showMonogram) {
                val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "♪"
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
    val tracks = playlist.items.mapNotNull { library.track(it.trackId) }
    val distinctTracks = tracks.distinctBy { it.id }
    Box(
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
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
    val tonearmAngle by animateFloatAsState(
        targetValue = if (isPlaying) 14f else -8f,
        animationSpec = tween(durationMillis = 420, easing = MoseSnapEase),
        label = "tonearm",
    )
    val style = coverStyleFor(trackId, title)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Disc base + rotating microgrooves + fixed ambient light sheen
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
                    val grooveStroke = (d * 0.0028f).coerceAtLeast(0.85f)
                    val gapStroke = (d * 0.010f).coerceAtLeast(2.2f)
                    val gapBevelStroke = (d * 0.0025f).coerceAtLeast(0.75f)
                    val labelOuterRadius = d * 0.258f
                    val labelCollarRadius = d * 0.253f
                    val grooveGapColor = Color(0xff060708).copy(alpha = 0.68f)

                    onDrawBehind {
                        // Outer soft ambient glass ring
                        drawCircle(
                            brush = outerRingBrush,
                            radius = d * 0.492f,
                            center = center,
                        )
                        // Base black vinyl record
                        drawCircle(
                            brush = vinylBaseBrush,
                            radius = discRadius,
                            center = center,
                        )
                        // Rotating record body: subtle grain + 20 uneven grooves + 2 track-gap bands
                        rotate(degrees = angle.value, pivot = center) {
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
                                    color = grooveGapColor,
                                    radius = r,
                                    center = center,
                                    style = Stroke(width = gapStroke),
                                )
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.045f),
                                    radius = r + gapStroke * 0.46f,
                                    center = center,
                                    style = Stroke(width = gapBevelStroke),
                                )
                            }
                            for (i in VinylGrooveRadii.indices) {
                                drawCircle(
                                    color = Color.White.copy(alpha = VinylGrooveAlphas[i]),
                                    radius = d * VinylGrooveRadii[i],
                                    center = center,
                                    style = Stroke(width = grooveStroke),
                                )
                            }
                        }
                        // Fixed bidirectional light sheen (does NOT spin with the disc)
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
                        // Outer raised vinyl lip bevel
                        drawCircle(
                            brush = rimTopHighlight,
                            radius = discRadius,
                            center = center,
                            style = Stroke(width = (d * 0.006f).coerceAtLeast(1.2f)),
                        )
                        // Run-out groove transition framing the paper label
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.62f),
                            radius = labelOuterRadius,
                            center = center,
                            style = Stroke(width = (d * 0.011f).coerceAtLeast(2f)),
                        )
                        drawCircle(
                            color = Color(0xfff5f1e8).copy(alpha = 0.24f),
                            radius = labelCollarRadius,
                            center = center,
                            style = Stroke(width = (d * 0.0035f).coerceAtLeast(1f)),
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

        // Counterweighted tonearm with gimbal pedestal and micro-shadow
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val pivot = Offset(size.width * 0.81f, size.height * 0.13f)
            val armEnd = Offset(size.width * 0.90f, size.height * 0.41f)
            val armVec = armEnd - pivot
            val counterEnd = pivot - armVec * 0.21f
            val shadowOffset = Offset(d * 0.010f, d * 0.018f)
            val tubeWidth = d * 0.019f

            // Stationary gimbal base mount & contact shadow
            drawCircle(
                color = Color.Black.copy(alpha = 0.34f),
                radius = d * 0.064f,
                center = pivot + Offset(d * 0.008f, d * 0.014f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xff424c50), Color(0xff1e2427), Color(0xff101416)),
                    center = Offset(pivot.x - d * 0.014f, pivot.y - d * 0.014f),
                    radius = d * 0.064f,
                ),
                radius = d * 0.058f,
                center = pivot,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = d * 0.057f,
                center = pivot,
                style = Stroke(width = (d * 0.003f).coerceAtLeast(0.9f)),
            )

            rotate(degrees = tonearmAngle, pivot = pivot) {
                // Soft arm & counterweight micro-shadow above grooves
                drawLine(
                    color = Color.Black.copy(alpha = 0.26f),
                    start = counterEnd + shadowOffset,
                    end = armEnd + shadowOffset,
                    strokeWidth = tubeWidth * 1.15f,
                    cap = StrokeCap.Round,
                )
                // Counterweight barrel behind pivot
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xff525d62), Color(0xff232a2d), Color(0xff3e474b)),
                        start = counterEnd - Offset(d * 0.018f, 0f),
                        end = counterEnd + Offset(d * 0.018f, 0f),
                    ),
                    start = pivot - armVec * 0.08f,
                    end = counterEnd,
                    strokeWidth = d * 0.044f,
                    cap = StrokeCap.Round,
                )
                // Main brushed metallic arm tube
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xfff4f7f8), Color(0xffb9c4c8), Color(0xffe6edf0)),
                        start = pivot,
                        end = armEnd,
                    ),
                    start = pivot,
                    end = armEnd,
                    strokeWidth = tubeWidth,
                    cap = StrokeCap.Round,
                )
                // Gimbal cap highlight
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xfff0f5f7), Color(0xff9aa6ac), Color(0xff3b4448)),
                        center = Offset(pivot.x - d * 0.009f, pivot.y - d * 0.009f),
                        radius = d * 0.036f,
                    ),
                    radius = d * 0.033f,
                    center = pivot,
                )
                drawCircle(
                    color = Color(0xff202629),
                    radius = d * 0.012f,
                    center = pivot,
                )
                // Angled headshell & cartridge with underside micro-shadow
                val headW = d * 0.048f
                val headH = d * 0.078f
                val headCorner = CornerRadius(d * 0.012f, d * 0.012f)
                rotate(degrees = 22f, pivot = armEnd) {
                    val headTopLeft = Offset(armEnd.x - headW * 0.52f, armEnd.y - headH * 0.18f)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.30f),
                        topLeft = headTopLeft + Offset(d * 0.007f, d * 0.013f),
                        size = Size(headW, headH),
                        cornerRadius = headCorner,
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xfff3f6f7), Color(0xffc7d1d5)),
                            start = headTopLeft,
                            end = Offset(headTopLeft.x + headW, headTopLeft.y + headH),
                        ),
                        topLeft = headTopLeft,
                        size = Size(headW, headH),
                        cornerRadius = headCorner,
                    )
                    drawRoundRect(
                        color = Color(0xff2b3236).copy(alpha = 0.72f),
                        topLeft = Offset(headTopLeft.x + headW * 0.24f, headTopLeft.y + headH * 0.58f),
                        size = Size(headW * 0.52f, headH * 0.26f),
                        cornerRadius = CornerRadius(d * 0.006f, d * 0.006f),
                    )
                }
            }
        }
    }
}
