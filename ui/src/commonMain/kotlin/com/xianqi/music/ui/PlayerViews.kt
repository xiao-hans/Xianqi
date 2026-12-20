package com.xianqi.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassVariant
import com.xianqi.music.ui.glass.LiquidGlassButton
import com.xianqi.music.ui.glass.LiquidProgressSlider
import com.xianqi.music.ui.glass.LocalBackdrop
import com.xianqi.music.ui.glass.LocalGlassInSampledContent
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable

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
) {
    val song = state.entries.getOrNull(state.index) ?: return
    val currentTrack = state.online.track ?: state.currentTrackId?.let { state.library.track(it) }
    val isFav = state.online.current?.let(state.online.shelf::contains) ?: (currentTrack != null && currentTrack.id in state.library.favoriteIds)
    var scrubbing by remember(song.id) { mutableStateOf(false) }
    var scrubFraction by remember(song.id) { mutableFloatStateOf(0f) }
    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val fraction = if (scrubbing) scrubFraction else (state.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayPosMs = (fraction * safeDuration).toLong()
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
                    GlassCircleButton(
                        icon = if (isFav) XIcon.HeartFilled else XIcon.HeartOutline,
                        contentDescription = if (isFav) "取消收藏" else "收藏",
                        tint = if (isFav) XianqiHeartRed else Palette.TextSecondary,
                        size = 36.dp,
                        iconSize = 18.dp,
                        onClick = { toggleLike(state, actions, currentTrack, isFav) },
                    )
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
                Row(
                    Modifier.fillMaxWidth().height(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        timestamp(displayPosMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.TextSecondary,
                    )
                    LiquidProgressSlider(
                        fraction = fraction,
                        enabled = state.durationMs > 0,
                        isPlaying = isPlaying,
                        accentColor = Palette.Brand,
                        inactiveColor = Palette.TextSecondary.copy(alpha = 0.25f),
                        height = 20.dp,
                        onScrubbing = { drag, f ->
                            scrubbing = drag
                            scrubFraction = f
                        },
                        onSeekCommit = { f ->
                            actions.seek((f * safeDuration).toLong())
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        timestamp(state.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.TextSecondary,
                    )
                }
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
internal fun CompactMiniPlayer(
    state: LibraryState,
    actions: LibraryActions,
    coverBitmap: (Long) -> ImageBitmap?,
    onExpand: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val song = state.entries.getOrNull(state.index) ?: return
    val currentTrack = state.online.track ?: state.currentTrackId?.let { state.library.track(it) }
    val progress =
        if (state.durationMs > 0) {
            (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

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
                .height(58.dp)
                .tactileClickable(pressedScale = 0.98f, haptic = true, onClick = onExpand),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .clip(CapsuleShape)
                    .background(Palette.Brand),
            )
            Row(
                Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TrackArtwork(
                    trackId = currentTrack?.id ?: 0L,
                    title = currentTrack?.let(::displayTitle) ?: song.title,
                    bitmap = state.online.cover ?: currentTrack?.takeIf { it.id >= 0 }?.let { coverBitmap(it.id) },
                    modifier = Modifier.size(42.dp),
                    cornerRadius = 21.dp,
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
                        "${currentTrack?.artist?.ifBlank { "本地音频" } ?: state.online.playingSource ?: "本地音频"} · ${timestamp(state.positionMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LiquidGlassButton(
                    onClick = actions::toggle,
                    shape = CircleShape,
                    tint = Palette.Brand,
                    modifier = Modifier.size(38.dp),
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
                    size = 38.dp,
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
    val ambientTop by animateColorAsState(lerp(style.primary, Color(0xFF0B0E14), 0.56f), tween(500), label = "ambTop")
    val ambientMid by animateColorAsState(lerp(style.secondary, Color(0xFF090B10), 0.74f), tween(500), label = "ambMid")
    val ambientBottom = Color(0xFF07090D)
    var viewMode by remember { mutableStateOf(NowPlayingView.Vinyl) }
    var scrubbing by remember(song?.id) { mutableStateOf(false) }
    var scrubFraction by remember(song?.id) { mutableFloatStateOf(0f) }
    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val fraction = if (scrubbing) scrubFraction else (state.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayPosMs = (fraction * safeDuration).toLong()
    val isPlaying = state.playRequested && state.stage == Stage.Playing

    var showCover by remember { mutableStateOf(true) }
    val glow by animateColorAsState(
        style.glow.copy(alpha = if (isPlaying) 0.16f else 0.08f),
        tween(800),
        label = "coverGlow",
    )
    val stageBackdrop =
        rememberCanvasBackdrop {
            drawRect(ambientBottom)
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(ambientTop, ambientMid.copy(alpha = 0.80f), ambientBottom),
                ),
            )
            drawRect(
                Brush.radialGradient(
                    colors = listOf(glow, Color.Transparent),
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
                .background(ambientBottom)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(ambientTop, ambientMid.copy(alpha = 0.82f), ambientBottom),
                    ),
                ).background(Brush.radialGradient(listOf(glow, Color.Transparent)))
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
                        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            NowPlayingView.entries.forEach { mode ->
                                val selected = viewMode == mode
                                Box(
                                    Modifier
                                        .clip(CapsuleShape)
                                        .background(if (selected) Color.White.copy(alpha = 0.24f) else Color.Transparent)
                                        .tactileClickable(pressedScale = 0.94f, haptic = true) {
                                            viewMode = mode
                                        }.padding(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        if (!isWide && mode == NowPlayingView.Vinyl && showCover) "封面" else mode.label,
                                        color = if (selected) fg else fgMuted,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                    if (state.online.current != null && actions is OnlineActions) {
                        GlassCircleButton(
                            icon = XIcon.SwitchSource,
                            contentDescription = "换源",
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
                                        modifier = Modifier.size(320.dp),
                                    )
                                }

                                NowPlayingView.Lyrics -> {
                                    LyricsStage(
                                        track = currentTrack,
                                        positionMs = state.positionMs,
                                        fg = fg,
                                        fgMuted = fgMuted,
                                        accent = accent,
                                        actions = actions,
                                    )
                                }

                                NowPlayingView.Details -> {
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
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            NowPlayingControlsBlock(
                                songTitle = currentTrack?.let(::displayTitle) ?: song?.title ?: "当前没有播放曲目",
                                currentTrack = currentTrack,
                                isFav = isFav,
                                state = state,
                                fraction = fraction,
                                displayPosMs = displayPosMs,
                                isPlaying = isPlaying,
                                fg = fg,
                                fgMuted = fgMuted,
                                accent = accent,
                                onScrubbing = { d, f ->
                                    scrubbing = d
                                    scrubFraction = f
                                },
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
                            // Centered minimal header above immersive lyrics
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { viewMode = NowPlayingView.Vinyl }
                                    .padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    activeTitle,
                                    color = fg,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOfNotNull(
                                        currentTrack?.artist?.ifBlank { "未知艺人" } ?: state.online.playingSource,
                                        state.online.current?.source?.label,
                                    ).joinToString(" · ").ifBlank { "本地音频" },
                                    color = fgMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            when (viewMode) {
                                NowPlayingView.Vinyl -> {
                                    val artwork =
                                        Modifier
                                            .fillMaxWidth(0.84f)
                                            .sizeIn(maxWidth = 304.dp, maxHeight = 304.dp)
                                            .aspectRatio(1f)
                                            .clickable(
                                                onClickLabel = if (showCover) "切换到黑胶" else "查看专辑封面",
                                            ) { showCover = !showCover }
                                            .trackSwipe(state, actions)
                                    if (showCover) {
                                        TrackArtwork(
                                            trackId = currentTrack?.id ?: 0L,
                                            title = activeTitle,
                                            bitmap = activeBitmap,
                                            modifier = artwork.shadow(24.dp, RoundedCornerShape(22.dp)),
                                            cornerRadius = 22.dp,
                                        )
                                    } else {
                                        RotatingVinylDisc(
                                            trackId = currentTrack?.id ?: 0L,
                                            title = activeTitle,
                                            bitmap = activeBitmap,
                                            isPlaying = isPlaying,
                                            modifier = artwork,
                                        )
                                    }
                                }

                                NowPlayingView.Lyrics -> {
                                    LyricsStage(
                                        track = currentTrack,
                                        positionMs = state.positionMs,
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
                            songTitle = activeTitle,
                            currentTrack = currentTrack,
                            isFav = isFav,
                            state = state,
                            fraction = fraction,
                            displayPosMs = displayPosMs,
                            isPlaying = isPlaying,
                            fg = fg,
                            fgMuted = fgMuted,
                            accent = accent,
                            onScrubbing = { d, f ->
                                scrubbing = d
                                scrubFraction = f
                            },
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
): Modifier =
    pointerInput(state.entries.getOrNull(state.index)?.id, state.index, state.entries.size, actions) {
        if (state.entries.size < 2) return@pointerInput
        val threshold = 48.dp.toPx()
        var distance = 0f
        detectVerticalDragGestures(
            onDragStart = { distance = 0f },
            onVerticalDrag = { _, dy -> distance += dy },
            onDragEnd = {
                val target =
                    when {
                        distance < -threshold -> state.index + 1
                        distance > threshold -> state.index - 1
                        else -> return@detectVerticalDragGestures
                    }
                if (target in state.entries.indices) actions.selectQueue(target)
            },
        )
    }

private fun toggleLike(state: LibraryState, actions: LibraryActions, track: Track, liked: Boolean) {
    val song = state.online.current
    if (song == null) actions.edit(ToggleFavorite(track.id))
    else (actions as? OnlineActions)?.saveSong(song, LIKED, liked)
}

@Composable
private fun NowPlayingControlsBlock(
    showHeaderBlock: Boolean = true,
    lyricsVisible: Boolean = false,
    onToggleLyrics: (() -> Unit)? = null,
    songTitle: String,
    currentTrack: Track?,
    isFav: Boolean,
    state: LibraryState,
    fraction: Float,
    displayPosMs: Long,
    isPlaying: Boolean,
    fg: Color,
    fgMuted: Color,
    accent: Color,
    onScrubbing: (Boolean, Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    actions: LibraryActions,
    onOpenAddToPlaylist: (Track) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEffects: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    if (showHeaderBlock) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                songTitle,
                color = fg,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Text(
                listOfNotNull(
                    currentTrack?.artist?.ifBlank { "未知艺人" } ?: state.online.playingSource,
                    state.online.current?.source?.label ?: currentTrack?.album?.takeIf { it.isNotBlank() },
                ).joinToString(" · ").ifBlank { "请先从曲库选择音频" },
                color = fgMuted,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
    }
    when (state.stage) {
        Stage.Failed -> {
            Text(
                if (state.online.current == null) "无法播放，请检查文件和访问权限。" else "当前来源不可用，请尝试其他版本",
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
        val lyrics = remember(currentTrack.lyrics) { LrcParser.parse(currentTrack.lyrics) }
        val line =
            if (lyrics.isSynced) {
                lyrics.lines.getOrNull(LrcParser.activeIndex(lyrics, displayPosMs, currentTrack.lyricsOffsetMs))
            } else {
                null
            }
        Text(
            when {
                line != null -> line.text
                lyrics.lines.isEmpty() && state.online.current != null -> "暂无在线歌词"
                lyrics.lines.isEmpty() -> "歌词未关联 · 点击导入"
                else -> "点击查看歌词"
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (!lyricsVisible && lyrics.lines.isEmpty() && state.online.current == null) {
                            actions.importLyrics(currentTrack.id)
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
    // Symmetric 5-column one-handed utility bar
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (currentTrack != null && state.online.current?.source?.builtIn != false) {
            PlayerShortcut(
                if (isFav) XIcon.HeartFilled else XIcon.HeartOutline,
                if (isFav) "已收藏" else "收藏",
                if (isFav) Color(0xFFFF8AA0) else fg.copy(alpha = 0.90f),
                Modifier.weight(1f),
            ) { toggleLike(state, actions, currentTrack, isFav) }
            PlayerShortcut(XIcon.AddToPlaylist, "歌单", fg.copy(alpha = 0.90f), Modifier.weight(1f)) {
                val song = state.online.current
                if (song != null && actions is OnlineActions) actions.choosePlaylist(song)
                else onOpenAddToPlaylist(currentTrack)
            }
        }
        PlayerShortcut(XIcon.Equalizer, "音效", fg.copy(alpha = 0.90f), Modifier.weight(1f), onOpenEffects)
        val timerActive = state.sleepTimer.option != SleepTimerOption.Off
        PlayerShortcut(
            XIcon.Timer,
            if (timerActive) sleepTimerBadge(state.sleepTimer) else "定时",
            if (timerActive) fg else fg.copy(alpha = 0.90f),
            Modifier.weight(1f),
            onOpenSleepTimer,
        )
        PlayerShortcut(XIcon.QueueList, "队列", fg.copy(alpha = 0.90f), Modifier.weight(1f), onOpenQueue)
    }

    LiquidProgressSlider(
        fraction = fraction,
        enabled = state.durationMs > 0,
        isPlaying = isPlaying,
        accentColor = Color.White.copy(alpha = 0.92f),
        inactiveColor = Color.White.copy(alpha = 0.20f),
        height = 28.dp,
        onScrubbing = onScrubbing,
        onSeekCommit = onSeekCommit,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(timestamp(displayPosMs), color = fgMuted, style = MaterialTheme.typography.labelSmall)
        Text(timestamp(state.durationMs), color = fgMuted, style = MaterialTheme.typography.labelSmall)
    }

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
    onClick: () -> Unit,
) {
    Column(
        modifier.heightIn(min = 48.dp).tactileClickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        XianqiIcon(icon, color = tint, size = 21.dp)
        Text(label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LyricsStage(
    track: Track?,
    positionMs: Long,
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
    val activeIdx = if (parsed.isSynced) LrcParser.activeIndex(parsed, positionMs, track.lyricsOffsetMs) else -1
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
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.12f to Color.Black,
                                0.86f to Color.Black,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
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
                    itemsIndexed(parsed.lines, key = { i, line -> "$i-${line.timeMs}" }) { i, line ->
                        val isActive = i == activeIdx
                        Text(
                            line.text,
                            color = if (isActive) fg else fgMuted.copy(alpha = 0.48f),
                            fontSize = if (isActive) 22.sp else 16.sp,
                            lineHeight = if (isActive) 30.sp else 23.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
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
                            Text("-0.5s", color = fg, style = MaterialTheme.typography.labelSmall)
                        }
                        Text("偏移 ${track.lyricsOffsetMs / 1000.0}s", color = fgMuted, style = MaterialTheme.typography.labelSmall)
                        DarkGlassPill(onClick = { actions.edit(UpdateLyricsOffset(track.id, track.lyricsOffsetMs + 500L)) }) {
                            Text("+0.5s", color = fg, style = MaterialTheme.typography.labelSmall)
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
            DetailRow("时长", timestamp(state.durationMs), fg, fgMuted)
            if (track.id >= 0) DetailRow("已播", "${track.playCount} 次", fg, fgMuted)
            DetailRow("音效", "${state.settings.eqPreset.label} · ${formatSpeed(state.settings.playbackSpeed)}", fg, fgMuted)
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
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = fgMuted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
        Text(value, color = fg, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
