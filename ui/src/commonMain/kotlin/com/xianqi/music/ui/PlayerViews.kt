package com.xianqi.music.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.xianqi.music.library.LibraryEdit.ToggleFavorite
import com.xianqi.music.library.LibraryEdit.UpdateLyricsOffset
import com.xianqi.music.library.Track
import com.xianqi.music.lyrics.LrcParser
import com.xianqi.music.player.RepeatMode
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.Stage
import com.xianqi.music.ui.glass.CapsuleShape
import com.xianqi.music.ui.glass.GlassCircleButton
import com.xianqi.music.ui.glass.GlassMotion
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassVariant
import com.xianqi.music.ui.glass.LiquidGlassButton
import com.xianqi.music.ui.glass.LiquidProgressSlider
import com.xianqi.music.ui.glass.LocalBackdrop
import com.xianqi.music.ui.glass.LocalGlassInSampledContent
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.launch

private val HeartBurstAngles = FloatArray(10) { i ->
    ((i * 36f) + if (i % 2 == 0) -7f else 7f) * (PI.toFloat() / 180f)
}
private val HeartBurstDistances = floatArrayOf(
    1.00f, 0.76f, 0.94f, 0.82f, 1.04f,
    0.78f, 0.96f, 0.84f, 1.02f, 0.74f,
)
private val HeartBurstRadii = floatArrayOf(
    2.8f, 2.1f, 2.5f, 2.0f, 2.9f,
    2.2f, 2.6f, 2.1f, 2.7f, 2.0f,
)
private val HeartBurstColors = listOf(
    Color(0xFFFF4D6D),
    Color(0xFFFF8FA3),
    Color(0xFFFF5C77),
    Color(0xFFFFB3C1),
    Color(0xFFFF6B81),
)

private enum class NowPlayingView(
    val label: String,
) {
    Vinyl("黑胶"),
    Lyrics("歌词"),
    Details("详情"),
}

@Composable
internal fun WidePlayerDock(
    state: LibraryState,
    actions: LibraryActions,
    coverBitmap: (Long) -> ImageBitmap?,
    onExpand: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val song = state.entries.getOrNull(state.index) ?: return
    val currentTrack = state.online.track ?: state.currentTrackId?.let { state.library.track(it) }
    val isFav = state.online.current?.let(state.online.shelf::contains) ?: (currentTrack != null && currentTrack.id in state.library.favoriteIds)
    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val isPlaying = state.playRequested && state.stage == Stage.Playing

    GlassSurface(
        shape = RoundedCornerShape(26.dp),
        variant = GlassVariant.Regular,
        elevation = 18.dp,
        liquid = true,
        modifier =
            modifier
                .fillMaxWidth()
                .height(84.dp),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Left: cover + title + heart
            Row(
                Modifier
                    .weight(1.05f)
                    .clip(RoundedCornerShape(16.dp))
                    .tactileClickable(pressedScale = 0.98f, haptic = true, onClick = onExpand)
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TrackArtwork(
                    trackId = currentTrack?.id ?: 0L,
                    title = currentTrack?.let(::displayTitle) ?: song.title,
                    bitmap = state.online.cover ?: currentTrack?.takeIf { it.id >= 0 }?.let { coverBitmap(it.id) },
                    modifier = Modifier.size(48.dp),
                    cornerRadius = 12.dp,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        currentTrack?.let(::displayTitle) ?: song.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        currentTrack?.artist?.ifBlank { currentTrack.filename } ?: state.online.playingSource ?: "本地音频",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (currentTrack != null && state.online.current?.source?.builtIn != false) {
                    key(currentTrack.id) {
                        AnimatedHeartButton(
                            liked = isFav,
                            onClick = { toggleLike(state, actions, currentTrack, isFav) },
                            size = 36.dp,
                            iconSize = 18.dp,
                            activeTint = XianqiHeartRed,
                            inactiveTint = Palette.TextSecondary,
                            contentDescription = if (isFav) "取消收藏" else "收藏",
                        )
                    }
                }
            }

            // Center: transport controls + Liquid wave slider
            Column(
                Modifier.weight(1.55f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassCircleButton(
                        icon = repeatIcon(state.settings.repeatMode),
                        contentDescription = "循环模式：${repeatModeLabel(state.settings.repeatMode)}",
                        tint = if (state.settings.repeatMode == RepeatMode.Off) Palette.TextSecondary else Palette.Brand,
                        size = 34.dp,
                        iconSize = 17.dp,
                        onClick = actions::cycleRepeatMode,
                    )
                    GlassCircleButton(
                        icon = XIcon.SkipPrev,
                        contentDescription = "上一首",
                        enabled = state.index > 0,
                        size = 34.dp,
                        iconSize = 18.dp,
                        onClick = { actions.selectQueue(state.index - 1) },
                    )
                    LiquidGlassButton(
                        onClick = actions::toggle,
                        shape = CircleShape,
                        tint = Palette.Brand,
                        modifier = Modifier.size(40.dp),
                    ) {
                        XianqiIcon(
                            icon = if (state.playRequested) XIcon.Pause else XIcon.Play,
                            color = Palette.OnBrand,
                            size = 17.dp,
                            contentDescription = if (state.playRequested) "暂停" else "播放",
                        )
                    }
                    GlassCircleButton(
                        icon = XIcon.SkipNext,
                        contentDescription = "下一首",
                        enabled = state.index < state.entries.lastIndex,
                        size = 34.dp,
                        iconSize = 18.dp,
                        onClick = { actions.selectQueue(state.index + 1) },
                    )
                    GlassCircleButton(
                        icon = XIcon.Shuffle,
                        contentDescription = if (state.settings.shuffleEnabled) "随机播放已开启" else "随机播放已关闭",
                        tint = if (state.settings.shuffleEnabled) Palette.Brand else Palette.TextSecondary,
                        size = 34.dp,
                        iconSize = 17.dp,
                        onClick = actions::toggleShuffle,
                    )
                }
                WideDockProgressRow(
                    songKey = song.id,
                    fallbackPositionMs = state.positionMs,
                    durationMs = state.durationMs,
                    isPlaying = isPlaying && active,
                    onSeekCommit = { f -> actions.seek((f * safeDuration).toLong()) },
                )
            }

            // Right: EQ/speed, sleep timer, queue, expand
            Row(
                Modifier.weight(0.85f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCircleButton(
                    icon = XIcon.Equalizer,
                    contentDescription = "音效与倍速",
                    tint =
                        if (state.settings.playbackSpeed != 1.0f ||
                            state.settings.eqPreset.name != "Flat"
                        ) {
                            Palette.Brand
                        } else {
                            Palette.TextSecondary
                        },
                    size = 36.dp,
                    iconSize = 18.dp,
                    onClick = onOpenEffects,
                )
                GlassCircleButton(
                    icon = XIcon.Timer,
                    contentDescription = "定时关闭",
                    tint = if (state.sleepTimer.option != SleepTimerOption.Off) Palette.Brand else Palette.TextSecondary,
                    size = 36.dp,
                    iconSize = 18.dp,
                    onClick = onOpenSleepTimer,
                )
                GlassCircleButton(
                    icon = XIcon.QueueList,
                    contentDescription = "播放队列",
                    tint = Palette.TextSecondary,
                    size = 36.dp,
                    iconSize = 18.dp,
                    onClick = onOpenQueue,
                )
                GlassCircleButton(
                    icon = XIcon.Expand,
                    contentDescription = "展开播放页",
                    tint = Palette.TextSecondary,
                    size = 36.dp,
                    iconSize = 17.dp,
                    onClick = onExpand,
                )
            }
        }
    }
}

@Composable
private fun WideDockProgressRow(
    songKey: Any?,
    fallbackPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeekCommit: (Float) -> Unit,
) {
    val positionMs by rememberPlaybackPositionMs(fallbackPositionMs)
    var scrubbing by remember(songKey) { mutableStateOf(false) }
    var scrubFraction by remember(songKey) { mutableFloatStateOf(0f) }
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (scrubbing) scrubFraction else (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayPosMs = (fraction * safeDuration).toLong()
    val timeStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Row(
        Modifier.fillMaxWidth().height(22.dp).graphicsLayer {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            timestamp(displayPosMs),
            style = timeStyle,
            color = Palette.TextSecondary,
        )
        LiquidProgressSlider(
            fraction = fraction,
            enabled = durationMs > 0,
            isPlaying = isPlaying,
            accentColor = Palette.Brand,
            inactiveColor = Palette.TextSecondary.copy(alpha = 0.25f),
            height = 20.dp,
            onScrubbing = { drag, f ->
                scrubbing = drag
                scrubFraction = f
            },
            onSeekCommit = { f ->
                scrubbing = false
                onSeekCommit(f)
            },
            modifier = Modifier.weight(1f),
        )
        Text(
            timestamp(durationMs),
            style = timeStyle,
            color = Palette.TextSecondary,
        )
    }
}

@Composable
private fun MiniProgressBar(
    fallbackPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    active: Boolean,
    brandColor: Color,
    trackBgColor: Color,
    glowHighlight: Color,
    modifier: Modifier = Modifier,
) {
    val positionMs by rememberPlaybackPositionMs(fallbackPositionMs)
    val targetProgress =
        if (durationMs > 0) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    val progress = animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 180, easing = LinearEasing),
        label = "miniProgress",
    )
    val shimmerAnim = remember { Animatable(0f) }
    LaunchedEffect(isPlaying, active) {
        if (isPlaying && active) {
            while (true) {
                shimmerAnim.snapTo(0f)
                shimmerAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 2200, easing = LinearEasing),
                )
            }
        } else {
            shimmerAnim.snapTo(0f)
        }
    }

    Spacer(
        modifier
            .graphicsLayer {}
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val progressBrush = Brush.horizontalGradient(
                    colors = listOf(brandColor.copy(alpha = 0.72f), brandColor),
                    startX = 0f,
                    endX = w,
                )
                val bandW = (size.width * 0.28f).coerceAtLeast(28f)
                val shimmerBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        glowHighlight.copy(alpha = 0.85f),
                        Color.Transparent,
                    ),
                    startX = 0f,
                    endX = bandW,
                )
                onDrawBehind {
                    drawRect(color = trackBgColor)
                    val fillW = size.width * progress.value.coerceIn(0f, 1f)
                    if (fillW > 0.5f) {
                        withTransform({
                            scale(scaleX = fillW / w, scaleY = 1f, pivot = Offset.Zero)
                        }) {
                            drawRect(brush = progressBrush, size = Size(w, size.height))
                        }
                        if (isPlaying && fillW > 12f) {
                            val leftEdge = -bandW + (fillW + bandW) * shimmerAnim.value
                            clipRect(left = 0f, top = 0f, right = fillW, bottom = size.height) {
                                translate(left = leftEdge) {
                                    drawRect(
                                        brush = shimmerBrush,
                                        size = Size(bandW, size.height),
                                    )
                                }
                            }
                        }
                    }
                }
            },
    )
}

@Composable
private fun MiniTimestamp(
    fallbackPositionMs: Long,
    color: Color,
) {
    val positionMs by rememberPlaybackPositionMs(fallbackPositionMs)
    val style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    Text(
        timestamp(positionMs),
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.graphicsLayer {},
    )
}

@Composable
internal fun CompactMiniPlayer(
    state: LibraryState,
    actions: LibraryActions,
    coverBitmap: (Long) -> ImageBitmap?,
    onExpand: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val song = state.entries.getOrNull(state.index) ?: return
    val currentTrack = state.online.track ?: state.currentTrackId?.let { state.library.track(it) }
    val isPlaying = state.playRequested && state.stage == Stage.Playing
    val discAngle = remember { Animatable(0f) }
    LaunchedEffect(isPlaying, active) {
        if (isPlaying && active) {
            while (true) {
                val target = discAngle.value + 360f
                discAngle.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 22_000, easing = LinearEasing),
                )
                discAngle.snapTo(discAngle.value % 360f)
            }
        }
    }
    val brandColor = Palette.Brand
    val trackBgColor = Palette.TextSecondary.copy(alpha = 0.16f)
    val glowHighlight = lerp(brandColor, Color.White, 0.48f)
    val innerRimColor = Color.White.copy(alpha = if (Palette.IsDark) 0.24f else 0.56f)

    GlassSurface(
        shape = CapsuleShape,
        variant = GlassVariant.Regular,
        elevation = 16.dp,
        liquid = true,
        modifier =
            modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(60.dp)
                .tactileClickable(pressedScale = 0.98f, haptic = true, onClick = onExpand),
    ) {
        Box(Modifier.fillMaxSize()) {
            // Bottom soft shimmering progress bar (isolated leaf + draw-phase shimmer)
            MiniProgressBar(
                fallbackPositionMs = state.positionMs,
                durationMs = state.durationMs,
                isPlaying = isPlaying,
                active = active,
                brandColor = brandColor,
                trackBgColor = trackBgColor,
                glowHighlight = glowHighlight,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .height(2.5.dp)
                    .clip(CapsuleShape),
            )
            Row(
                Modifier.fillMaxSize().padding(start = 9.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.size(42.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TrackArtwork(
                        trackId = currentTrack?.id ?: 0L,
                        title = currentTrack?.let(::displayTitle) ?: song.title,
                        bitmap = state.online.cover ?: currentTrack?.takeIf { it.id >= 0 }?.let { coverBitmap(it.id) },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = discAngle.value },
                        cornerRadius = 21.dp,
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .border(0.75.dp, innerRimColor, CircleShape),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        currentTrack?.let(::displayTitle) ?: song.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            currentTrack?.artist?.ifBlank { "本地音频" } ?: state.online.playingSource ?: "本地音频",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.TextSecondary.copy(alpha = 0.72f),
                            maxLines = 1,
                        )
                        MiniTimestamp(
                            fallbackPositionMs = state.positionMs,
                            color = Palette.TextSecondary,
                        )
                    }
                }
                LiquidGlassButton(
                    onClick = actions::toggle,
                    shape = CircleShape,
                    tint = Palette.Brand,
                    modifier = Modifier.size(40.dp),
                ) {
                    XianqiIcon(
                        if (state.playRequested) XIcon.Pause else XIcon.Play,
                        color = Palette.OnBrand,
                        size = 16.dp,
                        contentDescription = if (state.playRequested) "暂停" else "播放",
                    )
                }
                GlassCircleButton(
                    icon = XIcon.QueueList,
                    contentDescription = "播放队列",
                    tint = Palette.TextSecondary,
                    size = 40.dp,
                    iconSize = 19.dp,
                    onClick = onOpenQueue,
                )
            }
        }
    }
}

@Composable
internal fun NowPlayingScreen(
    state: LibraryState,
    actions: LibraryActions,
    coverBitmap: (Long) -> ImageBitmap?,
    onCollapse: () -> Unit,
    onOpenAddToPlaylist: (Track) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEffects: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val song = state.entries.getOrNull(state.index)
    val currentTrack = state.online.track ?: state.currentTrackId?.let { state.library.track(it) }
    val isFav = state.online.current?.let(state.online.shelf::contains) ?: (currentTrack != null && currentTrack.id in state.library.favoriteIds)
    val style = coverStyleFor(currentTrack?.id ?: 0L, currentTrack?.let(::displayTitle) ?: song?.title.orEmpty())
    val ambientTop = animateColorAsState(lerp(style.primary, Color(0xFF0B0E14), 0.56f), tween(500), label = "ambTop")
    val ambientMid = animateColorAsState(lerp(style.secondary, Color(0xFF090B10), 0.74f), tween(500), label = "ambMid")
    val ambientBottom = Color(0xFF07090D)
    var viewMode by remember { mutableStateOf(NowPlayingView.Vinyl) }
    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val isPlaying = state.playRequested && state.stage == Stage.Playing

    var showCover by remember { mutableStateOf(true) }
    val glow = animateColorAsState(
        style.glow.copy(alpha = if (isPlaying) 0.16f else 0.08f),
        tween(800),
        label = "coverGlow",
    )
    val stageBackdrop =
        rememberCanvasBackdrop {
            drawRect(ambientBottom)
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(ambientTop.value, ambientMid.value.copy(alpha = 0.80f), ambientBottom),
                ),
            )
            drawRect(
                Brush.radialGradient(
                    colors = listOf(glow.value, Color.Transparent),
                    center = Offset(size.width * 0.25f, size.height * 0.22f),
                    radius = size.maxDimension * 0.65f,
                ),
            )
        }

    CompositionLocalProvider(
        LocalBackdrop provides stageBackdrop,
        LocalGlassInSampledContent provides false,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(ambientBottom)
                    drawRect(
                        Brush.verticalGradient(
                            colors = listOf(ambientTop.value, ambientMid.value.copy(alpha = 0.82f), ambientBottom),
                        ),
                    )
                    drawRect(Brush.radialGradient(listOf(glow.value, Color.Transparent)))
                }
                // Click-shield: never let taps pass through to underlying screens.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            val isWide = maxWidth >= 700.dp
            val fg = Color(0xFFF6F8FA)
            val fgMuted = Color(0xFFA9B4BE)
            val accent = Color(0xFFF6F8FA)

            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                // Strictly symmetric top bar: 40dp left | centered 3-way pill | 40dp right
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .padding(bottom = 4.dp),
                ) {
                    GlassCircleButton(
                        icon = XIcon.ChevronDown,
                        contentDescription = "收起",
                        onClick = onCollapse,
                        dark = true,
                        tint = fg,
                        size = 40.dp,
                        iconSize = 20.dp,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    GlassSurface(
                        shape = CapsuleShape,
                        variant = GlassVariant.Clear,
                        elevation = 8.dp,
                        liquid = true,
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        val tabWidth = 56.dp
                        val tabGap = 2.dp
                        val tabHeight = 30.dp
                        val density = LocalDensity.current
                        val stepPx = with(density) { (tabWidth + tabGap).toPx() }
                        val indicatorIndex = animateFloatAsState(
                            targetValue = viewMode.ordinal.toFloat(),
                            animationSpec = tween(durationMillis = 280, easing = GlassMotion.MoseSlideEase),
                            label = "viewPillIndicator",
                        )
                        Box(Modifier.padding(3.dp)) {
                            // Smooth sliding translucent selection pill
                            Box(
                                Modifier
                                    .width(tabWidth)
                                    .height(tabHeight)
                                    .graphicsLayer { translationX = indicatorIndex.value * stepPx }
                                    .clip(CapsuleShape)
                                    .background(Color.White.copy(alpha = 0.22f))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.26f), CapsuleShape),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(tabGap)) {
                                NowPlayingView.entries.forEach { mode ->
                                    val selected = viewMode == mode
                                    val labelColor by animateColorAsState(
                                        targetValue = if (selected) fg else fgMuted,
                                        animationSpec = tween(durationMillis = 200, easing = GlassMotion.MoseSnapEase),
                                        label = "pillTextColor",
                                    )
                                    Box(
                                        Modifier
                                            .width(tabWidth)
                                            .height(tabHeight)
                                            .clip(CapsuleShape)
                                            .tactileClickable(pressedScale = 0.94f, haptic = true) {
                                                viewMode = mode
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (!isWide && mode == NowPlayingView.Vinyl && showCover) "封面" else mode.label,
                                            color = labelColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (state.online.current != null && actions is OnlineActions) {
                        GlassCircleButton(
                            icon = XIcon.SwitchSource,
                            contentDescription = "其他版本",
                            onClick = actions::alternatives,
                            dark = true,
                            tint = fg,
                            size = 40.dp,
                            iconSize = 18.dp,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    } else {
                        GlassCircleButton(
                            icon = XIcon.QueueList,
                            contentDescription = "播放队列",
                            onClick = onOpenQueue,
                            dark = true,
                            tint = fg,
                            size = 40.dp,
                            iconSize = 18.dp,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }

                if (isWide) {
                    Row(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(32.dp),
                    ) {
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            when (viewMode) {
                                NowPlayingView.Vinyl -> {
                                    RotatingVinylDisc(
                                        trackId = currentTrack?.id ?: 0L,
                                        title = currentTrack?.let(::displayTitle) ?: song?.title.orEmpty(),
                                        bitmap = state.online.cover ?: currentTrack?.takeIf { it.id >= 0 }?.let { coverBitmap(it.id) },
                                        isPlaying = isPlaying,
                                        modifier = Modifier.size(320.dp).trackSwipe(state, actions),
                                    )
                                }

                                NowPlayingView.Lyrics -> {
                                    LyricsStage(
                                        track = currentTrack,
                                        fallbackPositionMs = state.positionMs,
                                        fg = fg,
                                        fgMuted = fgMuted,
                                        accent = accent,
                                        actions = actions,
                                    )
                                }

                                NowPlayingView.Details -> {
                                    Box(
                                        Modifier.fillMaxWidth().trackSwipe(state, actions),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        TrackDetailsCard(
                                            track = currentTrack,
                                            library = state.library,
                                            state = state,
                                            fg = fg,
                                            fgMuted = fgMuted,
                                        )
                                    }
                                }
                            }
                        }
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            NowPlayingControlsBlock(
                                songKey = song?.id,
                                songTitle = currentTrack?.let(::displayTitle) ?: song?.title ?: "当前没有播放曲目",
                                currentTrack = currentTrack,
                                isFav = isFav,
                                state = state,
                                isPlaying = isPlaying,
                                fg = fg,
                                fgMuted = fgMuted,
                                accent = accent,
                                onSeekCommit = { f -> actions.seek((f * safeDuration).toLong()) },
                                actions = actions,
                                onOpenAddToPlaylist = onOpenAddToPlaylist,
                                onOpenSleepTimer = onOpenSleepTimer,
                                onOpenEffects = onOpenEffects,
                                onOpenQueue = onOpenQueue,
                            )
                        }
                    }
                } else {
                    val activeTitle = currentTrack?.let(::displayTitle) ?: song?.title ?: "当前没有播放曲目"
                    val activeBitmap = state.online.cover ?: currentTrack?.takeIf { it.id >= 0 }?.let { coverBitmap(it.id) }
                    Column(
                        Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (viewMode == NowPlayingView.Lyrics) {
                            val headerSubtitle = currentTrack?.artist?.ifBlank { "未知艺人" }
                                ?: state.online.playingSource ?: "本地音频"
                            // Centered minimal header above immersive lyrics
                            AnimatedContent(
                                targetState = Triple(currentTrack?.id ?: song?.id, activeTitle, headerSubtitle),
                                transitionSpec = {
                                    (fadeIn(tween(260, easing = GlassMotion.MoseSlideEase)) +
                                        slideInVertically(tween(280, easing = GlassMotion.MoseSlideEase)) { it / 4 }) togetherWith
                                        (fadeOut(tween(150, easing = GlassMotion.MoseSnapEase)) +
                                            slideOutVertically(tween(180, easing = GlassMotion.MoseSnapEase)) { -it / 6 })
                                },
                                label = "lyricsHeaderTrack",
                            ) { (_, titleText, subtitleText) ->
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { viewMode = NowPlayingView.Vinyl }
                                        .padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        titleText,
                                        color = fg,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        subtitleText,
                                        color = fgMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            when (viewMode) {
                                NowPlayingView.Vinyl -> {
                                    val artworkContainer =
                                        Modifier
                                            .fillMaxWidth(0.84f)
                                            .sizeIn(maxWidth = 304.dp, maxHeight = 304.dp)
                                            .aspectRatio(1f)
                                            .trackSwipe(state, actions)
                                            .clickable(
                                                onClickLabel = if (showCover) "切换到黑胶" else "查看专辑封面",
                                            ) { showCover = !showCover }
                                    Box(artworkContainer, contentAlignment = Alignment.Center) {
                                        AnimatedContent(
                                            targetState = showCover,
                                            transitionSpec = {
                                                ((fadeIn(tween(260, easing = GlassMotion.MoseSnapEase)) +
                                                    scaleIn(
                                                        initialScale = 0.90f,
                                                        animationSpec = tween(320, easing = GlassMotion.MoseOvershootEase),
                                                    )) togetherWith
                                                    (fadeOut(tween(180, easing = GlassMotion.MoseSnapEase)) +
                                                        scaleOut(
                                                            targetScale = 0.92f,
                                                            animationSpec = tween(220, easing = GlassMotion.MoseSnapEase),
                                                        ))) using SizeTransform(clip = false)
                                            },
                                            label = "coverVinylSwitch",
                                        ) { coverMode ->
                                            if (coverMode) {
                                                TrackArtwork(
                                                    trackId = currentTrack?.id ?: 0L,
                                                    title = activeTitle,
                                                    bitmap = activeBitmap,
                                                    modifier = Modifier.fillMaxSize().shadow(24.dp, RoundedCornerShape(22.dp)),
                                                    cornerRadius = 22.dp,
                                                )
                                            } else {
                                                RotatingVinylDisc(
                                                    trackId = currentTrack?.id ?: 0L,
                                                    title = activeTitle,
                                                    bitmap = activeBitmap,
                                                    isPlaying = isPlaying,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }
                                    }
                                }

                                NowPlayingView.Lyrics -> {
                                    LyricsStage(
                                        track = currentTrack,
                                        fallbackPositionMs = state.positionMs,
                                        fg = fg,
                                        fgMuted = fgMuted,
                                        accent = accent,
                                        actions = actions,
                                    )
                                }

                                NowPlayingView.Details -> {
                                    Box(
                                        Modifier.fillMaxWidth().trackSwipe(state, actions),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        TrackDetailsCard(
                                            track = currentTrack,
                                            library = state.library,
                                            state = state,
                                            fg = fg,
                                            fgMuted = fgMuted,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        NowPlayingControlsBlock(
                            showHeaderBlock = viewMode != NowPlayingView.Lyrics,
                            lyricsVisible = viewMode == NowPlayingView.Lyrics,
                            onToggleLyrics = {
                                viewMode = if (viewMode == NowPlayingView.Lyrics) NowPlayingView.Vinyl else NowPlayingView.Lyrics
                            },
                            songKey = song?.id,
                            songTitle = activeTitle,
                            currentTrack = currentTrack,
                            isFav = isFav,
                            state = state,
                            isPlaying = isPlaying,
                            fg = fg,
                            fgMuted = fgMuted,
                            accent = accent,
                            onSeekCommit = { f -> actions.seek((f * safeDuration).toLong()) },
                            actions = actions,
                            onOpenAddToPlaylist = onOpenAddToPlaylist,
                            onOpenSleepTimer = onOpenSleepTimer,
                            onOpenEffects = onOpenEffects,
                            onOpenQueue = onOpenQueue,
                        )
                    }
                }
            }
        }
    }
}

private fun Modifier.trackSwipe(
    state: LibraryState,
    actions: LibraryActions,
): Modifier = composed {
    val dragOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentIndex by rememberUpdatedState(state.index)
    val entryCount by rememberUpdatedState(state.entries.size)
    val currentActions by rememberUpdatedState(actions)
    val currentId = state.entries.getOrNull(state.index)?.id
    val maxOffsetPx = with(LocalDensity.current) { 72.dp.toPx() }
    val settleSpring = remember { spring<Float>(dampingRatio = 0.72f, stiffness = 480f) }

    LaunchedEffect(currentId, state.entries.size) {
        if (state.entries.size < 2) {
            dragOffset.snapTo(0f)
        } else {
            dragOffset.animateTo(0f, settleSpring)
        }
    }

    this
        .graphicsLayer {
            val offset = dragOffset.value
            val progress = if (maxOffsetPx > 0f) (abs(offset) / maxOffsetPx).coerceIn(0f, 1f) else 0f
            translationY = offset
            val s = 1f - 0.045f * progress
            scaleX = s
            scaleY = s
            alpha = 1f - 0.12f * progress
        }
        .pointerInput(currentId, state.entries.size) {
            if (state.entries.size < 2) return@pointerInput
            val threshold = 48.dp.toPx()
            var rawDistance = 0f
            detectVerticalDragGestures(
                onDragStart = { rawDistance = 0f },
                onVerticalDrag = { _, dy ->
                    rawDistance += dy
                    val canMoveInDir =
                        (rawDistance < 0f && currentIndex < entryCount - 1) ||
                            (rawDistance > 0f && currentIndex > 0)
                    val mag = abs(rawDistance)
                    val resistance = if (canMoveInDir) maxOffsetPx * 1.35f else maxOffsetPx * 2.8f
                    val cap = if (canMoveInDir) maxOffsetPx else maxOffsetPx * 0.42f
                    val damped = rawDistance.sign * (cap * mag) / (mag + resistance)
                    scope.launch { dragOffset.snapTo(damped) }
                },
                onDragCancel = {
                    rawDistance = 0f
                    scope.launch { dragOffset.animateTo(0f, settleSpring) }
                },
                onDragEnd = {
                    val distance = rawDistance
                    rawDistance = 0f
                    val target =
                        when {
                            distance < -threshold -> currentIndex + 1
                            distance > threshold -> currentIndex - 1
                            else -> -1
                        }
                    if (target in 0 until entryCount) {
                        currentActions.selectQueue(target)
                    }
                    scope.launch { dragOffset.animateTo(0f, settleSpring) }
                },
            )
        }
}

/** Like button with squash-spring pop and a 10-particle burst that stops drawing once settled. */
@Composable
internal fun AnimatedHeartButton(
    liked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    activeTint: Color = XianqiHeartRed,
    inactiveTint: Color = Palette.TextSecondary,
    contentDescription: String = if (liked) "取消收藏" else "收藏",
    interactive: Boolean = true,
) {
    val heartScale = remember { Animatable(1f) }
    val burstProgress = remember { Animatable(1f) }
    var burstActive by remember { mutableStateOf(false) }
    var prevLiked by remember { mutableStateOf(liked) }
    val tint by animateColorAsState(
        targetValue = if (liked) activeTint else inactiveTint,
        animationSpec = tween(durationMillis = 180, easing = GlassMotion.MoseSnapEase),
        label = "heartTint",
    )

    LaunchedEffect(liked) {
        if (liked == prevLiked) return@LaunchedEffect
        val becameLiked = liked && !prevLiked
        prevLiked = liked
        if (becameLiked) {
            burstActive = true
            burstProgress.snapTo(0f)
            val burstJob = launch {
                try {
                    burstProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 560, easing = GlassMotion.MoseSlideEase),
                    )
                } finally {
                    burstActive = false
                }
            }
            heartScale.animateTo(0.80f, tween(durationMillis = 75, easing = GlassMotion.MoseSnapEase))
            heartScale.animateTo(1.18f, tween(durationMillis = 115, easing = GlassMotion.MoseSlideEase))
            heartScale.animateTo(1.0f, GlassMotion.HeartPopSpring)
            burstJob.join()
        } else {
            heartScale.animateTo(0.86f, tween(durationMillis = 75, easing = GlassMotion.MoseSnapEase))
            heartScale.animateTo(1.0f, spring(dampingRatio = 0.78f, stiffness = 520f))
        }
    }

    val boxModifier =
        modifier
            .size(size)
            .then(
                if (interactive) {
                    Modifier
                        .semantics { this.contentDescription = contentDescription }
                        .tactileClickable(pressedScale = 0.92f, haptic = true, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )

    Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
        if (burstActive) {
            Canvas(Modifier.matchParentSize()) {
                val t = burstProgress.value.coerceIn(0f, 1f)
                if (t < 0.999f) {
                    val ease = 1f - (1f - t) * (1f - t)
                    val maxRadius = (size.toPx() * 0.62f).coerceAtLeast(18.dp.toPx()).coerceAtMost(26.dp.toPx())
                    val alpha = (1f - t * t).coerceIn(0f, 1f) * 0.92f
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    for (i in HeartBurstAngles.indices) {
                        val angle = HeartBurstAngles[i]
                        val dist = maxRadius * HeartBurstDistances[i] * (0.28f + 0.72f * ease)
                        val r = HeartBurstRadii[i].dp.toPx() * (1f - 0.55f * t)
                        if (r > 0.3f) {
                            drawCircle(
                                color = HeartBurstColors[i % HeartBurstColors.size].copy(alpha = alpha),
                                radius = r,
                                center = Offset(
                                    center.x + cos(angle) * dist,
                                    center.y + sin(angle) * dist,
                                ),
                            )
                        }
                    }
                }
            }
        }
        Box(
            Modifier.graphicsLayer {
                scaleX = heartScale.value
                scaleY = heartScale.value
            },
            contentAlignment = Alignment.Center,
        ) {
            XianqiIcon(
                icon = if (liked) XIcon.HeartFilled else XIcon.HeartOutline,
                color = tint,
                size = iconSize,
                contentDescription = if (interactive) null else contentDescription,
            )
        }
    }
}

private fun toggleLike(state: LibraryState, actions: LibraryActions, track: Track, liked: Boolean) {
    val song = state.online.current
    if (song == null) actions.edit(ToggleFavorite(track.id))
    else (actions as? OnlineActions)?.saveSong(song, LIKED, liked)
}

@Composable
private fun LyricsPreviewLine(
    track: Track,
    fallbackPositionMs: Long,
    scrubPositionMs: State<Long?>,
    isOnline: Boolean,
    lyricsVisible: Boolean,
    onToggleLyrics: () -> Unit,
    actions: LibraryActions,
) {
    val lyrics = remember(track.id, track.lyrics) { LrcParser.parse(track.lyrics) }
    val positionState = rememberPlaybackPositionMs(fallbackPositionMs)
    val activeIdx by remember(lyrics, track.lyricsOffsetMs, positionState, scrubPositionMs) {
        derivedStateOf {
            if (lyrics.isSynced) {
                LrcParser.activeIndex(lyrics, scrubPositionMs.value ?: positionState.value, track.lyricsOffsetMs)
            } else {
                -1
            }
        }
    }
    val line = if (lyrics.isSynced) lyrics.lines.getOrNull(activeIdx) else null
    Text(
        when {
            line != null -> line.text
            lyrics.lines.isEmpty() && isOnline -> "暂无在线歌词"
            lyrics.lines.isEmpty() -> "歌词未关联 · 点击导入"
            else -> "点击查看歌词"
        },
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable {
                    if (!lyricsVisible && lyrics.lines.isEmpty() && !isOnline) {
                        actions.importLyrics(track.id)
                    } else {
                        onToggleLyrics()
                    }
                }.padding(top = 10.dp, bottom = 6.dp),
        color = Color.White.copy(alpha = 0.76f),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun NowPlayingSeekSection(
    songKey: Any?,
    fallbackPositionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    fgMuted: Color,
    scrubPositionMs: MutableState<Long?>,
    onSeekCommit: (Float) -> Unit,
) {
    val positionMs by rememberPlaybackPositionMs(fallbackPositionMs)
    var scrubbing by remember(songKey) { mutableStateOf(false) }
    var scrubFraction by remember(songKey) { mutableFloatStateOf(0f) }
    val safeDuration = durationMs.coerceAtLeast(1L)
    val fraction = if (scrubbing) scrubFraction else (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayPosMs = (fraction * safeDuration).toLong()
    val timeStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Column(Modifier.fillMaxWidth().graphicsLayer {}) {
        LiquidProgressSlider(
            fraction = fraction,
            enabled = durationMs > 0,
            isPlaying = isPlaying,
            accentColor = Color.White.copy(alpha = 0.92f),
            inactiveColor = Color.White.copy(alpha = 0.20f),
            height = 28.dp,
            onScrubbing = { dragging, f ->
                scrubbing = dragging
                scrubFraction = f
                scrubPositionMs.value = if (dragging) (f * safeDuration).toLong() else null
            },
            onSeekCommit = { f ->
                scrubbing = false
                scrubPositionMs.value = null
                onSeekCommit(f)
            },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(timestamp(displayPosMs), color = fgMuted, style = timeStyle)
            Text(timestamp(durationMs), color = fgMuted, style = timeStyle)
        }
    }
}

@Composable
private fun NowPlayingControlsBlock(
    showHeaderBlock: Boolean = true,
    lyricsVisible: Boolean = false,
    onToggleLyrics: (() -> Unit)? = null,
    songKey: Any?,
    songTitle: String,
    currentTrack: Track?,
    isFav: Boolean,
    state: LibraryState,
    isPlaying: Boolean,
    fg: Color,
    fgMuted: Color,
    accent: Color,
    onSeekCommit: (Float) -> Unit,
    actions: LibraryActions,
    onOpenAddToPlaylist: (Track) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEffects: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val scrubPositionMs = remember(songKey) { mutableStateOf<Long?>(null) }
    if (showHeaderBlock) {
        val subtitle =
            listOfNotNull(
                currentTrack?.artist?.ifBlank { "未知艺人" } ?: state.online.playingSource,
                currentTrack?.album?.takeIf { it.isNotBlank() },
            ).joinToString(" · ").ifBlank { "请先从曲库选择音频" }
        AnimatedContent(
            targetState = Triple(currentTrack?.id ?: 0L, songTitle, subtitle),
            transitionSpec = {
                (fadeIn(tween(260, easing = GlassMotion.MoseSlideEase)) +
                    slideInVertically(tween(280, easing = GlassMotion.MoseSlideEase)) { it / 4 }) togetherWith
                    (fadeOut(tween(150, easing = GlassMotion.MoseSnapEase)) +
                        slideOutVertically(tween(180, easing = GlassMotion.MoseSnapEase)) { -it / 6 })
            },
            label = "controlsHeaderTrack",
        ) { (_, titleText, subtitleText) ->
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    titleText,
                    color = fg,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
                Text(
                    subtitleText,
                    color = fgMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
            }
        }
    }
    when (state.stage) {
        Stage.Failed -> {
            Text(
                if (state.online.current == null) "无法播放，请检查文件和访问权限。" else "暂时无法播放，请尝试其他版本",
                color = Color(0xFFFF9AA2),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }

        Stage.Buffering -> {
            Text(
                "正在加载音频…",
                color = fgMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }

        else -> {
            Unit
        }
    }

    if (showHeaderBlock && onToggleLyrics != null && currentTrack != null) {
        LyricsPreviewLine(
            track = currentTrack,
            fallbackPositionMs = state.positionMs,
            scrubPositionMs = scrubPositionMs,
            isOnline = state.online.current != null,
            lyricsVisible = lyricsVisible,
            onToggleLyrics = onToggleLyrics,
            actions = actions,
        )
    }
    // Symmetric 5-column one-handed utility bar
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (currentTrack != null && state.online.current?.source?.builtIn != false) {
            val likeAction = { toggleLike(state, actions, currentTrack, isFav) }
            val likeTint = if (isFav) Color(0xFFFF8AA0) else fg.copy(alpha = 0.90f)
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .tactileClickable(role = Role.Button, onClick = likeAction),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                key(currentTrack.id) {
                    AnimatedHeartButton(
                        liked = isFav,
                        onClick = likeAction,
                        size = 24.dp,
                        iconSize = 21.dp,
                        activeTint = Color(0xFFFF8AA0),
                        inactiveTint = fg.copy(alpha = 0.90f),
                        contentDescription = if (isFav) "已收藏" else "收藏",
                        interactive = false,
                    )
                }
                Text(
                    if (isFav) "已收藏" else "收藏",
                    color = likeTint,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PlayerShortcut(XIcon.AddToPlaylist, "歌单", fg.copy(alpha = 0.90f), Modifier.weight(1f)) {
                val song = state.online.current
                if (song != null && actions is OnlineActions) actions.choosePlaylist(song)
                else onOpenAddToPlaylist(currentTrack)
            }
        }
        PlayerShortcut(XIcon.Equalizer, "音效", fg.copy(alpha = 0.90f), Modifier.weight(1f), onClick = onOpenEffects)
        val timerActive = state.sleepTimer.option != SleepTimerOption.Off
        PlayerShortcut(
            XIcon.Timer,
            if (timerActive) sleepTimerBadge(state.sleepTimer) else "定时",
            if (timerActive) fg else fg.copy(alpha = 0.90f),
            Modifier.weight(1f),
            tabularLabel = timerActive,
            onClick = onOpenSleepTimer,
        )
        PlayerShortcut(XIcon.QueueList, "队列", fg.copy(alpha = 0.90f), Modifier.weight(1f), onClick = onOpenQueue)
    }

    NowPlayingSeekSection(
        songKey = songKey,
        fallbackPositionMs = state.positionMs,
        durationMs = state.durationMs,
        isPlaying = isPlaying,
        fgMuted = fgMuted,
        scrubPositionMs = scrubPositionMs,
        onSeekCommit = onSeekCommit,
    )

    Spacer(Modifier.height(14.dp))
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        GlassCircleButton(
            icon = repeatIcon(state.settings.repeatMode),
            contentDescription = "循环模式：${repeatModeLabel(state.settings.repeatMode)}",
            tint = if (state.settings.repeatMode == RepeatMode.Off) fgMuted else fg,
            dark = true,
            size = 42.dp,
            iconSize = 20.dp,
            onClick = actions::cycleRepeatMode,
        )
        GlassCircleButton(
            icon = XIcon.SkipPrev,
            contentDescription = "上一首",
            tint = fg,
            dark = true,
            enabled = state.index > 0,
            size = 48.dp,
            iconSize = 23.dp,
            onClick = { actions.selectQueue(state.index - 1) },
        )
        LiquidGlassButton(
            onClick = actions::toggle,
            enabled = state.entries.isNotEmpty(),
            shape = CircleShape,
            tint = Color(0xFFF6F8FA),
            modifier = Modifier.size(66.dp),
        ) {
            XianqiIcon(
                if (state.playRequested) XIcon.Pause else XIcon.Play,
                color = Color(0xFF0B0E14),
                size = 27.dp,
                contentDescription = if (state.playRequested) "暂停" else "播放",
            )
        }
        GlassCircleButton(
            icon = XIcon.SkipNext,
            contentDescription = "下一首",
            tint = fg,
            dark = true,
            enabled = state.index < state.entries.lastIndex,
            size = 48.dp,
            iconSize = 23.dp,
            onClick = { actions.selectQueue(state.index + 1) },
        )
        GlassCircleButton(
            icon = XIcon.Shuffle,
            contentDescription = if (state.settings.shuffleEnabled) "随机播放已开启" else "随机播放已关闭",
            tint = if (state.settings.shuffleEnabled) fg else fgMuted,
            dark = true,
            size = 42.dp,
            iconSize = 20.dp,
            onClick = actions::toggleShuffle,
        )
    }
}

@Composable
private fun PlayerShortcut(
    icon: XIcon,
    label: String,
    tint: Color,
    modifier: Modifier,
    tabularLabel: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier.heightIn(min = 48.dp).tactileClickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        XianqiIcon(icon, color = tint, size = 21.dp)
        Text(
            label,
            color = tint,
            style = if (tabularLabel) {
                MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
            } else {
                MaterialTheme.typography.labelSmall
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LyricsStage(
    track: Track?,
    fallbackPositionMs: Long,
    fg: Color,
    fgMuted: Color,
    accent: Color,
    actions: LibraryActions,
) {
    if (track == null) {
        Text("暂无正在播放的曲目", color = fgMuted)
        return
    }
    val parsed = remember(track.id, track.lyrics) { LrcParser.parse(track.lyrics) }
    val positionState = rememberPlaybackPositionMs(fallbackPositionMs)
    val activeIdx by remember(parsed, track.lyricsOffsetMs, positionState) {
        derivedStateOf {
            if (parsed.isSynced) {
                LrcParser.activeIndex(parsed, positionState.value, track.lyricsOffsetMs)
            } else {
                -1
            }
        }
    }
    if (track.id < 0 && parsed.lines.isEmpty()) {
        Text("暂无在线歌词", color = fgMuted)
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(track.id, parsed, activeIdx) {
        if (parsed.lines.isNotEmpty()) listState.animateScrollToItem(activeIdx.coerceAtLeast(0))
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (parsed.lines.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    XianqiIcon(XIcon.Lyrics, color = fgMuted.copy(alpha = 0.6f), size = 40.dp)
                    Text("纯音乐或暂未关联歌词", color = fg, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "导入同名或指定 .lrc 文件后可实时滚动高亮并点击跳转",
                        color = fgMuted,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                    DarkGlassPill(onClick = { actions.importLyrics(track.id) }) {
                        XianqiIcon(XIcon.Plus, color = accent, size = 16.dp)
                        Text("导入 LRC 歌词", color = fg, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        } else {
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val fadeBrush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.12f to Color.Black,
                            0.86f to Color.Black,
                            1f to Color.Transparent,
                        )
                        onDrawWithContent {
                            drawContent()
                            drawRect(
                                brush = fadeBrush,
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding =
                        if (parsed.isSynced) {
                            PaddingValues(top = maxHeight * 0.32f, bottom = maxHeight * 0.56f)
                        } else {
                            PaddingValues(vertical = 18.dp)
                        },
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    itemsIndexed(
                        parsed.lines,
                        key = { i, line -> "$i-${line.timeMs}" },
                        contentType = { _, _ -> "lyric-line" },
                    ) { i, line ->
                        val isActive = i == activeIdx
                        val hasFocus = parsed.isSynced && activeIdx >= 0
                        val distanceNorm = if (hasFocus) (abs(i - activeIdx).toFloat() / 4f).coerceIn(0f, 1f) else 0f
                        val falloff = 1f - (1f - distanceNorm) * (1f - distanceNorm)
                        val targetScale = if (hasFocus) 1.0f - 0.10f * falloff else 0.96f
                        val targetAlpha = if (hasFocus) 1.0f - 0.74f * falloff else 0.84f
                        val lineScale = animateFloatAsState(
                            targetValue = targetScale,
                            animationSpec = tween(durationMillis = 280, easing = GlassMotion.MoseSlideEase),
                            label = "lyricScale",
                        )
                        val lineAlpha = animateFloatAsState(
                            targetValue = targetAlpha,
                            animationSpec = tween(durationMillis = 280, easing = GlassMotion.MoseSlideEase),
                            label = "lyricAlpha",
                        )
                        Text(
                            line.text,
                            color = if (isActive) fg else fgMuted,
                            fontSize = if (isActive) 22.sp else 17.sp,
                            lineHeight = if (isActive) 30.sp else 24.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = lineScale.value
                                        scaleY = lineScale.value
                                        alpha = lineAlpha.value
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .tactileClickable(enabled = parsed.isSynced, pressedScale = 0.97f, haptic = true) {
                                        actions.seek((line.timeMs - parsed.offsetMs - track.lyricsOffsetMs).coerceAtLeast(0L))
                                    }.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (track.id >= 0) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (parsed.isSynced) {
                        DarkGlassPill(onClick = { actions.edit(UpdateLyricsOffset(track.id, track.lyricsOffsetMs - 500L)) }) {
                            Text("-0.5s", color = fg, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
                        }
                        Text(
                            "偏移 ${track.lyricsOffsetMs / 1000.0}s",
                            color = fgMuted,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        )
                        DarkGlassPill(onClick = { actions.edit(UpdateLyricsOffset(track.id, track.lyricsOffsetMs + 500L)) }) {
                            Text("+0.5s", color = fg, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
                        }
                    }
                    DarkGlassPill(onClick = { actions.importLyrics(track.id) }) {
                        Text("更换歌词", color = accent, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackDetailsCard(
    track: Track?,
    library: com.xianqi.music.library.Library,
    state: LibraryState,
    fg: Color,
    fgMuted: Color,
) {
    if (track == null) {
        Text("暂无详情", color = fgMuted)
        return
    }
    val containedIn = library.playlists.filter { pl -> pl.items.any { it.trackId == track.id } }
    GlassSurface(
        shape = RoundedCornerShape(24.dp),
        variant = GlassVariant.Clear,
        elevation = 10.dp,
        liquid = true,
        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("音频信息", color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            DetailRow("标题", displayTitle(track), fg, fgMuted)
            DetailRow("艺人", track.artist.ifBlank { "未知艺人" }, fg, fgMuted)
            DetailRow("专辑", track.album.ifBlank { "未填写" }, fg, fgMuted)
            DetailRow(if (track.id < 0) "音源" else "文件", track.filename, fg, fgMuted)
            DetailRow("时长", timestamp(state.durationMs), fg, fgMuted, tabular = true)
            if (track.id >= 0) DetailRow("已播", "${track.playCount} 次", fg, fgMuted, tabular = true)
            DetailRow("音效", "${state.settings.eqPreset.label} · ${formatSpeed(state.settings.playbackSpeed)}", fg, fgMuted, tabular = true)
            if (track.id >= 0) DetailRow("歌单", if (containedIn.isEmpty()) "未加入歌单" else containedIn.joinToString("、") { it.name }, fg, fgMuted)
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    fg: Color,
    fgMuted: Color,
    tabular: Boolean = false,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = fgMuted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            color = fg,
            style = if (tabular) {
                MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
            } else {
                MaterialTheme.typography.bodySmall
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DarkGlassPill(
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    LiquidGlassButton(
        onClick = onClick,
        shape = CapsuleShape,
        dark = true,
        modifier = Modifier.height(34.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            content = content,
        )
    }
}

internal fun repeatIcon(mode: RepeatMode): XIcon =
    when (mode) {
        RepeatMode.Off -> XIcon.RepeatOff
        RepeatMode.All -> XIcon.RepeatAll
        RepeatMode.One -> XIcon.RepeatOne
    }
