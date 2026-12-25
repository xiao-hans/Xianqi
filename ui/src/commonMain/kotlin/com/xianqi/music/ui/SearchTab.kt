package com.xianqi.music.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xianqi.music.library.Track
import com.xianqi.music.player.Stage
import com.xianqi.music.ui.glass.GlassActionButton
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassTextField
import com.xianqi.music.ui.glass.LiquidSegmentedControl
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.tactileClickable

private val HotSearchTerms = listOf(
    "李荣浩", "毛不易", "陈奕迅", "林俊杰",
    "Summer", "Lo-Fi", "Piano", "Indie",
)

@Composable
internal fun SearchTab(
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    localSearchInput: String,
    onLocalSearchInputChange: (String) -> Unit,
    coverBitmap: (Long) -> ImageBitmap?,
    onOpenChart: (Chart) -> Unit,
    onOpenLocalLibrary: () -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
) {
    val onlineActions = actions as? OnlineActions
    val native = LocalNativeCatalog.current
    val search: SearchActions? = onlineActions ?: native
    var onlineMode by remember(search != null) { mutableStateOf(search != null) }
    var nativeQuery by remember { mutableStateOf("") }
    val nativeFiles = remember(native?.library, nativeQuery, onlineMode) {
        if (onlineMode) emptyList() else native?.library?.search(nativeQuery).orEmpty()
    }
    val focus = LocalFocusManager.current
    val isPlayingNow = state.playRequested && state.stage == Stage.Playing
    val localResultIds = remember(state.results) { state.results.map { it.id } }
    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    val searchedQuery = state.online.searchedQuery
    var userScrolledAway by remember(searchedQuery) { mutableStateOf(false) }
    var previousTopKey by remember(searchedQuery) { mutableStateOf<String?>(null) }
    val topSongKey = state.online.searchSongs.firstOrNull()?.key

    LaunchedEffect(isDragged, listState.firstVisibleItemIndex) {
        if (isDragged) {
            userScrolledAway = listState.firstVisibleItemIndex > 1
        }
    }
    LaunchedEffect(searchedQuery) {
        if (searchedQuery.isNotEmpty()) {
            listState.requestScrollToItem(0)
        }
    }
    LaunchedEffect(searchedQuery, topSongKey) {
        val prev = previousTopKey
        if (topSongKey != null && prev != null && topSongKey != prev &&
            SearchResultViewportRules.shouldFollowTopChange(topChanged = true, userScrolledAway = userScrolledAway)
        ) {
            listState.requestScrollToItem(0)
        }
        previousTopKey = topSongKey
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item("search-header", contentType = "header") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "搜索",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Palette.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                if (native != null) {
                    GlassChip("导入音频", compact = true, onClick = native::pick)
                }
                if (search != null) {
                    LiquidSegmentedControl(
                        items = listOf("综合", "本地"),
                        selectedIndex = if (onlineMode) 0 else 1,
                        onSelect = { onlineMode = it == 0 },
                        height = 36.dp,
                        modifier = Modifier.width(136.dp),
                    )
                }
            }
        }

        if (native?.pickerError == true) {
            item("picker-error") { Text("无法读取所选音频", color = Palette.TextSecondary) }
        }
        if (native != null && native.activeTitle != null) {
            item("native-playback") {
                Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val activeSong = native.selectedSong
                        if (activeSong != null) {
                            TrackArtwork(
                                trackId = activeSong.key.hashCode().toLong(),
                                title = activeSong.title,
                                bitmap = native.currentCover,
                                modifier = Modifier.padding(end = 10.dp).size(40.dp),
                                cornerRadius = 8.dp,
                            )
                        }
                        Text(
                            listOfNotNull(native.activeTitle, native.playback.label.takeIf(String::isNotEmpty))
                                .joinToString(" · "),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            color = Palette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (native.lyrics.lines.isNotEmpty()) {
                            GlassChip(
                                if (native.lyricsExpanded) "收起歌词" else "歌词",
                                compact = true,
                                modifier = Modifier.padding(end = 6.dp),
                            ) { native.toggleLyrics() }
                        }
                        GlassChip(
                            when (native.playback) {
                                NativeCatalog.Playback.Playing -> "暂停"
                                NativeCatalog.Playback.Loading -> "加载中"
                                else -> "播放"
                            },
                            compact = true,
                        ) { native.toggleActive() }
                    }
                    if (native.lyrics.lines.isNotEmpty()) {
                        val activeIdx = native.activeLyricIndex
                        if (native.lyricsExpanded) {
                            GlassSurface(
                                shape = RoundedCornerShape(14.dp),
                                liquid = false,
                                elevation = 1.dp,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 180.dp)
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    native.lyrics.lines.forEachIndexed { idx, line ->
                                        val isActive = idx == activeIdx
                                        Text(
                                            line.text,
                                            color = if (isActive) Palette.Brand else Palette.TextSecondary,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        } else if (native.currentLyricLine.isNotBlank()) {
                            Text(
                                native.currentLyricLine,
                                color = Palette.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
        if (onlineMode && search != null) {
            val online = state.online
            item("online-search-bar", contentType = "search-bar") {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassTextField(
                            value = online.query,
                            onValueChange = search::updateOnlineQuery,
                            placeholder = "搜索歌曲、歌手或专辑",
                            leadingIcon = XIcon.Search,
                            trailingIcon = if (online.query.isNotEmpty()) XIcon.Close else null,
                            onTrailingClick = {
                                search.updateOnlineQuery("")
                                focus.clearFocus()
                            },
                            onSearch = {
                                focus.clearFocus()
                                search.searchOnline()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        GlassActionButton(
                            text = "搜索",
                            height = 44.dp,
                            onClick = {
                                focus.clearFocus()
                                search.searchOnline()
                            },
                        )
                    }
                }
            }

            val showingSuggestions = online.query.isBlank() && online.searchSongs.isEmpty() && !online.searchBusy
            val searchPending = isOnlineSearchPending(online)
            if (showingSuggestions) {
                if (online.searchMessage.isNotBlank()) {
                    item("search-suggestion-message", contentType = "message") {
                        Text(
                            online.searchMessage,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = Palette.Brand,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        )
                    }
                }
                if (online.recentQueries.isNotEmpty()) {
                    item("search-recent", contentType = "recent-queries") {
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "最近搜索",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Palette.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassChip(
                                    text = "清空",
                                    quiet = true,
                                    compact = true,
                                    onClick = search::clearRecentQueries,
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                online.recentQueries.forEach { term ->
                                    GlassChip(
                                        text = term,
                                        compact = true,
                                        onClick = {
                                            focus.clearFocus()
                                            search.searchOnline(term)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item("search-hot-terms", contentType = "hot-terms") {
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "热门探索",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Palette.TextPrimary,
                        )
                        HotSearchTerms.chunked(4).forEach { rowTerms ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowTerms.forEach { term ->
                                    GlassSurface(
                                        shape = RoundedCornerShape(12.dp),
                                        liquid = false,
                                        elevation = 1.dp,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .tactileClickable(pressedScale = 0.96f, haptic = true) {
                                                focus.clearFocus()
                                                search.searchOnline(term)
                                            },
                                    ) {
                                        Box(Modifier.fillMaxSize().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                                            Text(
                                                term,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = Palette.TextPrimary,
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

                if (native != null) {
                    itemsIndexed(state.library.tracks, key = { _, track -> "file-${track.id}" }) { _, track ->
                        NativeResultRow(track.title, track.artist, track, native)
                    }
                } else item("search-charts", contentType = "charts") {
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "热门榜单",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Palette.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        SymmetricChartGrid(onOpenChart = onOpenChart)
                    }
                }
            } else if (online.searchBusy && online.searchSongs.isEmpty()) {
                items(6, key = { "search-skel-$it" }, contentType = { "skeleton" }) { TrackRowSkeleton() }
            } else if (searchPending) {
                item("search-pending", contentType = "empty") {
                    EmptyStateBox(
                        icon = XIcon.Search,
                        title = "点击「搜索」开始查找",
                        subtitle = "按回车也可以搜索",
                    )
                }
            } else if (online.searchSongs.isEmpty()) {
                item("search-empty", contentType = "empty") {
                    EmptyStateBox(
                        icon = XIcon.Search,
                        title = "未找到匹配曲目",
                        subtitle = online.searchMessage.ifBlank { "试试其他歌名或歌手" },
                    )
                }
            } else {
                item("search-results-header", contentType = "section-header") {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "搜索结果 · ${online.searchSongs.size} 首",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Palette.TextPrimary,
                            )
                            val headerSubtitle = if (online.searchBusy) "正在补充更多曲目…" else online.searchMessage
                            if (headerSubtitle.isNotBlank()) {
                                Text(
                                    headerSubtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Palette.TextSecondary,
                                )
                            }
                        }
                        val firstPlayable = online.searchSongs.indexOfFirst { it.source != MusicSource.Youtube }
                        if (firstPlayable >= 0 && onlineActions != null) {
                            GlassChip(
                                text = "播放全部",
                                selected = true,
                                accentSelected = true,
                                compact = true,
                                onClick = { onlineActions.playOnlineQueue(online.searchSongs, firstPlayable) },
                            )
                        }
                    }
                }
                itemsIndexed(
                    online.searchSongs,
                    key = { _, song -> "sr-${song.key}" },
                    contentType = { _, _ -> "online-track" },
                ) { idx, song ->
                    val localId = song.libraryId
                    if (onlineActions == null) {
                        if (native != null) NativeResultRow(song.title, song.artist, localId?.let(state.library::track), native, song)
                        return@itemsIndexed
                    }
                    if (localId != null) {
                        val track = state.library.track(localId) ?: return@itemsIndexed
                        val current = state.currentTrackId == localId
                        RichTrackRow(
                            track = track,
                            index = idx,
                            isCurrent = current,
                            isPlaying = current && isPlayingNow,
                            isFavorite = localId in state.library.favoriteIds,
                            isMissing = localId in state.missingTrackIds,
                            coverBitmap = coverBitmap(localId),
                            actions = actions,
                            onClick = { onlineActions.playOnlineQueue(online.searchSongs, idx) },
                            onOpenMenu = { onOpenTrackMenu(track) },
                        )
                        return@itemsIndexed
                    }
                    val isCurrent = song.key == online.current?.key
                    OnlineTrackRow(
                        song = song,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && isPlayingNow,
                        isLiked = online.shelf.contains(song),
                        actions = onlineActions,
                        showDivider = idx < online.searchSongs.lastIndex,
                        currentCover = if (isCurrent) online.cover else null,
                        onClick = { onlineActions.playOnlineQueue(online.searchSongs, idx) },
                    )
                }
            }
        } else if (native != null) {
            item("file-search") {
                GlassTextField(
                    value = nativeQuery,
                    onValueChange = { nativeQuery = it },
                    placeholder = "搜索已导入的音频",
                    leadingIcon = XIcon.Search,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
            }
            val files = nativeFiles
            if (files.isEmpty()) {
                item("file-empty") {
                    Text(if (native.library.tracks.isEmpty()) "从文件中选择音频以开始播放" else "没有匹配的歌曲",
                        color = Palette.TextSecondary)
                }
            }
            itemsIndexed(files, key = { _, track -> "local-${track.id}" }) { _, track ->
                NativeResultRow(track.title, track.artist, track, native)
            }
        } else {
            item("local-search-bar", contentType = "search-bar") {
                GlassTextField(
                    value = localSearchInput,
                    onValueChange = onLocalSearchInputChange,
                    placeholder = "搜索本地歌名、歌手、专辑或文件名",
                    leadingIcon = XIcon.Search,
                    trailingIcon = if (localSearchInput.isNotEmpty()) XIcon.Close else null,
                    onTrailingClick = {
                        onLocalSearchInputChange("")
                        focus.clearFocus()
                    },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                )
            }
            if (localSearchInput.isBlank()) {
                item("local-search-hint", contentType = "empty") {
                    GlassSurface(
                        shape = RoundedCornerShape(18.dp),
                        liquid = false,
                        elevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            XianqiIcon(XIcon.Search, color = Palette.TextSecondary.copy(alpha = 0.6f), size = 34.dp)
                            Text("检索设备里的本地音频", style = MaterialTheme.typography.titleSmall, color = Palette.TextPrimary)
                            Text(
                                "支持多词匹配标题、艺人、专辑与文件名（当前 ${state.library.tracks.size} 首）",
                                style = MaterialTheme.typography.bodySmall,
                                color = Palette.TextSecondary,
                            )
                            GlassChip("浏览本地曲库", onClick = onOpenLocalLibrary)
                        }
                    }
                }
            } else if (localSearchInput != state.query) {
                items(4, key = { "local-skel-$it" }, contentType = { "skeleton" }) { TrackRowSkeleton() }
            } else if (state.results.isEmpty()) {
                item("local-search-empty", contentType = "empty") {
                    EmptyStateBox(
                        icon = XIcon.Search,
                        title = "没有匹配的本地歌曲",
                        subtitle = "换个关键词试试，或切换到「综合」搜索",
                    )
                }
            } else {
                itemsIndexed(
                    state.results,
                    key = { _, track -> "local-sr-${track.id}" },
                    contentType = { _, _ -> "local-track" },
                ) { index, track ->
                    RichTrackRow(
                        track = track,
                        index = index,
                        isCurrent = track.id == state.currentTrackId,
                        isPlaying = isPlayingNow && track.id == state.currentTrackId,
                        isFavorite = track.id in state.library.favoriteIds,
                        isMissing = track.id in state.missingTrackIds,
                        coverBitmap = coverBitmap(track.id),
                        actions = actions,
                        onClick = {
                            focus.clearFocus()
                            actions?.playTracks(localResultIds, index)
                        },
                        onOpenMenu = { onOpenTrackMenu(track) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NativeResultRow(
    title: String,
    artist: String,
    track: Track?,
    catalog: NativeCatalog,
    song: OnlineSong? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (song != null && track == null) {
            val isCurrent = catalog.selected == null && catalog.selectedSong?.key == song.key
            val thumb by produceState(
                initialValue = catalog.cachedThumbnail(song),
                key1 = song.key,
            ) {
                if (value == null) value = catalog.thumbnail(song)
            }
            val displayBitmap = if (isCurrent) catalog.currentCover ?: thumb else thumb
            TrackArtwork(
                trackId = song.key.hashCode().toLong(),
                title = title,
                bitmap = displayBitmap,
                modifier = Modifier.padding(end = 12.dp).size(44.dp),
                cornerRadius = 9.dp,
            )
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            val aliasColor = Palette.TextSecondary
            val alias = song?.alias.orEmpty()
            val displayTitle = remember(title, alias, aliasColor) {
                formattedSongTitle(title, alias, aliasColor)
            }
            Text(displayTitle, color = Palette.TextPrimary, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist.ifBlank { "未知艺人" }, color = Palette.TextSecondary,
                style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (track != null) {
            val isCurrent = catalog.selected == track && catalog.selectedSong == null
            val label = when {
                isCurrent && catalog.playback == NativeCatalog.Playback.Playing -> "暂停"
                isCurrent && catalog.playback == NativeCatalog.Playback.Loading -> "加载中"
                else -> "播放"
            }
            GlassChip(label, compact = true) { catalog.play(track) }
        } else if (song != null && song.source != MusicSource.Youtube) {
            val isCurrent = catalog.selected == null && catalog.selectedSong?.key == song.key
            val label = when {
                isCurrent && catalog.playback == NativeCatalog.Playback.Playing -> "暂停"
                isCurrent && catalog.playback == NativeCatalog.Playback.Loading -> "加载中"
                else -> "播放"
            }
            GlassChip(label, compact = true) { catalog.playSong(song) }
        } else {
            Text("仅曲目信息", style = MaterialTheme.typography.labelSmall, color = Palette.TextSecondary)
        }
    }
}
