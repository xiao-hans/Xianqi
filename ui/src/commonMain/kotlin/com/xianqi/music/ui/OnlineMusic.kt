package com.xianqi.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.library.Track
import com.xianqi.music.ui.glass.CapsuleShape
import com.xianqi.music.ui.glass.GlassActionButton
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassCircleButton
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassTextField
import com.xianqi.music.ui.glass.LiquidGlassButton
import com.xianqi.music.ui.glass.LiquidModalContainer
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable

typealias MusicSource = com.xianqi.music.search.MusicSource
typealias OnlineSong = com.xianqi.music.search.OnlineSong

private val TrackRowShape = RoundedCornerShape(18.dp)

enum class Chart(val label: String, val subtitle: String, val shortTag: String, val description: String) {
    Mix("今日推荐", "为你精选的歌曲", "MIX", "每日精选"),
    Hot("热歌榜", "热门单曲", "TOP", "热门单曲"),
    New("新歌榜", "近期上线新声", "NEW", "近期新歌"),
    Trending("趋势榜", "独立音乐人热门歌曲", "HOT", "独立音乐"),
}

const val LIKED = "我喜欢"
const val LIKED_DISPLAY_NAME = "我喜欢的音乐"

@Immutable
data class OnlineShelf(val lists: Map<String, List<OnlineSong>> = emptyMap()) {
    val likedSongs: List<OnlineSong> get() = lists[LIKED].orEmpty()
    val customPlaylistNames: List<String> get() = lists.keys.filterNot { it == LIKED }
    fun contains(song: OnlineSong) = likedSongs.any { it.key == song.key }
}

@Immutable
data class OnlineState(
    val source: MusicSource = MusicSource.All,
    val endpoint: String = "",
    val query: String = "",
    val recentQueries: List<String> = emptyList(),
    // Discover (今日推荐)
    val mixSongs: List<OnlineSong> = emptyList(),
    val mixBusy: Boolean = false,
    val mixMessage: String = "",
    val mixFailed: Boolean = false,
    // Chart Detail (热歌榜 / 新歌榜 / 趋势榜)
    val chart: Chart? = null,
    val chartSongs: List<OnlineSong> = emptyList(),
    val chartBusy: Boolean = false,
    val chartMessage: String = "",
    // Search
    val searchSongs: List<OnlineSong> = emptyList(),
    val searchBusy: Boolean = false,
    val searchMessage: String = "",
    val searchedQuery: String = "",
    // Alternatives modal
    val switching: Boolean = false,
    val alternativesQuery: String = "",
    val alternativesSongs: List<OnlineSong> = emptyList(),
    val alternativesBusy: Boolean = false,
    val alternativesMessage: String = "",
    // Shelf & active stream
    val editing: OnlineSong? = null,
    val shelf: OnlineShelf = OnlineShelf(),
    val current: OnlineSong? = null,
    val track: Track? = null,
    val cover: ImageBitmap? = null,
    val playingSource: String? = null,
)

interface SearchActions {
    fun updateOnlineQuery(query: String)
    fun searchOnline(queryOverride: String? = null)
    fun clearRecentQueries()
}

interface OnlineActions : SearchActions {
    fun configure(source: MusicSource, endpoint: String? = null)
    fun loadDiscover(force: Boolean = false)
    fun loadChart(chart: Chart)
    fun playOnlineQueue(songs: List<OnlineSong>, startIndex: Int)
    fun shuffleOnlineQueue(songs: List<OnlineSong>)
    fun replaceWithAlternative(song: OnlineSong)
    fun cachedThumbnail(song: OnlineSong): ImageBitmap? = null
    suspend fun thumbnail(song: OnlineSong): ImageBitmap?
    fun choosePlaylist(song: OnlineSong?)
    fun createOnlinePlaylist(name: String)
    fun deleteOnlinePlaylist(name: String)
    fun saveSong(song: OnlineSong, name: String, remove: Boolean = false)
    fun alternatives()
    fun dismissAlternatives()
}

fun OnlineState.withQueryDraft(query: String): OnlineState = copy(
    query = query,
    searchSongs = emptyList(),
    searchBusy = false,
    searchMessage = "",
    searchedQuery = "",
)

fun OnlineState.withSearchRejected(query: String, searchedQuery: String, message: String): OnlineState = copy(
    query = query,
    searchedQuery = searchedQuery,
    searchSongs = emptyList(),
    searchBusy = false,
    searchMessage = message,
)

internal fun shouldAutoLoadDiscover(state: LibraryState): Boolean {
    val online = state.online
    return state.ready && online.mixSongs.isEmpty() && !online.mixBusy &&
        !online.mixFailed && online.mixMessage.isBlank()
}

internal fun isOnlineSearchPending(online: OnlineState): Boolean =
    online.query.isNotBlank() && online.query.trim() != online.searchedQuery &&
        !online.searchBusy && online.searchSongs.isEmpty()

internal fun chartGradient(chart: Chart): List<Color> = when (chart) {
    Chart.Hot -> listOf(Color(0xFF28131A), Color(0xFF472028), Color(0xFF64312C))
    Chart.New -> listOf(Color(0xFF0E211D), Color(0xFF173A32), Color(0xFF225447))
    Chart.Trending -> listOf(Color(0xFF14182D), Color(0xFF24234A), Color(0xFF393066))
    Chart.Mix -> listOf(Color(0xFF111C28), Color(0xFF1A3142), Color(0xFF24495E))
}

internal fun onlinePlaylistNameError(shelf: OnlineShelf, input: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return "请输入歌单名称"
    if (trimmed.length > 40) return "名称不能超过 40 个字符"
    if (trimmed == LIKED || trimmed == LIKED_DISPLAY_NAME ||
        shelf.lists.keys.any { it.equals(trimmed, ignoreCase = true) }
    ) return "歌单名称已存在"
    return null
}

private fun chartAccentColor(chart: Chart, isDark: Boolean): Color = when (chart) {
    Chart.Hot -> if (isDark) Color(0xFFFF8FA0) else Color(0xFFB02E44)
    Chart.New -> if (isDark) Color(0xFF5CE0BC) else Color(0xFF0F6F58)
    Chart.Trending -> if (isDark) Color(0xFFB0A4FF) else Color(0xFF5040C4)
    Chart.Mix -> if (isDark) Color(0xFF7BC8F0) else Color(0xFF1F638A)
}

/** Shared symmetric 3-column chart card grid used by Discover and Search. */
@Composable
internal fun SymmetricChartGrid(onOpenChart: (Chart) -> Unit) {
    val isDark = Palette.IsDark
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        listOf(Chart.Hot, Chart.New, Chart.Trending).forEach { chart ->
            val accent = chartAccentColor(chart, isDark)
            val washStart = accent.copy(alpha = if (isDark) 0.16f else 0.10f)
            val washEnd = accent.copy(alpha = if (isDark) 0.03f else 0.01f)
            GlassSurface(
                shape = RoundedCornerShape(18.dp),
                liquid = false,
                elevation = 2.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(98.dp)
                    .tactileClickable(pressedScale = 0.96f, haptic = true) { onOpenChart(chart) },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(washStart, washEnd),
                                start = Offset.Zero,
                                end = Offset(320f, 320f),
                            ),
                        ),
                ) {
                    Canvas(Modifier.matchParentSize()) {
                        val center = Offset(size.width * 0.92f, size.height * 0.14f)
                        val stroke = Stroke(width = 1.dp.toPx())
                        drawCircle(
                            color = accent.copy(alpha = if (isDark) 0.13f else 0.10f),
                            radius = size.minDimension * 0.34f,
                            center = center,
                            style = stroke,
                        )
                        drawCircle(
                            color = accent.copy(alpha = if (isDark) 0.08f else 0.06f),
                            radius = size.minDimension * 0.54f,
                            center = center,
                            style = stroke,
                        )
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 11.dp, vertical = 11.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Text(
                                text = chart.shortTag,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp,
                                    fontFeatureSettings = "tnum",
                                ),
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = chart.label,
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                                fontWeight = FontWeight.Bold,
                                color = Palette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = chart.description,
                                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 15.sp),
                                color = Palette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun formattedSongTitle(title: String, alias: String, aliasColor: Color): AnnotatedString {
    val clean = alias.trim()
    if (clean.isEmpty() || clean.equals(title.trim(), ignoreCase = true)) {
        return AnnotatedString(title)
    }
    return buildAnnotatedString {
        append(title)
        append(' ')
        withStyle(SpanStyle(color = aliasColor, fontWeight = FontWeight.Normal)) {
            append('(')
            append(clean)
            append(')')
        }
    }
}

@Composable
internal fun OnlineTrackRow(
    song: OnlineSong,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isLiked: Boolean,
    actions: OnlineActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    showDivider: Boolean = true,
    onRemove: (() -> Unit)? = null,
    currentCover: ImageBitmap? = null,
) {
    val thumbnail by produceState<ImageBitmap?>(actions.cachedThumbnail(song), song.key) {
        if (value == null) value = actions.thumbnail(song)
    }
    val resolvedBitmap = if (isCurrent && currentCover != null) currentCover else thumbnail
    val subtitleText = song.artist.ifBlank { "未知艺人" }

    val rowShape = TrackRowShape
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(if (isCurrent) Palette.AccentSoft else Color.Transparent)
                .then(
                    if (isCurrent) {
                        Modifier.border(
                            width = 0.75.dp,
                            color = Palette.Brand.copy(alpha = if (Palette.IsDark) 0.34f else 0.22f),
                            shape = rowShape,
                        )
                    } else {
                        Modifier
                    },
                )
                .tactileClickable(pressedScale = 0.985f, haptic = true, onClick = onClick)
                .padding(vertical = 8.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (rank != null) {
                Text(
                    text = rank.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                    color = if (rank <= 3) Palette.Brand else Palette.TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(26.dp),
                )
            }

            Box(Modifier.size(50.dp)) {
                TrackArtwork(
                    trackId = song.key.hashCode().toLong(),
                    title = song.title,
                    bitmap = resolvedBitmap,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 10.dp,
                )
                if (isCurrent && isPlaying) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xB8000000))
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                    ) {
                        PlayingEqualizerBars(isPlaying = true, color = Color.White, modifier = Modifier.size(12.dp))
                    }
                }
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val aliasColor = Palette.TextSecondary
                val displayTitle = remember(song.title, song.alias, aliasColor) {
                    formattedSongTitle(song.title, song.alias, aliasColor)
                }
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) Palette.Brand else Palette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (onRemove != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .tactileClickable(pressedScale = 0.88f, haptic = true, onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    XianqiIcon(
                        XIcon.Close,
                        color = Palette.TextSecondary,
                        size = 18.dp,
                        contentDescription = "移除",
                    )
                }
            } else if (song.source.builtIn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .tactileClickable(pressedScale = 0.88f, haptic = true) {
                                actions.saveSong(song, LIKED, isLiked)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(
                            if (isLiked) XIcon.HeartFilled else XIcon.HeartOutline,
                            color = if (isLiked) XianqiHeartRed else Palette.TextSecondary.copy(alpha = 0.85f),
                            size = 18.dp,
                            contentDescription = if (isLiked) "取消收藏" else "收藏",
                        )
                    }
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .tactileClickable(pressedScale = 0.88f, haptic = true) {
                                actions.choosePlaylist(song)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(
                            XIcon.AddToPlaylist,
                            color = Palette.TextSecondary.copy(alpha = 0.85f),
                            size = 18.dp,
                            contentDescription = "加入歌单",
                        )
                    }
                }
            } else {
                Text(
                    text = if (song.source == MusicSource.Youtube) "外部打开" else "播放",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.Brand,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = if (rank != null) 106.dp else 68.dp),
                thickness = 0.5.dp,
                color = Palette.Divider.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
internal fun TrackRowSkeleton(modifier: Modifier = Modifier) {
    val fill = Palette.TextSecondary.copy(alpha = if (Palette.IsDark) 0.14f else 0.10f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).background(fill))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(0.58f).height(13.dp).clip(RoundedCornerShape(6.dp)).background(fill))
            Box(Modifier.fillMaxWidth(0.36f).height(11.dp).clip(RoundedCornerShape(5.dp)).background(fill))
        }
    }
}

@Composable
internal fun OnlineChartDetailView(
    chart: Chart,
    state: OnlineState,
    isPlaying: Boolean,
    actions: OnlineActions,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
) {
    val gradient = chartGradient(chart)
    val songs = state.chartSongs
    val leadSong = songs.firstOrNull()
    val leadCover by produceState<ImageBitmap?>(leadSong?.let(actions::cachedThumbnail), leadSong?.key) {
        if (value == null) value = leadSong?.let { actions.thumbnail(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item("chart-header", contentType = "chart-header") {
            val headerShape = RoundedCornerShape(24.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(headerShape)
                    .background(Brush.linearGradient(gradient))
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f)),
                        ),
                        shape = headerShape,
                    ),
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val radius = size.height * 0.52f
                    val centerY = size.height * 0.30f
                    listOf(size.width * 0.18f, size.width * 0.82f).forEach { centerX ->
                        drawCircle(
                            color = Color.White.copy(alpha = 0.06f),
                            radius = radius,
                            center = Offset(centerX, centerY),
                            style = Stroke(width = 2f),
                        )
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = chart.label,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (songs.isEmpty()) chart.subtitle else "${chart.subtitle} · ${songs.size} 首",
                                color = Color.White.copy(alpha = 0.82f),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (leadSong != null) {
                            TrackArtwork(
                                trackId = leadSong.key.hashCode().toLong(),
                                title = leadSong.title,
                                bitmap = leadCover,
                                modifier = Modifier.size(68.dp),
                                cornerRadius = 10.dp,
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiquidGlassButton(onClick = onBack, dark = true, modifier = Modifier.height(38.dp)) {
                                Text(
                                    "返回",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                )
                            }
                            LiquidGlassButton(
                                onClick = { actions.playOnlineQueue(songs, 0) },
                                enabled = songs.isNotEmpty(),
                                tint = Color.White,
                                modifier = Modifier.height(38.dp),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    XianqiIcon(XIcon.Play, color = Color(0xFF0E1726), size = 13.dp)
                                    Text(
                                        "播放全部",
                                        color = Color(0xFF0E1726),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassCircleButton(
                                icon = XIcon.Shuffle,
                                contentDescription = "随机播放",
                                dark = true,
                                tint = Color.White,
                                enabled = songs.isNotEmpty(),
                                size = 38.dp,
                                iconSize = 18.dp,
                                onClick = { actions.shuffleOnlineQueue(songs) },
                            )
                            GlassCircleButton(
                                icon = XIcon.RepeatAll,
                                contentDescription = "刷新榜单",
                                dark = true,
                                tint = Color.White,
                                size = 38.dp,
                                iconSize = 17.dp,
                                onClick = { actions.loadChart(chart) },
                            )
                        }
                    }
                }
            }
        }

        if (state.chartBusy && songs.isEmpty()) {
            items(6, key = { "chart-skel-$it" }, contentType = { "skeleton" }) { TrackRowSkeleton() }
        } else if (songs.isEmpty()) {
            item("chart-empty", contentType = "empty") {
                GlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    liquid = false,
                    elevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            state.chartMessage.ifBlank { "暂未获取到榜单内容" },
                            color = Palette.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        GlassActionButton(
                            text = "重新加载",
                            height = 38.dp,
                            onClick = { actions.loadChart(chart) },
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                songs,
                key = { _, song -> "chart-${song.key}" },
                contentType = { _, _ -> "online-track" },
            ) { idx, song ->
                val isCurrent = song.key == state.current?.key
                OnlineTrackRow(
                    song = song,
                    rank = idx + 1,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && isPlaying,
                    isLiked = state.shelf.contains(song),
                    actions = actions,
                    showDivider = idx < songs.lastIndex,
                    currentCover = if (isCurrent) state.cover else null,
                    onClick = { actions.playOnlineQueue(songs, idx) },
                )
            }
        }
    }
}

@Composable
internal fun OnlinePlaylistDetailView(
    name: String,
    state: OnlineState,
    isPlaying: Boolean,
    actions: OnlineActions,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onDiscover: () -> Unit,
) {
    val isLikedList = name == LIKED
    val songs = state.shelf.lists[name].orEmpty()
    val leadSong = songs.firstOrNull()
    val leadCover by produceState<ImageBitmap?>(leadSong?.let(actions::cachedThumbnail), leadSong?.key) {
        if (value == null) value = leadSong?.let { actions.thumbnail(it) }
    }
    val style = coverStyleFor(name.hashCode().toLong(), name)
    val gradient = if (isLikedList) {
        listOf(Color(0xFF3A1422), Color(0xFF5E2034), Color(0xFF7D2E46))
    } else {
        listOf(style.primary, style.secondary)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item("online-pl-header", contentType = "playlist-header") {
            val headerShape = RoundedCornerShape(24.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(headerShape)
                    .background(Brush.linearGradient(gradient))
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f)),
                        ),
                        shape = headerShape,
                    )
                    .padding(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (leadSong != null) {
                            TrackArtwork(
                                trackId = leadSong.key.hashCode().toLong(),
                                title = name,
                                bitmap = leadCover,
                                modifier = Modifier.size(80.dp),
                                cornerRadius = 10.dp,
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(80.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                XianqiIcon(
                                    if (isLikedList) XIcon.HeartFilled else XIcon.Playlist,
                                    color = Color.White,
                                    size = 30.dp,
                                )
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isLikedList) LIKED_DISPLAY_NAME else name,
                                color = Color.White,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${if (isLikedList) "在线红心收藏" else "自建在线歌单"} · ${songs.size} 首",
                                color = Color.White.copy(alpha = 0.82f),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            LiquidGlassButton(onClick = onBack, dark = true, modifier = Modifier.height(38.dp)) {
                                Text(
                                    "返回",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                )
                            }
                            LiquidGlassButton(
                                onClick = { actions.playOnlineQueue(songs, 0) },
                                enabled = songs.isNotEmpty(),
                                tint = Color.White,
                                modifier = Modifier.height(38.dp),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    XianqiIcon(XIcon.Play, color = Color(0xFF0E1726), size = 13.dp)
                                    Text(
                                        "播放全部",
                                        color = Color(0xFF0E1726),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassCircleButton(
                                icon = XIcon.Shuffle,
                                contentDescription = "随机播放",
                                dark = true,
                                tint = Color.White,
                                enabled = songs.isNotEmpty(),
                                size = 38.dp,
                                iconSize = 18.dp,
                                onClick = { actions.shuffleOnlineQueue(songs) },
                            )
                            if (!isLikedList) {
                                GlassCircleButton(
                                    icon = XIcon.Trash,
                                    contentDescription = "删除歌单",
                                    dark = true,
                                    tint = Color.White,
                                    size = 38.dp,
                                    iconSize = 17.dp,
                                    onClick = onDelete,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            item("online-pl-empty", contentType = "empty") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    XianqiIcon(
                        if (isLikedList) XIcon.HeartOutline else XIcon.Playlist,
                        color = Palette.TextSecondary.copy(alpha = 0.55f),
                        size = 40.dp,
                    )
                    Text(
                        if (isLikedList) "还没有红心歌曲" else "歌单还是空的",
                        style = MaterialTheme.typography.titleMedium,
                        color = Palette.TextPrimary,
                    )
                    Text(
                        "在发现或搜索页点心形或加入歌单即可收藏",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextSecondary,
                    )
                    GlassActionButton(text = "去发现好歌", height = 38.dp, onClick = onDiscover)
                }
            }
        } else {
            itemsIndexed(
                songs,
                key = { _, song -> "pl-${song.key}" },
                contentType = { _, _ -> "online-track" },
            ) { idx, song ->
                val isCurrent = song.key == state.current?.key
                OnlineTrackRow(
                    song = song,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && isPlaying,
                    isLiked = state.shelf.contains(song),
                    actions = actions,
                    showDivider = idx < songs.lastIndex,
                    currentCover = if (isCurrent) state.cover else null,
                    onClick = { actions.playOnlineQueue(songs, idx) },
                    onRemove = { actions.saveSong(song, name, remove = true) },
                )
            }
        }
    }
}

@Composable
internal fun OnlineShelfTab(
    shelf: OnlineShelf,
    actions: OnlineActions,
    bottomPadding: PaddingValues,
    onOpenPlaylist: (String) -> Unit,
    onCreatePlaylist: () -> Unit,
    onDeletePlaylist: (String) -> Unit,
) {
    val likedSongs = shelf.likedSongs
    val likedLead = likedSongs.firstOrNull()
    val likedCover by produceState<ImageBitmap?>(likedLead?.let(actions::cachedThumbnail), likedLead?.key) {
        if (value == null) value = likedLead?.let { actions.thumbnail(it) }
    }
    val customNames = shelf.customPlaylistNames

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (maxWidth >= 560.dp) 3 else 2
        val rows = remember(customNames, cols) { customNames.chunked(cols) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = bottomPadding,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item("online-liked-card", contentType = "liked-card") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF3A1422), Color(0xFF5D2134), Color(0xFF772D43)),
                            ),
                        )
                        .tactileClickable(pressedScale = 0.985f, haptic = true) { onOpenPlaylist(LIKED) }
                        .padding(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (likedLead != null) {
                            TrackArtwork(
                                trackId = likedLead.key.hashCode().toLong(),
                                title = LIKED,
                                bitmap = likedCover,
                                modifier = Modifier.size(60.dp),
                                cornerRadius = 10.dp,
                            )
                        } else {
                            Box(
                                Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                XianqiIcon(XIcon.HeartFilled, color = Color.White, size = 24.dp)
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "我喜欢的音乐",
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                if (likedSongs.isEmpty()) "点心形收藏喜欢的歌曲" else "${likedSongs.size} 首红心歌曲",
                                color = Color.White.copy(alpha = 0.80f),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        LiquidGlassButton(
                            onClick = {
                                if (likedSongs.isNotEmpty()) actions.playOnlineQueue(likedSongs, 0)
                                else onOpenPlaylist(LIKED)
                            },
                            shape = CircleShape,
                            tint = Color.White,
                            modifier = Modifier.size(40.dp),
                        ) {
                            XianqiIcon(
                                if (likedSongs.isNotEmpty()) XIcon.Play else XIcon.ChevronRight,
                                color = Color(0xFF0E1726),
                                size = 16.dp,
                            )
                        }
                    }
                }
            }

            item("online-custom-header", contentType = "section-header") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "自建在线歌单 (${customNames.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = Palette.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassChip(
                        text = "新建",
                        compact = true,
                        selected = true,
                        accentSelected = true,
                        onClick = onCreatePlaylist,
                    )
                }
            }

            if (customNames.isEmpty()) {
                item("online-custom-empty", contentType = "empty") {
                    EmptyStateBox(
                        icon = XIcon.Playlist,
                        title = "还没有自建在线歌单",
                        subtitle = "点击右上角「新建」或在歌曲旁点击加入歌单",
                    )
                }
            } else {
                itemsIndexed(
                    rows,
                    key = { i, r -> "online-pl-row-$i-${r.first()}" },
                    contentType = { _, _ -> "playlist-row" },
                ) { _, rowItems ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowItems.forEach { name ->
                            val songs = shelf.lists[name].orEmpty()
                            val first = songs.firstOrNull()
                            val cover by produceState<ImageBitmap?>(first?.let(actions::cachedThumbnail), first?.key) {
                                if (value == null) value = first?.let { actions.thumbnail(it) }
                            }
                            GlassSurface(
                                shape = RoundedCornerShape(18.dp),
                                liquid = false,
                                elevation = 2.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .tactileClickable(pressedScale = 0.97f, haptic = true) { onOpenPlaylist(name) },
                            ) {
                                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                                        if (first != null) {
                                            TrackArtwork(
                                                trackId = first.key.hashCode().toLong(),
                                                title = name,
                                                bitmap = cover,
                                                modifier = Modifier.fillMaxSize(),
                                                cornerRadius = 10.dp,
                                            )
                                        } else {
                                            val st = coverStyleFor(name.hashCode().toLong(), name)
                                            Box(
                                                Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Brush.linearGradient(listOf(st.primary, st.secondary))),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                XianqiIcon(XIcon.Playlist, color = Color.White.copy(alpha = 0.85f), size = 30.dp)
                                            }
                                        }
                                        if (songs.isNotEmpty()) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(8.dp)
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xB8000000)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                XianqiIcon(XIcon.Play, color = Color.White, size = 11.dp)
                                            }
                                        }
                                    }
                                    Text(
                                        name,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Palette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${songs.size} 首",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = Palette.TextSecondary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Box(
                                            Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .tactileClickable(pressedScale = 0.88f, haptic = true) { onDeletePlaylist(name) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            XianqiIcon(XIcon.Trash, color = Palette.TextSecondary, size = 15.dp, contentDescription = "删除歌单")
                                        }
                                    }
                                }
                            }
                        }
                        repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OnlinePlaylistDialog(
    shelf: OnlineShelf,
    song: OnlineSong,
    actions: OnlineActions,
    dismiss: () -> Unit,
) {
    var input by remember(song.key) { mutableStateOf("") }
    val error = if (input.isBlank()) null else onlinePlaylistNameError(shelf, input)
    val canCreate = input.trim().isNotEmpty() && error == null
    val customNames = shelf.customPlaylistNames

    LiquidModalContainer(onDismiss = dismiss, maxWidth = 460.dp) {
        Text("加入在线歌单", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Text(
            "${song.title} · ${song.artist}",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        if (customNames.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(customNames, key = { it }, contentType = { "playlist-pick" }) { list ->
                    val songs = shelf.lists[list].orEmpty()
                    val included = songs.any { it.key == song.key }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .tactileClickable(pressedScale = 0.985f, haptic = true) {
                                actions.saveSong(song, list, included)
                                dismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(list, color = Palette.TextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("${songs.size} 首", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = Palette.TextSecondary)
                        }
                        GlassChip(
                            text = if (included) "已加入" else "加入",
                            selected = included,
                            accentSelected = included,
                            compact = true,
                        ) {
                            actions.saveSong(song, list, included)
                            dismiss()
                        }
                    }
                }
            }
        } else {
            Text(
                "还没有自建歌单，在下方输入名称直接创建并加入",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextSecondary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlassTextField(
                value = input,
                onValueChange = { input = it.take(40) },
                placeholder = "新歌单名称",
                modifier = Modifier.weight(1f),
                leadingIcon = XIcon.Playlist,
            )
            Spacer(Modifier.width(8.dp))
            GlassActionButton(
                text = "创建并加入",
                enabled = canCreate,
                height = 42.dp,
                onClick = {
                    if (canCreate) {
                        actions.saveSong(song, input.trim())
                        dismiss()
                    }
                },
            )
        }
        if (error != null) {
            Text(error, color = Palette.Danger, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
internal fun CreateOnlinePlaylistDialog(
    shelf: OnlineShelf,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val error = if (input.isBlank()) null else onlinePlaylistNameError(shelf, input)
    val canCreate = input.trim().isNotEmpty() && error == null

    LiquidModalContainer(onDismiss = onDismiss, maxWidth = 420.dp) {
        Text("新建在线歌单", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Palette.TextPrimary)
        Spacer(Modifier.height(10.dp))
        GlassTextField(
            value = input,
            onValueChange = { input = it.take(40) },
            placeholder = "输入歌单名称",
            leadingIcon = XIcon.Playlist,
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) {
            Text(error, color = Palette.Danger, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        ) {
            GlassChip("取消", onClick = onDismiss)
            GlassActionButton(
                text = "创建",
                enabled = canCreate,
                height = 38.dp,
                onClick = { if (canCreate) onCreate(input.trim()) },
            )
        }
    }
}

@Composable
internal fun SourceDialog(state: OnlineState, actions: OnlineActions) {
    LiquidModalContainer(onDismiss = actions::dismissAlternatives, maxWidth = 480.dp) {
        Text(
            "其他版本",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
        )
        Text(
            state.alternativesQuery,
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        when {
            state.alternativesBusy -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(3) { TrackRowSkeleton() }
                }
            }
            state.alternativesSongs.isEmpty() -> {
                Text(
                    state.alternativesMessage.ifBlank { "没有找到其他可用版本" },
                    color = Palette.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            else -> {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(state.alternativesSongs, key = { it.key }, contentType = { "alternative-track" }) { song ->
                        val thumbnail by produceState<ImageBitmap?>(null, song.key) {
                            value = actions.thumbnail(song)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .tactileClickable(pressedScale = 0.985f, haptic = true) {
                                    actions.replaceWithAlternative(song)
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TrackArtwork(
                                trackId = song.key.hashCode().toLong(),
                                title = song.title,
                                bitmap = thumbnail,
                                modifier = Modifier.size(46.dp),
                                cornerRadius = 10.dp,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                val aliasColor = Palette.TextSecondary
                                val displayTitle = remember(song.title, song.alias, aliasColor) {
                                    formattedSongTitle(song.title, song.alias, aliasColor)
                                }
                                Text(
                                    displayTitle,
                                    color = Palette.TextPrimary,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    song.artist.ifBlank { "未知艺人" },
                                    color = Palette.TextSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                Modifier
                                    .clip(CapsuleShape)
                                    .background(Palette.AccentSoft)
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text("切换", color = Palette.Brand, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
