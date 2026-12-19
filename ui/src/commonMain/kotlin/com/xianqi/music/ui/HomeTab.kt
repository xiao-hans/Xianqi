package com.xianqi.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.player.Stage
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassCircleButton
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.LiquidGlassButton
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable

@Composable
internal fun HomeTab(
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    coverBitmap: (Long) -> ImageBitmap?,
    onOpenSearch: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenArtists: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
    onToggleTheme: () -> Unit,
) {
    val featured = state.library.mostPlayed.ifEmpty { state.library.tracks }.take(6)
    val brand = Palette.Brand
    val brandSec = Palette.BrandSecondary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header bar
        item(key = "home-header") {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "发现 · 本地",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Palette.TextPrimary,
                    )
                    Text(
                        "弦栖纯净曲库 · 液态玻璃离线播放器",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextSecondary,
                    )
                }
                if (actions != null) {
                    GlassSurface(
                        shape = RoundedCornerShape(50),
                        fill = Palette.SearchBg,
                        elevation = 2.dp,
                        liquid = false,
                        modifier = Modifier.tactileClickable(pressedScale = 0.96f, haptic = true, onClick = onOpenSearch),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            XianqiIcon(XIcon.Search, color = Palette.TextSecondary, size = 15.dp)
                            Text(
                                "搜索歌曲 / 歌手 / 专辑",
                                style = MaterialTheme.typography.bodySmall,
                                color = Palette.TextSecondary,
                            )
                        }
                    }
                    GlassCircleButton(
                        icon = if (state.settings.themeMode == ThemeMode.Dark) XIcon.Sun else XIcon.Moon,
                        contentDescription = "切换主题",
                        onClick = onToggleTheme,
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                }
            }
        }

        // Hero card: 随心漫游
        item(key = "home-hero") {
            val heroDeep = if (Palette.IsDark) Color(0xFF0E1B18) else brandSec
            val heroMid = brand
            val heroGlow = Palette.StageAccent
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .tactileClickable(
                        enabled = actions != null && state.library.tracks.isNotEmpty(),
                        pressedScale = 0.985f,
                        haptic = true,
                        onClick = { actions?.shufflePlayLibrary() },
                    )
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(colors = listOf(heroDeep, heroMid, heroGlow.copy(alpha = 0.82f)))),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width * 0.88f, size.height * 0.50f)
                    listOf(0.45f, 0.72f, 1.02f).forEach { f ->
                        drawCircle(
                            color = Color.White.copy(alpha = 0.10f),
                            radius = size.height * f,
                            center = c,
                            style = Stroke(width = 2f),
                        )
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.24f), Color.Transparent),
                            center = Offset(size.width * 0.82f, size.height * 0.30f),
                            radius = size.height * 0.95f,
                        ),
                    )
                }
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "随心漫游",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (state.library.tracks.isEmpty()) {
                                "从设备导入本地音频或文件夹，开启专属曲库"
                            } else {
                                "本地 ${state.library.tracks.size} 首 · 总时长 ${formatTotalDuration(state.library.totalDurationMs)} · 随机畅听"
                            },
                            color = Color.White.copy(alpha = 0.86f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(4.dp))
                        if (actions != null) {
                            LiquidGlassButton(
                                onClick = {
                                    if (state.library.tracks.isEmpty()) actions.importAudio() else actions.shufflePlayLibrary()
                                },
                                tint = Color.White,
                                modifier = Modifier.height(36.dp),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    XianqiIcon(
                                        if (state.library.tracks.isEmpty()) XIcon.Plus else XIcon.Play,
                                        color = brandSec,
                                        size = 13.dp,
                                    )
                                    Text(
                                        if (state.library.tracks.isEmpty()) "立即导入" else "立即漫游",
                                        color = brandSec,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(
                            if (state.library.tracks.isEmpty()) XIcon.Folder else XIcon.Shuffle,
                            color = Color.White,
                            size = 26.dp,
                        )
                    }
                }
            }
        }

        // 4 Quick access glass cards
        item(key = "home-quick") {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 560.dp
                val cards = listOf(
                    QuickCardData("我喜欢的音乐", "${state.library.favorites.size} 首", XIcon.HeartFilled, Color(0xFFC2253E), Color(0xFFFF7082), onOpenFavorites),
                    QuickCardData("最近播放", "${state.library.recentlyPlayed.size} 首", XIcon.History, brandSec, brand, onOpenRecent),
                    QuickCardData("歌手与专辑", "${state.library.artists.size} 位", XIcon.Library, Color(0xFF0049A8), Color(0xFF5EB0FF), onOpenArtists),
                    QuickCardData("导入文件夹", "自动配对 LRC", XIcon.Folder, Color(0xFFA65000), Color(0xFFF5B041)) {
                        actions?.importFolder()
                    },
                )
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        cards.forEach { card -> QuickAccessCard(card, Modifier.weight(1f)) }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickAccessCard(cards[0], Modifier.weight(1f))
                            QuickAccessCard(cards[1], Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickAccessCard(cards[2], Modifier.weight(1f))
                            QuickAccessCard(cards[3], Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Playlists horizontal shelf
        item(key = "home-playlists") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "我的歌单",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Palette.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassChip(
                        text = "全部 (${state.library.playlists.size})",
                        quiet = true,
                        compact = true,
                        onClick = onOpenPlaylists,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    state.library.playlists.forEach { playlist ->
                        GlassSurface(
                            shape = RoundedCornerShape(18.dp),
                            liquid = false,
                            elevation = 4.dp,
                            modifier = Modifier
                                .width(134.dp)
                                .tactileClickable(pressedScale = 0.96f, haptic = true) { onOpenPlaylist(playlist) },
                        ) {
                            Column(
                                Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PlaylistCoverArt(
                                    playlist = playlist,
                                    library = state.library,
                                    coverBitmap = coverBitmap,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                    cornerRadius = 12.dp,
                                    showPlayBadge = true,
                                )
                                Text(
                                    playlist.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Palette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${playlist.items.size} 首",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Palette.TextSecondary,
                                )
                            }
                        }
                    }
                    if (actions != null) {
                        GlassSurface(
                            shape = RoundedCornerShape(18.dp),
                            liquid = false,
                            elevation = 4.dp,
                            modifier = Modifier
                                .width(134.dp)
                                .tactileClickable(pressedScale = 0.96f, haptic = true, onClick = onCreatePlaylist),
                        ) {
                            Column(
                                Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Palette.SearchBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    XianqiIcon(XIcon.Plus, color = Palette.Brand, size = 30.dp)
                                }
                                Text(
                                    "新建歌单",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Palette.TextPrimary,
                                )
                                Text(
                                    "整理你的收藏",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Palette.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Featured / Frequently played list
        if (featured.isNotEmpty()) {
            item(key = "home-featured-title") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (state.library.mostPlayed.isNotEmpty()) "常听单曲" else "曲库精选",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Palette.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassChip(
                        text = "查看全部",
                        quiet = true,
                        compact = true,
                        onClick = onOpenLibrary,
                    )
                }
            }
            val ids = featured.map { it.id }
            itemsIndexed(featured, key = { _, track -> "home-${track.id}" }) { index, track ->
                RichTrackRow(
                    track = track,
                    index = index,
                    isCurrent = track.id == state.currentTrackId,
                    isPlaying = state.playRequested && state.stage == Stage.Playing && track.id == state.currentTrackId,
                    isFavorite = track.id in state.library.favoriteIds,
                    isMissing = track.id in state.missingTrackIds,
                    coverBitmap = coverBitmap(track.id),
                    actions = actions,
                    onClick = { actions?.playTracks(ids, index) },
                    onOpenMenu = { onOpenTrackMenu(track) },
                )
            }
        }
    }
}

private data class QuickCardData(
    val title: String,
    val subtitle: String,
    val icon: XIcon,
    val c1: Color,
    val c2: Color,
    val onClick: () -> Unit,
)

@Composable
private fun QuickAccessCard(data: QuickCardData, modifier: Modifier = Modifier) {
    GlassSurface(
        shape = RoundedCornerShape(20.dp),
        liquid = false,
        elevation = 4.dp,
        modifier = modifier.tactileClickable(pressedScale = 0.96f, haptic = true, onClick = data.onClick),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(listOf(data.c1, data.c2))),
                contentAlignment = Alignment.Center,
            ) {
                XianqiIcon(data.icon, color = Color.White, size = 19.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    data.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    data.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Palette.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}
