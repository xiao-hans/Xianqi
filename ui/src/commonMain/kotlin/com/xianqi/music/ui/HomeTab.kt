package com.xianqi.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.library.Playlist
import com.xianqi.music.player.Stage
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.CapsuleShape
import com.xianqi.music.ui.glass.GlassActionButton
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
    onOpenChart: (Chart) -> Unit,
    onOpenOnlineLiked: () -> Unit,
    onExpandPlayer: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenArtists: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    val onlineActions = actions as? OnlineActions
    if (onlineActions != null) {
        OnlineDiscoverHome(
            state = state,
            onlineActions = onlineActions,
            contentPadding = contentPadding,
            onOpenSearch = onOpenSearch,
            onOpenChart = onOpenChart,
            onOpenOnlineLiked = onOpenOnlineLiked,
            onOpenLibrary = onOpenLibrary,
            onExpandPlayer = onExpandPlayer,
            onToggleTheme = onToggleTheme,
        )
    } else {
        LocalFallbackHome(
            state = state,
            actions = actions,
            contentPadding = contentPadding,
            coverBitmap = coverBitmap,
            onExpandPlayer = onExpandPlayer,
            onOpenLibrary = onOpenLibrary,
            onOpenFavorites = onOpenFavorites,
            onOpenRecent = onOpenRecent,
            onOpenArtists = onOpenArtists,
            onOpenPlaylists = onOpenPlaylists,
            onOpenPlaylist = onOpenPlaylist,
            onCreatePlaylist = onCreatePlaylist,
            onToggleTheme = onToggleTheme,
        )
    }
}

@Composable
private fun OnlineDiscoverHome(
    state: LibraryState,
    onlineActions: OnlineActions,
    contentPadding: PaddingValues,
    onOpenSearch: () -> Unit,
    onOpenChart: (Chart) -> Unit,
    onOpenOnlineLiked: () -> Unit,
    onOpenLibrary: () -> Unit,
    onExpandPlayer: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    val online = state.online
    val mixSongs = online.mixSongs
    val isPlayingNow = state.playRequested && state.stage == Stage.Playing
    val leadSong = mixSongs.firstOrNull()
    val leadCover by produceState<ImageBitmap?>(leadSong?.let(onlineActions::cachedThumbnail), leadSong?.key) {
        if (value == null) value = leadSong?.let { onlineActions.thumbnail(it) }
    }
    val heroStart = lerp(Palette.BrandSecondary, Color(0xFF0A0D12), 0.72f)
    val heroEnd = lerp(Palette.Brand, Color(0xFF0A0D12), 0.56f)

    val startRoam: () -> Unit = {
        if (mixSongs.isNotEmpty()) {
            onlineActions.shuffleOnlineQueue(mixSongs)
            onExpandPlayer()
        } else {
            onlineActions.loadDiscover(force = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        // 1. Clean contextual header
        item("discover-header", contentType = "header") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassSurface(
                    shape = CapsuleShape,
                    liquid = false,
                    elevation = 2.dp,
                    modifier = Modifier.height(38.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        XianqiEmblem(
                            modifier = Modifier.size(19.dp),
                            waveColor = Palette.Brand,
                            bare = true,
                        )
                        Text(
                            "弦栖",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Palette.TextPrimary,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                GlassCircleButton(
                    icon = if (state.settings.themeMode == ThemeMode.Dark) XIcon.Sun else XIcon.Moon,
                    contentDescription = "切换主题",
                    onClick = onToggleTheme,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }
        }

        // 2. Search pill
        item("discover-search-pill", contentType = "search-pill") {
            GlassSurface(
                shape = CapsuleShape,
                liquid = false,
                elevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .height(44.dp)
                    .tactileClickable(pressedScale = 0.985f, haptic = true, onClick = onOpenSearch),
            ) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    XianqiIcon(XIcon.Search, color = Palette.TextSecondary, size = 17.dp)
                    Text(
                        "搜索歌曲、歌手或榜单",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 3. Concentric hero card: outer 24dp, padding 12dp -> artwork 12dp, top-lit hairline rim
        item("discover-hero", contentType = "hero") {
            val heroShape = RoundedCornerShape(24.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .heightIn(min = 92.dp)
                    .clip(heroShape)
                    .background(Brush.linearGradient(listOf(heroStart, heroEnd)))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                        ),
                    )
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f)),
                        ),
                        shape = heroShape,
                    )
                    .tactileClickable(pressedScale = 0.985f, haptic = true, onClick = startRoam)
                    .padding(12.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (leadSong != null) {
                        TrackArtwork(
                            trackId = leadSong.key.hashCode().toLong(),
                            title = leadSong.title,
                            bitmap = leadCover,
                            modifier = Modifier.size(68.dp),
                            cornerRadius = 12.dp,
                        )
                    } else {
                        Box(
                            Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            XianqiIcon(XIcon.Shuffle, color = Color.White, size = 24.dp)
                        }
                    }

                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "今日漫游",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            if (mixSongs.isEmpty()) "为你精选的歌曲"
                            else "精选 · ${mixSongs.size} 首",
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    LiquidGlassButton(
                        onClick = startRoam,
                        shape = CircleShape,
                        tint = Color.White,
                        modifier = Modifier.size(44.dp),
                    ) {
                        XianqiIcon(XIcon.Play, color = Color(0xFF0E1726), size = 18.dp, contentDescription = "开始漫游")
                    }
                }
            }
        }

        // 4. Symmetric 3-column chart grid (no horizontal clipping, no rainbow boxes)
        item("discover-charts", contentType = "charts") {
            Column(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "排行榜",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Palette.TextPrimary,
                )
                SymmetricChartGrid(onOpenChart = onOpenChart)
            }
        }

        // 5. Symmetric 2-column quick cards
        item("discover-quick", contentType = "quick-cards") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QuickAccessCard(
                    data = QuickCardData(
                        title = "我喜欢的音乐",
                        subtitle = "${online.shelf.likedSongs.size} 首收藏",
                        icon = XIcon.HeartFilled,
                        iconTint = XianqiHeartRed,
                        iconBg = Color(0x1AE03E52),
                        onClick = onOpenOnlineLiked,
                    ),
                    modifier = Modifier.weight(1f),
                )
                QuickAccessCard(
                    data = QuickCardData(
                        title = "本地曲库",
                        subtitle = "${state.library.tracks.size} 首音频",
                        icon = XIcon.Folder,
                        iconTint = Palette.Brand,
                        iconBg = Palette.AccentSoft,
                        onClick = onOpenLibrary,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 6. Recommended tracks aligned cleanly to 16dp grid
        item("discover-mix-header", contentType = "section-header") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "为你推荐",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Palette.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (mixSongs.isNotEmpty()) {
                    GlassChip(
                        text = "播放全部",
                        compact = true,
                        selected = true,
                        accentSelected = true,
                        onClick = { onlineActions.playOnlineQueue(mixSongs, 0) },
                    )
                }
            }
        }

        if (online.mixBusy && mixSongs.isEmpty()) {
            items(5, key = { "mix-skel-$it" }, contentType = { "skeleton" }) { TrackRowSkeleton() }
        } else if (mixSongs.isEmpty()) {
            item("discover-mix-empty", contentType = "empty") {
                GlassSurface(
                    shape = RoundedCornerShape(18.dp),
                    liquid = false,
                    elevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            online.mixMessage.ifBlank { "暂未获取到推荐内容" },
                            color = Palette.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        GlassActionButton(
                            text = "重新加载",
                            height = 38.dp,
                            onClick = { onlineActions.loadDiscover(force = true) },
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        } else {
            itemsIndexed(
                mixSongs,
                key = { _, song -> "mix-${song.key}" },
                contentType = { _, _ -> "online-track" },
            ) { idx, song ->
                val isCurrent = song.key == online.current?.key
                OnlineTrackRow(
                    song = song,
                    isCurrent = isCurrent,
                    isPlaying = isCurrent && isPlayingNow,
                    isLiked = online.shelf.contains(song),
                    actions = onlineActions,
                    showDivider = idx < mixSongs.lastIndex,
                    currentCover = if (isCurrent) online.cover else null,
                    onClick = { onlineActions.playOnlineQueue(mixSongs, idx) },
                )
            }
        }
    }
}

@Composable
private fun LocalFallbackHome(
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    coverBitmap: (Long) -> ImageBitmap?,
    onExpandPlayer: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecent: () -> Unit,
    onOpenArtists: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onToggleTheme: () -> Unit,
) {
    val featured = remember(state.library, state.missingTrackIds) {
        with(state.library) {
            (favorites.asSequence() + mostPlayed.asSequence() + tracks.asSequence())
                .filterNot { it.id in state.missingTrackIds }
                .distinctBy { it.id }
                .take(8)
                .toList()
        }
    }
    val featuredIds = remember(featured) { featured.map { it.id } }
    val startRadio: () -> Unit = {
        if (state.library.tracks.isEmpty()) {
            actions?.importAudio()
        } else if (actions != null) {
            actions.shufflePlayLibrary()
            onExpandPlayer()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("local-home-header", contentType = "header") {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassSurface(
                    shape = CapsuleShape,
                    liquid = false,
                    elevation = 2.dp,
                    modifier = Modifier.height(38.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        XianqiEmblem(
                            modifier = Modifier.size(19.dp),
                            waveColor = Palette.Brand,
                            bare = true,
                        )
                        Text(
                            "弦栖",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Palette.TextPrimary,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                GlassCircleButton(
                    icon = if (state.settings.themeMode == ThemeMode.Dark) XIcon.Sun else XIcon.Moon,
                    contentDescription = "切换主题",
                    onClick = onToggleTheme,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }
        }

        item("local-home-hero", contentType = "hero") {
            val heroStart = lerp(Palette.BrandSecondary, Color(0xFF0A0D12), 0.72f)
            val heroEnd = lerp(Palette.Brand, Color(0xFF0A0D12), 0.56f)
            val heroShape = RoundedCornerShape(24.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 92.dp)
                    .clip(heroShape)
                    .background(Brush.linearGradient(listOf(heroStart, heroEnd)))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                        ),
                    )
                    .border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f)),
                        ),
                        shape = heroShape,
                    )
                    .tactileClickable(enabled = actions != null, pressedScale = 0.985f, haptic = true, onClick = startRadio)
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier
                            .size(68.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(if (state.library.tracks.isEmpty()) XIcon.Folder else XIcon.Shuffle, color = Color.White, size = 24.dp)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("随心漫游", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(
                            if (state.library.tracks.isEmpty()) "导入本地音乐，开始听歌"
                            else "本地 ${state.library.tracks.size} 首 · 随机播放",
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                    if (actions != null) {
                        LiquidGlassButton(onClick = startRadio, shape = CircleShape, tint = Color.White, modifier = Modifier.size(44.dp)) {
                            XianqiIcon(if (state.library.tracks.isEmpty()) XIcon.Plus else XIcon.Play, color = Color(0xFF0E1726), size = 18.dp)
                        }
                    }
                }
            }
        }

        item("local-home-quick", contentType = "quick-cards") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickAccessCard(
                    QuickCardData("我喜欢的音乐", "${state.library.favorites.size} 首", XIcon.HeartFilled, XianqiHeartRed, Color(0x1AE03E52), onOpenFavorites),
                    Modifier.weight(1f),
                )
                QuickAccessCard(
                    QuickCardData("最近播放", "${state.library.recentlyPlayed.size} 首", XIcon.History, Palette.Brand, Palette.AccentSoft, onOpenRecent),
                    Modifier.weight(1f),
                )
            }
        }

        if (featured.isNotEmpty()) {
            item("local-featured", contentType = "featured") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("本地精选", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.TextPrimary, modifier = Modifier.weight(1f))
                    GlassChip(text = "全部歌曲", quiet = true, compact = true, onClick = onOpenLibrary)
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    featured.forEachIndexed { index, track ->
                        Column(
                            Modifier.width(100.dp).tactileClickable { actions?.playTracks(featuredIds, index) },
                        ) {
                            TrackArtwork(track.id, displayTitle(track), coverBitmap(track.id), Modifier.size(100.dp), cornerRadius = 14.dp)
                            Text(displayTitle(track), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist.ifBlank { "本地音频" }, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        item("local-playlists", contentType = "playlists") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("我的歌单", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.TextPrimary, modifier = Modifier.weight(1f))
                GlassChip(text = "歌手 (${state.library.artists.size})", quiet = true, compact = true, onClick = onOpenArtists)
                GlassChip(text = "全部 (${state.library.playlists.size})", quiet = true, compact = true, onClick = onOpenPlaylists)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.library.playlists.forEach { playlist ->
                    GlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        liquid = false,
                        elevation = 2.dp,
                        modifier = Modifier.width(132.dp).tactileClickable { onOpenPlaylist(playlist) },
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PlaylistCoverArt(playlist, state.library, coverBitmap, Modifier.fillMaxWidth().aspectRatio(1f), cornerRadius = 10.dp, showPlayBadge = true)
                            Text(playlist.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${playlist.items.size} 首", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = Palette.TextSecondary)
                        }
                    }
                }
                if (actions != null) {
                    GlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        liquid = false,
                        elevation = 2.dp,
                        modifier = Modifier.width(132.dp).tactileClickable(onClick = onCreatePlaylist),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Palette.SearchBg), contentAlignment = Alignment.Center) {
                                XianqiIcon(XIcon.Plus, color = Palette.Brand, size = 28.dp)
                            }
                            Text("新建歌单", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary)
                            Text("整理收藏", style = MaterialTheme.typography.labelSmall, color = Palette.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

private data class QuickCardData(
    val title: String,
    val subtitle: String,
    val icon: XIcon,
    val iconTint: Color,
    val iconBg: Color,
    val onClick: () -> Unit,
)

@Composable
private fun QuickAccessCard(data: QuickCardData, modifier: Modifier = Modifier) {
    // Concentric radii: outer 18dp, padding 10dp -> inner icon box 8dp.
    GlassSurface(
        shape = RoundedCornerShape(18.dp),
        liquid = false,
        elevation = 2.dp,
        modifier = modifier.tactileClickable(pressedScale = 0.96f, haptic = true, onClick = data.onClick),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(data.iconBg)
                    .border(
                        width = 0.6.dp,
                        color = data.iconTint.copy(alpha = if (Palette.IsDark) 0.22f else 0.14f),
                        shape = RoundedCornerShape(8.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                XianqiIcon(data.icon, color = data.iconTint, size = 18.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = Palette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
