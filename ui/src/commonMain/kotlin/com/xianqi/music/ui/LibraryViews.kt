package com.xianqi.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xianqi.music.library.Library
import com.xianqi.music.library.LibraryEdit.*
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.player.Stage
import com.xianqi.music.player.TrackSort
import com.xianqi.music.ui.glass.GlassActionButton
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassCircleButton
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassTextField
import com.xianqi.music.ui.glass.LiquidGlassButton
import com.xianqi.music.ui.glass.LiquidSegmentedControl
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable

private val TrackRowShape = RoundedCornerShape(18.dp)

internal enum class LibrarySubTab(val label: String) {
    Songs("单曲"),
    Favorites("喜欢"),
    Artists("歌手"),
    Albums("专辑"),
    Recent("最近"),
}

@Composable
internal fun LibraryMainTab(
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    subTab: LibrarySubTab,
    onSubTabChange: (LibrarySubTab) -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    coverBitmap: (Long) -> ImageBitmap?,
    onOpenTrackMenu: (Track) -> Unit,
    onOpenBatchAddToPlaylist: (List<Long>) -> Unit,
) {
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    var multiSelect by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    LaunchedEffect(subTab) {
        selectedArtist = null
        selectedAlbum = null
        multiSelect = false
        selectedIds = emptySet()
    }

    val topPad = contentPadding.calculateTopPadding()
    val botPad = contentPadding.calculateBottomPadding()
    val startPad = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val endPad = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)

    Column(
        Modifier
            .fillMaxSize()
            .padding(start = startPad, end = endPad, top = topPad),
    ) {
        val subTabLabels = remember { LibrarySubTab.entries.map { it.label } }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "曲库",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
            )
            LiquidSegmentedControl(
                items = subTabLabels,
                selectedIndex = subTab.ordinal,
                onSelect = { onSubTabChange(LibrarySubTab.entries[it]) },
                height = 38.dp,
                modifier = Modifier.weight(1f).widthIn(max = 420.dp),
            )
        }

        when (subTab) {
            LibrarySubTab.Songs -> {
                val base = if (searchInput.isBlank()) state.library.tracks else state.results
                val displayed = remember(state.library, base, state.settings.trackSort) {
                    state.library.sort(base, state.settings.trackSort)
                }
                val searching = searchInput.isNotBlank() && searchInput != state.query

                if (actions != null) {
                    GlassTextField(
                        value = searchInput,
                        onValueChange = onSearchInputChange,
                        placeholder = "搜索歌名、歌手、专辑或文件名",
                        leadingIcon = XIcon.Search,
                        trailingIcon = if (searchInput.isNotEmpty()) XIcon.Close else null,
                        onTrailingClick = { onSearchInputChange("") },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (displayed.isNotEmpty()) {
                            GlassActionButton(
                                text = "播放全部",
                                onClick = { actions.playTracks(displayed.map { it.id }, 0) },
                                height = 36.dp,
                                leadingIcon = {
                                    XianqiIcon(XIcon.Play, color = Palette.OnBrand, size = 13.dp)
                                },
                            )
                            GlassChip(
                                text = if (multiSelect) "完成多选" else "多选",
                                selected = multiSelect,
                                accentSelected = multiSelect,
                                onClick = {
                                    multiSelect = !multiSelect
                                    if (!multiSelect) selectedIds = emptySet()
                                },
                            )
                        }
                        GlassChip(
                            text = "导入音频",
                            compact = true,
                            onClick = actions::importAudio,
                        )
                        GlassChip(
                            text = "导入目录",
                            compact = true,
                            onClick = actions::importFolder,
                        )
                        TrackSort.entries.forEach { sort ->
                            GlassChip(
                                text = trackSortLabel(sort),
                                selected = state.settings.trackSort == sort,
                                accentSelected = true,
                                compact = true,
                                onClick = { actions.setTrackSort(sort) },
                            )
                        }
                    }
                    if (searching) {
                        Text(
                            "正在搜索…",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.Brand,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }

                if (displayed.isEmpty()) {
                    EmptyStateBox(
                        icon = if (searchInput.isNotBlank()) XIcon.Search else XIcon.Library,
                        title = if (searchInput.isNotBlank()) "未找到匹配曲目" else "曲库还是空的",
                        subtitle = if (searchInput.isNotBlank()) "尝试更短的关键词，或检查歌名与艺人标签" else "点击左侧「+」添加本地音频，或从首页导入整个文件夹",
                    )
                } else {
                    val ids = remember(displayed) { displayed.map { it.id } }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(bottom = botPad + if (multiSelect && selectedIds.isNotEmpty()) 64.dp else 0.dp),
                    ) {
                        itemsIndexed(
                            displayed,
                            key = { _, t -> t.id },
                            contentType = { _, _ -> "track" },
                        ) { index, track ->
                            RichTrackRow(
                                track = track,
                                index = index,
                                isCurrent = track.id == state.currentTrackId,
                                isPlaying = state.playRequested && state.stage == Stage.Playing && track.id == state.currentTrackId,
                                isFavorite = track.id in state.library.favoriteIds,
                                isMissing = track.id in state.missingTrackIds,
                                coverBitmap = coverBitmap(track.id),
                                actions = actions,
                                multiSelect = multiSelect,
                                checked = track.id in selectedIds,
                                onClick = {
                                    if (multiSelect) {
                                        selectedIds = if (track.id in selectedIds) selectedIds - track.id else selectedIds + track.id
                                    } else {
                                        actions?.playTracks(ids, index)
                                    }
                                },
                                onOpenMenu = { onOpenTrackMenu(track) },
                            )
                        }
                    }
                }

                if (multiSelect && selectedIds.isNotEmpty() && actions != null) {
                    GlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        fill = Palette.AccentSoft,
                        liquid = false,
                        modifier = Modifier.fillMaxWidth().padding(bottom = botPad + 6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "已选 ${selectedIds.size} 首",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.SemiBold,
                                color = Palette.Brand,
                                modifier = Modifier.weight(1f),
                            )
                            GlassChip(text = "全部收藏", onClick = {
                                actions.edit(BatchFavorite(selectedIds.toList(), true))
                                multiSelect = false
                                selectedIds = emptySet()
                            })
                            GlassActionButton(
                                text = "加歌单",
                                height = 34.dp,
                                onClick = {
                                    onOpenBatchAddToPlaylist(selectedIds.toList())
                                    multiSelect = false
                                    selectedIds = emptySet()
                                },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.Favorites -> {
                val favs = state.library.favorites
                if (favs.isEmpty()) {
                    EmptyStateBox(XIcon.HeartOutline, "还没有喜欢的音乐", "点按歌曲右侧的心形图标即可收入这里")
                } else {
                    val ids = remember(favs) { favs.map { it.id } }
                    if (actions != null) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            GlassActionButton(
                                text = "播放全部 (${favs.size})",
                                height = 38.dp,
                                onClick = { actions.playTracks(ids, 0) },
                                leadingIcon = { XianqiIcon(XIcon.Play, color = Palette.OnBrand, size = 13.dp) },
                            )
                        }
                    }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(bottom = botPad),
                    ) {
                        itemsIndexed(
                            favs,
                            key = { _, t -> "fav-${t.id}" },
                            contentType = { _, _ -> "track" },
                        ) { idx, track ->
                            RichTrackRow(
                                track = track,
                                index = idx,
                                isCurrent = track.id == state.currentTrackId,
                                isPlaying = state.playRequested && state.stage == Stage.Playing && track.id == state.currentTrackId,
                                isFavorite = true,
                                isMissing = track.id in state.missingTrackIds,
                                coverBitmap = coverBitmap(track.id),
                                actions = actions,
                                onClick = { actions?.playTracks(ids, idx) },
                                onOpenMenu = { onOpenTrackMenu(track) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.Artists -> {
                val groups = remember(state.library) { state.library.artists }
                val detail = remember(selectedArtist, groups) {
                    selectedArtist?.let { name -> groups.firstOrNull { it.name == name } }
                }
                if (detail != null) {
                    GroupDetailList(
                        title = detail.name,
                        subtitle = "歌手 · ${detail.tracks.size} 首作品",
                        tracks = detail.tracks,
                        state = state,
                        actions = actions,
                        bottomPadding = botPad,
                        coverBitmap = coverBitmap,
                        onBack = { selectedArtist = null },
                        onOpenTrackMenu = onOpenTrackMenu,
                    )
                } else if (groups.isEmpty()) {
                    EmptyStateBox(XIcon.Profile, "暂无歌手分类", "导入音频或编辑歌曲艺人信息后自动归类")
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = botPad),
                    ) {
                        items(groups, key = { it.name }, contentType = { "artist-group" }) { group ->
                            val first = group.tracks.first()
                            GroupCardRow(
                                seed = first.id,
                                title = group.name,
                                subtitle = "${group.tracks.size} 首单曲",
                                bitmap = coverBitmap(first.id),
                                onClick = { selectedArtist = group.name },
                                onPlay = { actions?.playTracks(group.tracks.map { it.id }, 0) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.Albums -> {
                val groups = remember(state.library) { state.library.albums }
                val detail = remember(selectedAlbum, groups) {
                    selectedAlbum?.let { name -> groups.firstOrNull { it.name == name } }
                }
                if (detail != null) {
                    GroupDetailList(
                        title = detail.name,
                        subtitle = "${detail.artist} · ${detail.tracks.size} 首",
                        tracks = detail.tracks,
                        state = state,
                        actions = actions,
                        bottomPadding = botPad,
                        coverBitmap = coverBitmap,
                        onBack = { selectedAlbum = null },
                        onOpenTrackMenu = onOpenTrackMenu,
                    )
                } else if (groups.isEmpty()) {
                    EmptyStateBox(XIcon.Library, "暂无专辑分类", "导入音频或编辑歌曲专辑信息后自动归类")
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = botPad),
                    ) {
                        items(groups, key = { it.name }, contentType = { "album-group" }) { group ->
                            val first = group.tracks.first()
                            GroupCardRow(
                                seed = first.id,
                                title = group.name,
                                subtitle = "${group.artist} · ${group.tracks.size} 首",
                                bitmap = coverBitmap(first.id),
                                onClick = { selectedAlbum = group.name },
                                onPlay = { actions?.playTracks(group.tracks.map { it.id }, 0) },
                            )
                        }
                    }
                }
            }

            LibrarySubTab.Recent -> {
                val recent = remember(state.library) { state.library.recentlyPlayed }
                val most = remember(state.library) { state.library.mostPlayed }
                if (recent.isEmpty()) {
                    EmptyStateBox(XIcon.History, "还没有播放记录", "播放任意本地曲目后会自动统计最近播放与听歌排行")
                } else {
                    val recentIds = remember(recent) { recent.map { it.id } }
                    val mostTop = remember(most) { most.take(10) }
                    val mostIds = remember(mostTop) { mostTop.map { it.id } }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(bottom = botPad),
                    ) {
                        item(key = "recent-h", contentType = "section-header") {
                            Text(
                                "最近播放 (${recent.size})",
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = Palette.TextPrimary,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                        itemsIndexed(
                            recent,
                            key = { _, t -> "rec-${t.id}" },
                            contentType = { _, _ -> "track" },
                        ) { idx, track ->
                            RichTrackRow(
                                track = track,
                                index = idx,
                                isCurrent = track.id == state.currentTrackId,
                                isPlaying = state.playRequested && state.stage == Stage.Playing && track.id == state.currentTrackId,
                                isFavorite = track.id in state.library.favoriteIds,
                                isMissing = track.id in state.missingTrackIds,
                                coverBitmap = coverBitmap(track.id),
                                actions = actions,
                                trailingBadge = if (track.playCount > 0) "${track.playCount} 次" else null,
                                onClick = { actions?.playTracks(recentIds, idx) },
                                onOpenMenu = { onOpenTrackMenu(track) },
                            )
                        }
                        if (mostTop.isNotEmpty()) {
                            item(key = "most-h", contentType = "section-header") {
                                Text(
                                    "听歌排行",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Palette.TextPrimary,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                                )
                            }
                            itemsIndexed(
                                mostTop,
                                key = { _, t -> "top-${t.id}" },
                                contentType = { _, _ -> "track" },
                            ) { idx, track ->
                                RichTrackRow(
                                    track = track,
                                    index = idx,
                                    isCurrent = track.id == state.currentTrackId,
                                    isPlaying = state.playRequested && state.stage == Stage.Playing && track.id == state.currentTrackId,
                                    isFavorite = track.id in state.library.favoriteIds,
                                    isMissing = track.id in state.missingTrackIds,
                                    coverBitmap = coverBitmap(track.id),
                                    actions = actions,
                                    trailingBadge = "${track.playCount} 次",
                                    onClick = { actions?.playTracks(mostIds, idx) },
                                    onOpenMenu = { onOpenTrackMenu(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupCardRow(
    seed: Long,
    title: String,
    subtitle: String,
    bitmap: ImageBitmap?,
    onClick: () -> Unit,
    onPlay: () -> Unit,
) {
    // Concentric radii: outer 20dp, padding 10dp -> artwork 10dp.
    GlassSurface(
        shape = RoundedCornerShape(20.dp),
        liquid = false,
        elevation = 2.dp,
        modifier = Modifier.fillMaxWidth().tactileClickable(pressedScale = 0.98f, haptic = true, onClick = onClick),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TrackArtwork(seed, title, bitmap, Modifier.size(52.dp), cornerRadius = 10.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            GlassCircleButton(
                icon = XIcon.Play,
                contentDescription = "播放$title",
                onClick = onPlay,
                size = 36.dp,
                iconSize = 15.dp,
                tint = Palette.Brand,
            )
            XianqiIcon(XIcon.ChevronRight, color = Palette.TextSecondary, size = 18.dp)
        }
    }
}

@Composable
private fun GroupDetailList(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    state: LibraryState,
    actions: LibraryActions?,
    bottomPadding: androidx.compose.ui.unit.Dp,
    coverBitmap: (Long) -> ImageBitmap?,
    onBack: () -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
) {
    val ids = remember(tracks) { tracks.map { it.id } }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassChip(text = "返回", onClick = onBack)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = Palette.TextSecondary)
            }
            if (actions != null) {
                GlassActionButton(text = "播放", height = 36.dp, onClick = { actions.playTracks(ids, 0) })
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(bottom = bottomPadding),
        ) {
            itemsIndexed(
                tracks,
                key = { _, t -> "grp-${t.id}" },
                contentType = { _, _ -> "track" },
            ) { idx, track ->
                RichTrackRow(
                    track = track,
                    index = idx,
                    isCurrent = track.id == state.currentTrackId,
                    isPlaying = state.playRequested && state.stage == Stage.Playing && track.id == state.currentTrackId,
                    isFavorite = track.id in state.library.favoriteIds,
                    isMissing = track.id in state.missingTrackIds,
                    coverBitmap = coverBitmap(track.id),
                    actions = actions,
                    onClick = { actions?.playTracks(ids, idx) },
                    onOpenMenu = { onOpenTrackMenu(track) },
                )
            }
        }
    }
}

@Composable
internal fun PlaylistsMainTab(
    playlists: List<Playlist>,
    library: Library,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    coverBitmap: (Long) -> ImageBitmap?,
    onOpen: (Playlist) -> Unit,
    onCreate: () -> Unit,
    onRename: (Playlist) -> Unit,
    onDelete: (Playlist) -> Unit,
) {
    val topPad = contentPadding.calculateTopPadding()
    val botPad = contentPadding.calculateBottomPadding()
    val startPad = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val endPad = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)

    Column(Modifier.fillMaxSize().padding(start = startPad, end = endPad, top = topPad)) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "自建歌单 (${playlists.size})",
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            if (actions != null) {
                GlassActionButton(
                    text = "新建歌单",
                    height = 38.dp,
                    onClick = onCreate,
                    leadingIcon = { XianqiIcon(XIcon.Plus, color = Palette.OnBrand, size = 14.dp) },
                )
            }
        }
        if (playlists.isEmpty()) {
            EmptyStateBox(XIcon.Playlist, "还没有自建歌单", "把喜欢的声音按心情或场景整理起来")
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val cols = if (maxWidth >= 560.dp) 3 else 2
                val rows = remember(playlists, cols) { playlists.chunked(cols) }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = botPad),
                ) {
                    itemsIndexed(
                        rows,
                        key = { i, r -> "row-$i-${r.first().id}" },
                        contentType = { _, _ -> "playlist-row" },
                    ) { _, rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowItems.forEach { playlist ->
                                GlassSurface(
                                    shape = RoundedCornerShape(20.dp),
                                    liquid = false,
                                    elevation = 4.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .tactileClickable(pressedScale = 0.97f, haptic = true) { onOpen(playlist) },
                                ) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PlaylistCoverArt(
                                            playlist = playlist,
                                            library = library,
                                            coverBitmap = coverBitmap,
                                            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                                            cornerRadius = 10.dp,
                                            showPlayBadge = true,
                                        )
                                        Text(
                                            playlist.name,
                                            fontWeight = FontWeight.Bold,
                                            color = Palette.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "${playlist.items.size} 首",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = Palette.TextSecondary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (actions != null) {
                                                Box(
                                                    Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .tactileClickable(pressedScale = 0.88f, haptic = true) { onRename(playlist) },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    XianqiIcon(XIcon.Edit, color = Palette.TextSecondary, size = 15.dp, contentDescription = "重命名")
                                                }
                                                Box(
                                                    Modifier
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .tactileClickable(pressedScale = 0.88f, haptic = true) { onDelete(playlist) },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    XianqiIcon(XIcon.Trash, color = Palette.TextSecondary, size = 15.dp, contentDescription = "删除")
                                                }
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
}

@Composable
internal fun PlaylistDetailView(
    playlist: Playlist,
    library: Library,
    currentTrackId: Long?,
    isPlayingNow: Boolean,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    coverBitmap: (Long) -> ImageBitmap?,
    onBack: () -> Unit,
    onAddTracks: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val leadStyle = coverStyleFor(playlist.items.firstOrNull()?.trackId ?: playlist.id, playlist.name)
    val topPad = contentPadding.calculateTopPadding()
    val botPad = contentPadding.calculateBottomPadding()
    val startPad = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val endPad = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)

    Column(Modifier.fillMaxSize().padding(start = startPad, end = endPad, top = topPad)) {
        val headerShape = RoundedCornerShape(24.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .clip(headerShape)
                .background(Brush.linearGradient(listOf(leadStyle.primary, leadStyle.secondary)))
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.04f)),
                    ),
                    shape = headerShape,
                )
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PlaylistCoverArt(playlist, library, coverBitmap, Modifier.size(84.dp), cornerRadius = 10.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            playlist.name,
                            color = Color.White,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${playlist.items.size} 首曲目",
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiquidGlassButton(onClick = onBack, dark = true, modifier = Modifier.height(36.dp)) {
                        Text("返回", color = Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp))
                    }
                    if (actions != null) {
                        LiquidGlassButton(
                            onClick = { actions.playTracks(playlist.items.map { it.trackId }, 0) },
                            enabled = playlist.items.isNotEmpty(),
                            tint = Color.White,
                            modifier = Modifier.height(36.dp),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                XianqiIcon(XIcon.Play, color = leadStyle.primary, size = 13.dp)
                                Text("播放全部", color = leadStyle.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                        GlassCircleButton(XIcon.Plus, "加歌", onAddTracks, size = 36.dp, iconSize = 17.dp, dark = true, enabled = library.tracks.isNotEmpty())
                        GlassCircleButton(XIcon.Edit, "重命名", onRename, size = 36.dp, iconSize = 16.dp, dark = true)
                        GlassCircleButton(XIcon.Trash, "删除", onDelete, size = 36.dp, iconSize = 16.dp, dark = true)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (playlist.items.isEmpty()) {
            EmptyStateBox(XIcon.AddToPlaylist, "歌单还是空的", "点击上方 + 号从曲库添加喜欢的音频")
        } else {
            val allTrackIds = remember(playlist.items) { playlist.items.map { it.trackId } }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = PaddingValues(bottom = botPad),
            ) {
                itemsIndexed(
                    playlist.items,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> "playlist-item" },
                ) { index, item ->
                    val track = library.track(item.trackId)
                    val isCurrent = track?.id == currentTrackId && currentTrackId != null
                    GlassSurface(
                        shape = TrackRowShape,
                        fill = if (isCurrent) Palette.AccentSoft else Palette.CardBg,
                        liquid = false,
                        elevation = if (isCurrent) 4.dp else 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isCurrent) {
                                    Modifier.border(
                                        width = 1.dp,
                                        color = Palette.Brand.copy(alpha = if (Palette.IsDark) 0.42f else 0.28f),
                                        shape = TrackRowShape,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .tactileClickable(enabled = actions != null && track != null, pressedScale = 0.985f, haptic = true) {
                                actions?.playTracks(allTrackIds, index)
                            },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = (index + 1).toString().padStart(2, '0'),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = if (isCurrent) Palette.Brand else Palette.TextSecondary.copy(alpha = 0.72f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(22.dp),
                            )
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                TrackArtwork(
                                    track?.id ?: item.trackId,
                                    track?.let(::displayTitle) ?: "?",
                                    track?.let { coverBitmap(it.id) },
                                    Modifier.fillMaxSize(),
                                    cornerRadius = 9.dp,
                                    showMonogram = !isCurrent,
                                )
                                if (isCurrent) {
                                    Box(
                                        Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.46f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PlayingEqualizerBars(isPlaying = isPlayingNow, color = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    track?.let(::displayTitle) ?: "已移除曲目",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isCurrent) Palette.Brand else Palette.TextPrimary,
                                )
                                if (track != null) {
                                    TrackMetaDurationRow(track = track, isMissing = false)
                                }
                            }
                            if (actions != null) {
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .tactileClickable(enabled = index > 0, pressedScale = 0.88f, haptic = true) {
                                            actions.edit(Move(playlist.id, item.id, -1))
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    XianqiIcon(XIcon.ArrowUp, color = if (index > 0) Palette.TextSecondary else Palette.Divider, size = 16.dp, contentDescription = "上移")
                                }
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .tactileClickable(enabled = index < playlist.items.lastIndex, pressedScale = 0.88f, haptic = true) {
                                            actions.edit(Move(playlist.id, item.id, 1))
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    XianqiIcon(XIcon.ArrowDown, color = if (index < playlist.items.lastIndex) Palette.TextSecondary else Palette.Divider, size = 16.dp, contentDescription = "下移")
                                }
                                Box(
                                    Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .tactileClickable(pressedScale = 0.88f, haptic = true) {
                                            actions.edit(Remove(playlist.id, item.id))
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    XianqiIcon(XIcon.Close, color = Palette.TextSecondary, size = 15.dp, contentDescription = "移除")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackMetaDurationRow(track: Track, isMissing: Boolean) {
    val metaText = remember(track.artist, track.album, track.filename) {
        buildList {
            if (track.artist.isNotBlank()) add(track.artist)
            if (track.album.isNotBlank()) add(track.album)
            if (isEmpty()) add(track.filename)
        }.joinToString(" · ")
    }
    val durationText = remember(track.durationMs) {
        if (track.durationMs > 0) timestamp(track.durationMs) else null
    }
    val metaColor = if (isMissing) Palette.Danger else Palette.TextSecondary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = if (isMissing) "$metaText · 无法读取" else metaText,
            style = MaterialTheme.typography.bodySmall,
            color = metaColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (durationText != null) {
            Text(
                text = "·",
                style = MaterialTheme.typography.bodySmall,
                color = metaColor.copy(alpha = 0.65f),
                maxLines = 1,
            )
            Text(
                text = durationText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = metaColor.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun RichTrackRow(
    track: Track,
    index: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    isMissing: Boolean,
    coverBitmap: ImageBitmap?,
    actions: LibraryActions?,
    multiSelect: Boolean = false,
    checked: Boolean = false,
    trailingBadge: String? = null,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    // Concentric radii: outer 18dp, vertical padding 9dp -> artwork 9dp.
    GlassSurface(
        shape = TrackRowShape,
        fill = if (isCurrent) Palette.AccentSoft else Palette.CardBg,
        liquid = false,
        elevation = if (isCurrent) 4.dp else 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isCurrent) {
                    Modifier.border(
                        width = 1.dp,
                        color = Palette.Brand.copy(alpha = if (Palette.IsDark) 0.42f else 0.28f),
                        shape = TrackRowShape,
                    )
                } else {
                    Modifier
                },
            )
            .tactileClickable(enabled = actions != null, pressedScale = 0.985f, haptic = true, onClick = onClick),
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (multiSelect) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (checked) Palette.Brand else Palette.SearchBg),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked) XianqiIcon(XIcon.Check, color = Palette.OnBrand, size = 13.dp)
                }
            } else {
                Text(
                    text = (index + 1).toString().padStart(2, '0'),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) Palette.Brand else Palette.TextSecondary.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(22.dp),
                )
            }
            Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                TrackArtwork(
                    track.id,
                    displayTitle(track),
                    coverBitmap,
                    Modifier.fillMaxSize(),
                    cornerRadius = 9.dp,
                    showMonogram = !isCurrent,
                )
                if (isCurrent) {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)).background(Color.Black.copy(alpha = 0.46f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayingEqualizerBars(isPlaying = isPlaying, color = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    displayTitle(track),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) Palette.Brand else Palette.TextPrimary,
                )
                TrackMetaDurationRow(track = track, isMissing = isMissing)
            }
            if (trailingBadge != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isCurrent) Palette.CardBg.copy(alpha = 0.72f) else Palette.SearchBg)
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        trailingBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isCurrent) Palette.Brand else Palette.TextSecondary,
                    )
                }
            }
            if (actions != null && !multiSelect) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .tactileClickable(pressedScale = 0.85f, haptic = true) { actions.edit(ToggleFavorite(track.id)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(
                            if (isFavorite) XIcon.HeartFilled else XIcon.HeartOutline,
                            color = if (isFavorite) XianqiHeartRed else Palette.TextSecondary,
                            size = 19.dp,
                            contentDescription = if (isFavorite) "取消收藏" else "收藏",
                        )
                    }
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .tactileClickable(pressedScale = 0.85f, haptic = true, onClick = onOpenMenu),
                        contentAlignment = Alignment.Center,
                    ) {
                        XianqiIcon(
                            XIcon.MoreVert,
                            color = Palette.TextSecondary,
                            size = 19.dp,
                            contentDescription = "更多操作",
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun EmptyStateBox(icon: XIcon, title: String, subtitle: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            XianqiIcon(icon, color = Palette.TextSecondary.copy(alpha = 0.55f), size = 38.dp)
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Palette.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
        }
    }
}
