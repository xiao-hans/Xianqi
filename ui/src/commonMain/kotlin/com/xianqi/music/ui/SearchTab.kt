package com.xianqi.music.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
    onOpenSourcesConfig: () -> Unit,
    onOpenLocalLibrary: () -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
) {
    val onlineActions = actions as? OnlineActions
    var onlineMode by remember(onlineActions != null) { mutableStateOf(onlineActions != null) }
    val focus = LocalFocusManager.current
    val isPlayingNow = state.playRequested && state.stage == Stage.Playing
    val builtInSources = remember { MusicSource.entries.filter { it.builtIn } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item("search-header") {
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
                if (onlineActions != null) {
                    LiquidSegmentedControl(
                        items = listOf("在线", "本地"),
                        selectedIndex = if (onlineMode) 0 else 1,
                        onSelect = { onlineMode = it == 0 },
                        height = 36.dp,
                        modifier = Modifier.width(136.dp),
                    )
                }
            }
        }

        if (onlineMode && onlineActions != null) {
            val online = state.online
            item("online-search-bar") {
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
                            onValueChange = onlineActions::updateOnlineQuery,
                            placeholder = "搜索在线歌曲、歌手或关键词",
                            leadingIcon = XIcon.Search,
                            trailingIcon = if (online.query.isNotEmpty()) XIcon.Close else null,
                            onTrailingClick = {
                                onlineActions.updateOnlineQuery("")
                                focus.clearFocus()
                            },
                            onSearch = {
                                focus.clearFocus()
                                onlineActions.searchOnline()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        GlassActionButton(
                            text = "搜索",
                            height = 44.dp,
                            onClick = {
                                focus.clearFocus()
                                onlineActions.searchOnline()
                            },
                        )
                    }

                    // Symmetric 3-way segmented source selector
                    val segIndex = builtInSources.indexOf(online.source).takeIf { it >= 0 } ?: 0
                    LiquidSegmentedControl(
                        items = builtInSources.map { it.label },
                        selectedIndex = segIndex,
                        onSelect = { idx ->
                            onlineActions.configure(builtInSources[idx])
                            if (online.query.isNotBlank()) onlineActions.searchOnline()
                        },
                        height = 36.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (!online.source.builtIn) {
                        GlassSurface(
                            shape = RoundedCornerShape(12.dp),
                            liquid = false,
                            elevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "当前扩展源：${online.source.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Palette.TextSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassChip("恢复内置", compact = true) {
                                    onlineActions.configure(MusicSource.All)
                                }
                            }
                        }
                    }
                }
            }

            val showingSuggestions = online.query.isBlank() && online.searchSongs.isEmpty() && !online.searchBusy
            val searchPending = isOnlineSearchPending(online)
            if (showingSuggestions) {
                if (online.searchMessage.isNotBlank()) {
                    item("search-suggestion-message") {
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
                    item("search-recent") {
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
                                    onClick = onlineActions::clearRecentQueries,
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
                                            onlineActions.searchOnline(term)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item("search-hot-terms") {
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
                                                onlineActions.searchOnline(term)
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

                item("search-charts") {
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
                            GlassChip(
                                text = "扩展源配置",
                                quiet = true,
                                compact = true,
                                onClick = onOpenSourcesConfig,
                            )
                        }
                        SymmetricChartGrid(onOpenChart = onOpenChart)
                    }
                }
            } else if (online.searchBusy) {
                items(6, key = { "search-skel-$it" }) { TrackRowSkeleton() }
            } else if (searchPending) {
                item("search-pending") {
                    EmptyStateBox(
                        icon = XIcon.Search,
                        title = "点击「搜索」开始查找",
                        subtitle = "或按键盘回车查询在线曲库",
                    )
                }
            } else if (online.searchSongs.isEmpty()) {
                item("search-empty") {
                    EmptyStateBox(
                        icon = XIcon.Search,
                        title = "未找到匹配曲目",
                        subtitle = online.searchMessage.ifBlank { "点击「搜索」发起查询，或换个音源试试" },
                    )
                }
            } else {
                item("search-results-header") {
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
                            if (online.searchMessage.isNotBlank()) {
                                Text(
                                    online.searchMessage,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Palette.TextSecondary,
                                )
                            }
                        }
                        if (online.source != MusicSource.Youtube) {
                            GlassChip(
                                text = "播放全部",
                                selected = true,
                                accentSelected = true,
                                compact = true,
                                onClick = { onlineActions.playOnlineQueue(online.searchSongs, 0) },
                            )
                        }
                    }
                }
                itemsIndexed(online.searchSongs, key = { _, song -> "sr-${song.key}" }) { idx, song ->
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
        } else {
            item("local-search-bar") {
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
                item("local-search-hint") {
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
                items(4, key = { "local-skel-$it" }) { TrackRowSkeleton() }
            } else if (state.results.isEmpty()) {
                item("local-search-empty") {
                    EmptyStateBox(
                        icon = XIcon.Search,
                        title = "没有匹配的本地歌曲",
                        subtitle = "换个关键词试试，或切换到「在线」搜索",
                    )
                }
            } else {
                val ids = state.results.map { it.id }
                itemsIndexed(state.results, key = { _, track -> "local-sr-${track.id}" }) { index, track ->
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
                            actions?.playTracks(ids, index)
                        },
                        onOpenMenu = { onOpenTrackMenu(track) },
                    )
                }
            }
        }
    }
}
