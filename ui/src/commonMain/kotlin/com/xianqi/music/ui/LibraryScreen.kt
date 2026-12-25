package com.xianqi.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xianqi.music.library.LibraryEdit.*
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.player.Stage
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.CapsuleShape
import com.xianqi.music.ui.glass.GlassBottomDock
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassNavItem
import com.xianqi.music.ui.glass.GlassPage
import com.xianqi.music.ui.glass.GlassSideRail
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassVariant
import com.xianqi.music.ui.glass.LiquidSegmentedControl
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.ScrollEdgeScrim
import com.xianqi.music.ui.glass.ThemeAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

private enum class MainTab(val key: String, val label: String, val icon: XIcon) {
    Discover("discover", "发现", XIcon.Home),
    Search("search", "搜索", XIcon.Search),
    Library("library", "曲库", XIcon.Library),
    Profile("profile", "我的", XIcon.Profile),
}

private enum class LibrarySection(val label: String) {
    OnlinePlaylists("在线歌单"),
    LocalSongs("本地歌曲"),
    LocalPlaylists("本地歌单"),
}

private val NavItems = MainTab.entries.map { GlassNavItem(it.key, it.label, it.icon) }

internal fun syncLocalSearchInput(currentInput: String, lastSubmitted: String, resolvedQuery: String): String =
    if (resolvedQuery == lastSubmitted) currentInput else resolvedQuery

internal fun bottomContentClearance(hasQueue: Boolean, navBottom: Dp): Dp =
    navBottom.coerceAtMost(56.dp) + 4.dp + 62.dp + 10.dp + 16.dp +
        if (hasQueue) 58.dp + 6.dp else 0.dp

@Composable
fun LibraryScreen(
    state: LibraryState = LibraryState(),
    actions: LibraryActions? = null,
    backEvents: Flow<Unit> = emptyFlow(),
    onCanPopChanged: (Boolean) -> Unit = {},
    coverBitmap: (Long) -> ImageBitmap? = { null },
    onNowPlayingChanged: (Boolean) -> Unit = {},
    positionMsFlow: StateFlow<Long>? = null,
) {
    val hasOnline = actions is OnlineActions
    val nativeCatalog = LocalNativeCatalog.current
    var activeTab by remember { mutableStateOf(if (nativeCatalog != null) MainTab.Search else MainTab.Discover) }
    var librarySection by remember(hasOnline) {
        mutableStateOf(if (hasOnline) LibrarySection.OnlinePlaylists else LibrarySection.LocalSongs)
    }
    var librarySubTab by remember { mutableStateOf(LibrarySubTab.Songs) }
    var searchInput by remember { mutableStateOf(state.query) }
    var submittedSearch by remember { mutableStateOf(state.query) }
    var activeChart by remember { mutableStateOf<Chart?>(null) }
    var selectedOnlinePlaylist by remember { mutableStateOf<String?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var showNowPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(showNowPlaying, actions) {
        onNowPlayingChanged(showNowPlaying && actions != null)
    }

    var showQueueSheet by remember { mutableStateOf(false) }
    var showEffectsSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var trackMenuTarget by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var batchAddTrackIds by remember { mutableStateOf<List<Long>?>(null) }

    var showCreatePlaylist by remember { mutableStateOf(false) }
    var showCreateOnlinePlaylist by remember { mutableStateOf(false) }
    var deleteOnlinePlaylistTarget by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTrackTarget by remember { mutableStateOf<Track?>(null) }
    var editMetaTarget by remember { mutableStateOf<Track?>(null) }
    var addTracksToPlaylist by remember { mutableStateOf<Playlist?>(null) }

    // Auto-load discover feed once both actions and persisted state are ready
    LaunchedEffect(
        actions,
        state.ready,
        state.online.mixSongs.isEmpty(),
        state.online.mixBusy,
        state.online.mixFailed,
    ) {
        if (actions is OnlineActions && shouldAutoLoadDiscover(state)) {
            actions.loadDiscover(force = false)
        }
    }

    val selectedPlaylist = remember(selectedPlaylistId, state.library.playlists) {
        selectedPlaylistId?.let { id -> state.library.playlists.firstOrNull { it.id == id } }
    }
    LaunchedEffect(state.library.playlists, selectedPlaylistId) {
        if (selectedPlaylistId != null && selectedPlaylist == null) selectedPlaylistId = null
    }
    LaunchedEffect(state.entries.isEmpty()) {
        if (state.entries.isEmpty()) showNowPlaying = false
    }

    val hasAnyModal = showQueueSheet || showEffectsSheet || showSleepTimerSheet ||
        trackMenuTarget != null || addToPlaylistTrack != null || batchAddTrackIds != null ||
        showCreatePlaylist || showCreateOnlinePlaylist || deleteOnlinePlaylistTarget != null ||
        renameTarget != null || deleteTarget != null || deleteTrackTarget != null ||
        editMetaTarget != null || addTracksToPlaylist != null

    val playlistEditor by rememberUpdatedState(state.online.editing)
    val switching by rememberUpdatedState(state.online.switching)
    val hasSubPage = activeChart != null || selectedOnlinePlaylist != null || selectedPlaylist != null
    val canPop = switching || playlistEditor != null || hasAnyModal || showNowPlaying || hasSubPage
    LaunchedEffect(canPop) { onCanPopChanged(canPop) }

    LaunchedEffect(backEvents) {
        backEvents.collect {
            when {
                switching -> (actions as? OnlineActions)?.dismissAlternatives()
                playlistEditor != null -> (actions as? OnlineActions)?.choosePlaylist(null)
                deleteOnlinePlaylistTarget != null -> deleteOnlinePlaylistTarget = null
                showCreateOnlinePlaylist -> showCreateOnlinePlaylist = false
                addTracksToPlaylist != null -> addTracksToPlaylist = null
                editMetaTarget != null -> editMetaTarget = null
                deleteTrackTarget != null -> deleteTrackTarget = null
                deleteTarget != null -> deleteTarget = null
                renameTarget != null -> renameTarget = null
                showCreatePlaylist -> showCreatePlaylist = false
                batchAddTrackIds != null -> batchAddTrackIds = null
                addToPlaylistTrack != null -> addToPlaylistTrack = null
                trackMenuTarget != null -> trackMenuTarget = null
                showSleepTimerSheet -> showSleepTimerSheet = false
                showEffectsSheet -> showEffectsSheet = false
                showQueueSheet -> showQueueSheet = false
                showNowPlaying -> showNowPlaying = false
                activeChart != null -> activeChart = null
                selectedOnlinePlaylist != null -> selectedOnlinePlaylist = null
                selectedPlaylistId != null -> selectedPlaylistId = null
            }
        }
    }

    LaunchedEffect(searchInput, actions) {
        if (actions == null || searchInput == state.query) return@LaunchedEffect
        if (searchInput.isBlank()) {
            actions.search("")
        } else {
            delay(180)
            submittedSearch = searchInput
            actions.search(searchInput)
        }
    }
    LaunchedEffect(state.query) {
        searchInput = syncLocalSearchInput(searchInput, submittedSearch, state.query)
        submittedSearch = state.query
    }

    val navigateTo: (MainTab) -> Unit = remember {
        { tab ->
            activeTab = tab
            activeChart = null
            if (tab != MainTab.Library) {
                selectedPlaylistId = null
                selectedOnlinePlaylist = null
            }
        }
    }

    val openChart: (Chart) -> Unit = remember(actions) {
        { chart ->
            activeChart = chart
            (actions as? OnlineActions)?.loadChart(chart)
        }
    }

    val openOnlinePlaylistDetail: (String) -> Unit = remember {
        { name ->
            activeChart = null
            activeTab = MainTab.Library
            librarySection = LibrarySection.OnlinePlaylists
            selectedOnlinePlaylist = name
            selectedPlaylistId = null
        }
    }

    val onLibrarySectionChange: (LibrarySection) -> Unit = remember {
        {
            librarySection = it
            selectedOnlinePlaylist = null
            selectedPlaylistId = null
        }
    }
    val onSubTabChange: (LibrarySubTab) -> Unit = remember { { librarySubTab = it } }
    val onSearchInputChange: (String) -> Unit = remember { { searchInput = it } }
    val onExpandPlayer: () -> Unit = remember { { showNowPlaying = true } }
    val onCollapsePlayer: () -> Unit = remember { { showNowPlaying = false } }
    val onSelectOnlinePlaylist: (String?) -> Unit = remember { { selectedOnlinePlaylist = it } }
    val onBackFromChart: () -> Unit = remember { { activeChart = null } }
    val onOpenOnlineLiked: () -> Unit = remember(openOnlinePlaylistDetail) { { openOnlinePlaylistDetail(LIKED) } }
    val onSelectPlaylist: (Playlist?) -> Unit = remember {
        {
            activeChart = null
            activeTab = MainTab.Library
            librarySection = LibrarySection.LocalPlaylists
            selectedOnlinePlaylist = null
            selectedPlaylistId = it?.id
        }
    }
    val onCreatePlaylist: () -> Unit = remember { { showCreatePlaylist = true } }
    val onCreateOnlinePlaylist: () -> Unit = remember { { showCreateOnlinePlaylist = true } }
    val onDeleteOnlinePlaylist: (String) -> Unit = remember { { deleteOnlinePlaylistTarget = it } }
    val onRenamePlaylist: (Playlist) -> Unit = remember { { renameTarget = it } }
    val onDeletePlaylist: (Playlist) -> Unit = remember { { deleteTarget = it } }
    val onAddTracksToPlaylist: (Playlist) -> Unit = remember { { addTracksToPlaylist = it } }
    val onOpenTrackMenu: (Track) -> Unit = remember { { trackMenuTarget = it } }
    val onOpenBatchAdd: (List<Long>) -> Unit = remember { { batchAddTrackIds = it } }
    val onOpenEffects: () -> Unit = remember { { showEffectsSheet = true } }
    val onOpenSleepTimer: () -> Unit = remember { { showSleepTimerSheet = true } }
    val onOpenQueue: () -> Unit = remember { { showQueueSheet = true } }
    val onOpenAddToPlaylist: (Track) -> Unit = remember { { addToPlaylistTrack = it } }
    val onNavSelect: (GlassNavItem) -> Unit = remember(navigateTo) {
        { item -> MainTab.entries.firstOrNull { it.key == item.key }?.let(navigateTo) }
    }
    val onImportAudio: (() -> Unit)? = remember(actions, nativeCatalog) {
        actions?.let { { it.importAudio() } } ?: nativeCatalog?.let { { navigateTo(MainTab.Search); it.pick() } }
    }

    val nowPlayingTransition = updateTransition(
        targetState = showNowPlaying && actions != null,
        label = "nowPlaying",
    )
    val isFullyCoveredByNowPlaying = nowPlayingTransition.currentState && nowPlayingTransition.targetState

    val accent = ThemeAccent.fromKey(state.settings.themeAccent)
    val hasQueue = actions != null && state.entries.isNotEmpty()

    CompositionLocalProvider(LocalPlaybackPositionMs provides positionMsFlow) {
        XianqiTheme(themeMode = state.settings.themeMode, accent = accent) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val isWide = maxWidth >= 640.dp
                val railWidth = 96.dp
                val density = LocalDensity.current
                val navBottom = WindowInsets.navigationBars.getBottom(density)
                    .let { with(density) { it.toDp() } }
                val contentInsets = remember(isWide, navBottom, hasQueue) {
                    if (isWide) {
                        PaddingValues(
                            start = railWidth + 18.dp,
                            end = 20.dp,
                            top = 18.dp,
                            bottom = if (hasQueue) 114.dp else 28.dp,
                        )
                    } else {
                        PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = bottomContentClearance(hasQueue, navBottom),
                        )
                    }
                }

                GlassPage(
                    captureBackdrop = !isFullyCoveredByNowPlaying || hasAnyModal || switching || playlistEditor != null,
                    content = {
                        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
                            MainContentHost(
                                active = !isFullyCoveredByNowPlaying,
                                activeTab = activeTab,
                                activeChart = activeChart,
                                librarySection = librarySection,
                                onLibrarySectionChange = onLibrarySectionChange,
                                state = state,
                                actions = actions,
                                contentPadding = contentInsets,
                                librarySubTab = librarySubTab,
                                onSubTabChange = onSubTabChange,
                                searchInput = searchInput,
                                onSearchInputChange = onSearchInputChange,
                                onExpandPlayer = onExpandPlayer,
                                selectedOnlinePlaylist = selectedOnlinePlaylist,
                                onSelectOnlinePlaylist = onSelectOnlinePlaylist,
                                selectedPlaylist = selectedPlaylist,
                                coverBitmap = coverBitmap,
                                onNavigate = navigateTo,
                                onOpenChart = openChart,
                                onBackFromChart = onBackFromChart,
                                onOpenOnlineLiked = onOpenOnlineLiked,
                                onSelectPlaylist = onSelectPlaylist,
                                onCreatePlaylist = onCreatePlaylist,
                                onCreateOnlinePlaylist = onCreateOnlinePlaylist,
                                onDeleteOnlinePlaylist = onDeleteOnlinePlaylist,
                                onRenamePlaylist = onRenamePlaylist,
                                onDeletePlaylist = onDeletePlaylist,
                                onAddTracksToPlaylist = onAddTracksToPlaylist,
                                onOpenTrackMenu = onOpenTrackMenu,
                                onOpenBatchAdd = onOpenBatchAdd,
                                onOpenEffects = onOpenEffects,
                                onOpenSleepTimer = onOpenSleepTimer,
                            )
                        }
                    },
                    overlay = {
                        ScrollEdgeScrim(top = true, height = 28.dp)
                        ScrollEdgeScrim(top = false, height = if (isWide) 108.dp else 132.dp)

                        // Floating notice pill at top center
                        state.notice?.let { msg ->
                            GlassSurface(
                                shape = CapsuleShape,
                                variant = GlassVariant.Thick,
                                elevation = 14.dp,
                                liquid = true,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .padding(top = 10.dp, start = if (isWide) railWidth + 24.dp else 16.dp, end = 16.dp)
                                    .widthIn(max = 560.dp),
                            ) {
                                Row(
                                    Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        msg,
                                        color = Palette.TextPrimary,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (actions != null) {
                                        GlassChip(
                                            text = "知道了",
                                            compact = true,
                                            selected = true,
                                            accentSelected = true,
                                            onClick = actions::clearNotice,
                                        )
                                    }
                                }
                            }
                        }

                        if (isWide) {
                            GlassSideRail(
                                items = NavItems,
                                selectedKey = activeTab.key,
                                onSelect = onNavSelect,
                                onImportAudio = onImportAudio,
                                reservedWidth = railWidth,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                            if (actions != null && state.entries.isNotEmpty()) {
                                WidePlayerDock(
                                    state = state,
                                    actions = actions,
                                    coverBitmap = coverBitmap,
                                    onExpand = onExpandPlayer,
                                    onOpenQueue = onOpenQueue,
                                    onOpenEffects = onOpenEffects,
                                    onOpenSleepTimer = onOpenSleepTimer,
                                    active = !isFullyCoveredByNowPlaying,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .windowInsetsPadding(WindowInsets.navigationBars)
                                        .padding(start = railWidth + 16.dp, end = 18.dp, bottom = 12.dp),
                                )
                            }
                        } else {
                            Column(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (actions != null && state.entries.isNotEmpty()) {
                                    CompactMiniPlayer(
                                        state = state,
                                        actions = actions,
                                        coverBitmap = coverBitmap,
                                        onExpand = onExpandPlayer,
                                        onOpenQueue = onOpenQueue,
                                        active = !isFullyCoveredByNowPlaying,
                                    )
                                }
                                GlassBottomDock(
                                    items = NavItems,
                                    selectedKey = activeTab.key,
                                    onSelect = onNavSelect,
                                )
                            }
                        }

                        // Full-screen Now Playing overlay
                        nowPlayingTransition.AnimatedVisibility(
                            visible = { it },
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(animationSpec = tween(220)),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(animationSpec = tween(180)),
                        ) {
                            if (actions != null) {
                                NowPlayingScreen(
                                    state = state,
                                    actions = actions,
                                    coverBitmap = coverBitmap,
                                    onCollapse = onCollapsePlayer,
                                    onOpenAddToPlaylist = onOpenAddToPlaylist,
                                    onOpenSleepTimer = onOpenSleepTimer,
                                    onOpenEffects = onOpenEffects,
                                    onOpenQueue = onOpenQueue,
                                )
                            }
                        }

                        // Liquid Glass modal sheets & dialogs
                        if (state.online.switching && actions is OnlineActions) SourceDialog(state.online, actions)
                        val editing = state.online.editing
                        if (editing != null && actions is OnlineActions) {
                            OnlinePlaylistDialog(state.online.shelf, editing, actions) { actions.choosePlaylist(null) }
                        }
                        if (showCreateOnlinePlaylist && actions is OnlineActions) {
                            CreateOnlinePlaylistDialog(
                                shelf = state.online.shelf,
                                onDismiss = { showCreateOnlinePlaylist = false },
                                onCreate = { name ->
                                    actions.createOnlinePlaylist(name)
                                    showCreateOnlinePlaylist = false
                                },
                            )
                        }
                        val delOnlineList = deleteOnlinePlaylistTarget
                        if (delOnlineList != null && actions is OnlineActions) {
                            LiquidConfirmModal(
                                title = "删除在线歌单",
                                message = "确定删除在线歌单「$delOnlineList」吗？红心收藏和其他歌单不受影响。",
                                confirmText = "删除",
                                onDismiss = { deleteOnlinePlaylistTarget = null },
                                onConfirm = {
                                    actions.deleteOnlinePlaylist(delOnlineList)
                                    if (selectedOnlinePlaylist == delOnlineList) selectedOnlinePlaylist = null
                                    deleteOnlinePlaylistTarget = null
                                },
                            )
                        }
                        if (showQueueSheet && actions != null) {
                            QueueBottomSheet(state, actions, onDismiss = { showQueueSheet = false })
                        }
                        if (showEffectsSheet && actions != null) {
                            AudioEffectsBottomSheet(state.settings, actions, onDismiss = { showEffectsSheet = false })
                        }
                        if (showSleepTimerSheet && actions != null) {
                            SleepTimerBottomSheet(state.sleepTimer, actions::setSleepTimer, onDismiss = { showSleepTimerSheet = false })
                        }
                        val menuTrack = trackMenuTarget
                        if (menuTrack != null && actions != null) {
                            val isFav = menuTrack.id in state.library.favoriteIds
                            TrackActionBottomSheet(
                                track = menuTrack,
                                isFavorite = isFav,
                                coverBitmap = coverBitmap(menuTrack.id),
                                onDismiss = { trackMenuTarget = null },
                                onPlayNext = { actions.playNext(menuTrack.id); trackMenuTarget = null },
                                onEnqueue = { actions.enqueue(menuTrack.id); trackMenuTarget = null },
                                onToggleFavorite = { actions.edit(ToggleFavorite(menuTrack.id)); trackMenuTarget = null },
                                onAddToPlaylist = { addToPlaylistTrack = menuTrack; trackMenuTarget = null },
                                onEditMeta = { editMetaTarget = menuTrack; trackMenuTarget = null },
                                onImportLyrics = { actions.importLyrics(menuTrack.id); trackMenuTarget = null },
                                onDelete = { deleteTrackTarget = menuTrack; trackMenuTarget = null },
                            )
                        }
                        val addTrack = addToPlaylistTrack
                        if (addTrack != null && actions != null) {
                            AddToPlaylistBottomSheet(
                                title = displayTitle(addTrack),
                                library = state.library,
                                coverBitmap = coverBitmap,
                                onDismiss = { addToPlaylistTrack = null },
                                onAppend = { listId -> actions.edit(Append(listId, addTrack.id)); addToPlaylistTrack = null },
                                onCreateAndAppend = { name -> actions.edit(Create(name, addTrack.id)); addToPlaylistTrack = null },
                            )
                        }
                        val batchIds = batchAddTrackIds
                        if (batchIds != null && actions != null) {
                            AddToPlaylistBottomSheet(
                                title = "批量添加 ${batchIds.size} 首曲目",
                                library = state.library,
                                coverBitmap = coverBitmap,
                                onDismiss = { batchAddTrackIds = null },
                                onAppend = { listId -> actions.edit(BatchAppend(listId, batchIds)); batchAddTrackIds = null },
                                onCreateAndAppend = { name ->
                                    actions.edit(Create(name, trackIds = batchIds))
                                    batchAddTrackIds = null
                                },
                            )
                        }
                        if (showCreatePlaylist && actions != null) {
                            PlaylistNameDialog("新建本地歌单", "创建", "", state.library, null, { showCreatePlaylist = false }) { name ->
                                actions.edit(Create(name))
                                showCreatePlaylist = false
                            }
                        }
                        val renaming = renameTarget
                        if (renaming != null && actions != null) {
                            PlaylistNameDialog("重命名歌单", "保存", renaming.name, state.library, renaming.id, { renameTarget = null }) { name ->
                                actions.edit(Rename(renaming.id, name))
                                renameTarget = null
                            }
                        }
                        val deleting = deleteTarget
                        if (deleting != null && actions != null) {
                            LiquidConfirmModal(
                                title = "删除歌单",
                                message = "确定删除「${deleting.name}」吗？不会删除曲库里的音频。",
                                confirmText = "删除",
                                onDismiss = { deleteTarget = null },
                                onConfirm = {
                                    actions.edit(Delete(deleting.id))
                                    if (selectedPlaylistId == deleting.id) selectedPlaylistId = null
                                    deleteTarget = null
                                },
                            )
                        }
                        val deletingTrack = deleteTrackTarget
                        if (deletingTrack != null && actions != null) {
                            LiquidConfirmModal(
                                title = "从曲库移除",
                                message = "确定将「${displayTitle(deletingTrack)}」从曲库、收藏、歌单和队列中移除吗？不会删除设备上的原文件。",
                                confirmText = "移除",
                                onDismiss = { deleteTrackTarget = null },
                                onConfirm = {
                                    actions.edit(DeleteTrack(deletingTrack.id))
                                    deleteTrackTarget = null
                                },
                            )
                        }
                        val editMeta = editMetaTarget
                        if (editMeta != null && actions != null) {
                            EditTrackMetaDialog(
                                track = editMeta,
                                onDismiss = { editMetaTarget = null },
                                onSave = { title, artist, album ->
                                    actions.edit(UpdateTrackMeta(editMeta.id, title, artist, album))
                                    editMetaTarget = null
                                },
                            )
                        }
                        val appendList = addTracksToPlaylist
                        if (appendList != null && actions != null) {
                            AddTracksFromLibraryDialog(
                                playlist = appendList,
                                tracks = state.library.tracks,
                                coverBitmap = coverBitmap,
                                onDismiss = { addTracksToPlaylist = null },
                                onAdd = { trackId -> actions.edit(Append(appendList.id, trackId)); addTracksToPlaylist = null },
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun MainContentHost(
    active: Boolean = true,
    activeTab: MainTab,
    activeChart: Chart?,
    librarySection: LibrarySection,
    onLibrarySectionChange: (LibrarySection) -> Unit,
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    librarySubTab: LibrarySubTab,
    onSubTabChange: (LibrarySubTab) -> Unit,
    onExpandPlayer: () -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    selectedOnlinePlaylist: String?,
    onSelectOnlinePlaylist: (String?) -> Unit,
    selectedPlaylist: Playlist?,
    coverBitmap: (Long) -> ImageBitmap?,
    onNavigate: (MainTab) -> Unit,
    onOpenChart: (Chart) -> Unit,
    onBackFromChart: () -> Unit,
    onOpenOnlineLiked: () -> Unit,
    onSelectPlaylist: (Playlist?) -> Unit,
    onCreatePlaylist: () -> Unit,
    onCreateOnlinePlaylist: () -> Unit,
    onDeleteOnlinePlaylist: (String) -> Unit,
    onRenamePlaylist: (Playlist) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
    onAddTracksToPlaylist: (Playlist) -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
    onOpenBatchAdd: (List<Long>) -> Unit,
    onOpenEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
) {
    CompositionLocalProvider(LocalBackgroundAnimationsActive provides active) {
        val onlineActions = actions as? OnlineActions
        val isPlayingNow = state.playRequested && state.stage == Stage.Playing

        val onOpenSearch = remember(onNavigate) { { onNavigate(MainTab.Search) } }
        val onOpenLocalLibrary = remember(onLibrarySectionChange, onSubTabChange, onNavigate) {
            {
                onLibrarySectionChange(LibrarySection.LocalSongs)
                onSubTabChange(LibrarySubTab.Songs)
                onNavigate(MainTab.Library)
            }
        }
        val onOpenFavorites = remember(onLibrarySectionChange, onSubTabChange, onNavigate) {
            {
                onLibrarySectionChange(LibrarySection.LocalSongs)
                onSubTabChange(LibrarySubTab.Favorites)
                onNavigate(MainTab.Library)
            }
        }
        val onOpenRecent = remember(onLibrarySectionChange, onSubTabChange, onNavigate) {
            {
                onLibrarySectionChange(LibrarySection.LocalSongs)
                onSubTabChange(LibrarySubTab.Recent)
                onNavigate(MainTab.Library)
            }
        }
        val onOpenArtists = remember(onLibrarySectionChange, onSubTabChange, onNavigate) {
            {
                onLibrarySectionChange(LibrarySection.LocalSongs)
                onSubTabChange(LibrarySubTab.Artists)
                onNavigate(MainTab.Library)
            }
        }
        val onOpenPlaylists = remember(onLibrarySectionChange, onNavigate) {
            {
                onLibrarySectionChange(LibrarySection.LocalPlaylists)
                onNavigate(MainTab.Library)
            }
        }
            val onToggleTheme = remember(state.settings.themeMode, actions) {
            {
                val next = if (state.settings.themeMode == ThemeMode.Dark) ThemeMode.Light else ThemeMode.Dark
                actions?.setThemeMode(next)
                Unit
            }
        }

        // Shared overlay sub-page: Chart Detail (reachable from Discover or Search)
        if (activeChart != null && onlineActions != null) {
            OnlineChartDetailView(
                chart = activeChart,
                state = state.online,
                isPlaying = isPlayingNow,
                actions = onlineActions,
                contentPadding = contentPadding,
                onBack = onBackFromChart,
            )
            return@CompositionLocalProvider
        }

        when (activeTab) {
            MainTab.Discover -> HomeTab(
                state = state,
                actions = actions,
                contentPadding = contentPadding,
                coverBitmap = coverBitmap,
                onOpenSearch = onOpenSearch,
                onOpenChart = onOpenChart,
                onOpenOnlineLiked = onOpenOnlineLiked,
                onExpandPlayer = onExpandPlayer,
                onOpenLibrary = onOpenLocalLibrary,
                onOpenFavorites = onOpenFavorites,
                onOpenRecent = onOpenRecent,
                onOpenArtists = onOpenArtists,
                onOpenPlaylists = onOpenPlaylists,
                onOpenPlaylist = onSelectPlaylist,
                onCreatePlaylist = onCreatePlaylist,
                onToggleTheme = onToggleTheme,
            )
            MainTab.Search -> SearchTab(
                state = state,
                actions = actions,
                contentPadding = contentPadding,
                localSearchInput = searchInput,
                onLocalSearchInputChange = onSearchInputChange,
                coverBitmap = coverBitmap,
                onOpenChart = onOpenChart,
                onOpenLocalLibrary = onOpenLocalLibrary,
                onOpenTrackMenu = onOpenTrackMenu,
            )
            MainTab.Library -> {
                if (selectedOnlinePlaylist != null && onlineActions != null) {
                    val onBackOnline = remember(onSelectOnlinePlaylist) { { onSelectOnlinePlaylist(null) } }
                    val onDeleteCurrentOnline = remember(onDeleteOnlinePlaylist, selectedOnlinePlaylist) {
                        { onDeleteOnlinePlaylist(selectedOnlinePlaylist) }
                    }
                    val onDiscover = remember(onSelectOnlinePlaylist, onNavigate) {
                        {
                            onSelectOnlinePlaylist(null)
                            onNavigate(MainTab.Discover)
                        }
                    }
                    OnlinePlaylistDetailView(
                        name = selectedOnlinePlaylist,
                        state = state.online,
                        isPlaying = isPlayingNow,
                        actions = onlineActions,
                        contentPadding = contentPadding,
                        onBack = onBackOnline,
                        onDelete = onDeleteCurrentOnline,
                        onDiscover = onDiscover,
                    )
                } else if (selectedPlaylist != null) {
                    val onBackPl = remember(onSelectPlaylist) { { onSelectPlaylist(null) } }
                    val onAddPl = remember(onAddTracksToPlaylist, selectedPlaylist) { { onAddTracksToPlaylist(selectedPlaylist) } }
                    val onRenamePl = remember(onRenamePlaylist, selectedPlaylist) { { onRenamePlaylist(selectedPlaylist) } }
                    val onDeletePl = remember(onDeletePlaylist, selectedPlaylist) { { onDeletePlaylist(selectedPlaylist) } }
                    PlaylistDetailView(
                        playlist = selectedPlaylist,
                        library = state.library,
                        currentTrackId = state.currentTrackId,
                        isPlayingNow = isPlayingNow,
                        actions = actions,
                        contentPadding = contentPadding,
                        coverBitmap = coverBitmap,
                        onBack = onBackPl,
                        onAddTracks = onAddPl,
                        onRename = onRenamePl,
                        onDelete = onDeletePl,
                    )
                } else {
                    val hasOnlineActions = onlineActions != null
                    val sections = remember(hasOnlineActions) {
                        if (hasOnlineActions) LibrarySection.entries
                        else listOf(LibrarySection.LocalSongs, LibrarySection.LocalPlaylists)
                    }
                    val sectionLabels = remember(sections) { sections.map { it.label } }
                    val safeSection = if (librarySection in sections) librarySection else sections.first()
                    val topPad = contentPadding.calculateTopPadding()
                    val botPad = contentPadding.calculateBottomPadding()
                    val startPad = contentPadding.calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
                    val endPad = contentPadding.calculateEndPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
                    val childPadding = remember(startPad, endPad, botPad) {
                        PaddingValues(start = startPad, end = endPad, top = 4.dp, bottom = botPad)
                    }
                    val shelfBottomPadding = remember(botPad) {
                        PaddingValues(top = 6.dp, bottom = botPad)
                    }

                    Column(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = startPad, end = endPad, top = topPad, bottom = 6.dp),
                        ) {
                            LiquidSegmentedControl(
                                items = sectionLabels,
                                selectedIndex = sections.indexOf(safeSection).coerceAtLeast(0),
                                onSelect = { idx -> onLibrarySectionChange(sections[idx]) },
                                height = 38.dp,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        when (safeSection) {
                            LibrarySection.OnlinePlaylists -> {
                                if (onlineActions != null) {
                                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = startPad)) {
                                        OnlineShelfTab(
                                            shelf = state.online.shelf,
                                            actions = onlineActions,
                                            bottomPadding = shelfBottomPadding,
                                            onOpenPlaylist = onSelectOnlinePlaylist,
                                            onCreatePlaylist = onCreateOnlinePlaylist,
                                            onDeletePlaylist = onDeleteOnlinePlaylist,
                                        )
                                    }
                                }
                            }
                            LibrarySection.LocalSongs -> LibraryMainTab(
                                state = state,
                                actions = actions,
                                contentPadding = childPadding,
                                subTab = librarySubTab,
                                onSubTabChange = onSubTabChange,
                                searchInput = searchInput,
                                onSearchInputChange = onSearchInputChange,
                                coverBitmap = coverBitmap,
                                onOpenTrackMenu = onOpenTrackMenu,
                                onOpenBatchAddToPlaylist = onOpenBatchAdd,
                            )
                            LibrarySection.LocalPlaylists -> PlaylistsMainTab(
                                playlists = state.library.playlists,
                                library = state.library,
                                actions = actions,
                                contentPadding = childPadding,
                                coverBitmap = coverBitmap,
                                onOpen = onSelectPlaylist,
                                onCreate = onCreatePlaylist,
                                onRename = onRenamePlaylist,
                                onDelete = onDeletePlaylist,
                            )
                        }
                    }
                }
            }
            MainTab.Profile -> SettingsTab(
                state = state,
                actions = actions,
                contentPadding = contentPadding,
                onOpenEffects = onOpenEffects,
                onOpenSleepTimer = onOpenSleepTimer,
                onOpenOnlineLiked = onOpenOnlineLiked,
                onOpenSearch = onOpenSearch,
            )
        }
    }
}
