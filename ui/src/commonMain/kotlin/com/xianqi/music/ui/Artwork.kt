package com.xianqi.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/** NetEase-inspired rotating vinyl record with smooth tonearm animation. */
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
        targetValue = if (isPlaying) 22f else 0f,
        animationSpec = tween(durationMillis = 360),
        label = "tonearm",
    )
    val style = coverStyleFor(trackId, title)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Disc shadow halo + grooves
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            // Outer glass ring
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = d * 0.49f,
                center = center,
            )
            rotate(degrees = angle.value, pivot = center) {
                // Black vinyl disc
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xff101212), Color(0xff1f2423), Color(0xff0d0f0f)),
                        center = center,
                        radius = d * 0.46f,
                    ),
                    radius = d * 0.46f,
                    center = center,
                )
                // Glossy sheen arc
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.10f),
                            Color.Transparent,
                        ),
                        center = center,
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true,
                    topLeft = Offset(center.x - d * 0.45f, center.y - d * 0.45f),
                    size = Size(d * 0.90f, d * 0.90f),
                )
                // Subtle concentric grooves
                listOf(0.42f, 0.38f, 0.34f, 0.30f).forEach { r ->
                    drawCircle(
                        color = Color.White.copy(alpha = 0.06f),
                        radius = d * r,
                        center = center,
                        style = Stroke(width = 1.2f),
                    )
                }
            }
        }
        // Rotating center album art
        Box(
            Modifier
                .fillMaxSize(0.50f)
                .graphicsLayer { rotationZ = angle.value }
                .clip(CircleShape)
                .background(style.primary),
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
            // Subtle center label ring & spindle dot
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xfff4f8f6)),
                )
            }
        }
        // Animated tonearm on top-right edge
        Canvas(Modifier.fillMaxSize()) {
            val pivot = Offset(size.width * 0.80f, size.height * 0.10f)
            rotate(degrees = tonearmAngle, pivot = pivot) {
                drawLine(
                    color = Color.White.copy(alpha = 0.88f),
                    start = pivot,
                    end = Offset(size.width * 0.62f, size.height * 0.36f),
                    strokeWidth = size.minDimension * 0.022f,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = Color(0xffd7e2de),
                    radius = size.minDimension * 0.042f,
                    center = pivot,
                )
                drawCircle(
                    color = Color(0xff2d3835),
                    radius = size.minDimension * 0.020f,
                    center = pivot,
                )
                drawRoundRect(
                    color = Color(0xffe6eee9),
                    topLeft = Offset(size.width * 0.59f, size.height * 0.34f),
                    size = Size(size.minDimension * 0.055f, size.minDimension * 0.08f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                )
            }
        }
    }
}
