package com.xianqi.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xianqi.music.library.LibraryEdit.*
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.player.Stage
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.ui.glass.CapsuleShape
import com.xianqi.music.ui.glass.GlassBottomDock
import com.xianqi.music.ui.glass.GlassChip
import com.xianqi.music.ui.glass.GlassCircleButton
import com.xianqi.music.ui.glass.GlassNavItem
import com.xianqi.music.ui.glass.GlassPage
import com.xianqi.music.ui.glass.GlassSideRail
import com.xianqi.music.ui.glass.GlassSurface
import com.xianqi.music.ui.glass.GlassVariant
import com.xianqi.music.ui.glass.Palette
import com.xianqi.music.ui.glass.ScrollEdgeScrim
import com.xianqi.music.ui.glass.ThemeAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

private enum class MainTab(val key: String, val label: String, val icon: XIcon) {
    Home("home", "首页", XIcon.Home),
    Library("library", "曲库", XIcon.Library),
    Playlists("playlists", "歌单", XIcon.Playlist),
    Profile("profile", "我的", XIcon.Profile),
}

private val NavItems = MainTab.entries.map { GlassNavItem(it.key, it.label, it.icon) }

@Composable
fun LibraryScreen(
    state: LibraryState = LibraryState(),
    actions: LibraryActions? = null,
    backEvents: Flow<Unit> = emptyFlow(),
    onCanPopChanged: (Boolean) -> Unit = {},
    coverBitmap: (Long) -> ImageBitmap? = { null },
) {
    var activeTab by remember { mutableStateOf(MainTab.Home) }
    var librarySubTab by remember { mutableStateOf(LibrarySubTab.Songs) }
    var searchInput by remember { mutableStateOf(state.query) }
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var showNowPlaying by remember { mutableStateOf(false) }

    var showQueueSheet by remember { mutableStateOf(false) }
    var showEffectsSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var trackMenuTarget by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistTrack by remember { mutableStateOf<Track?>(null) }
    var batchAddTrackIds by remember { mutableStateOf<List<Long>?>(null) }

    var showCreatePlaylist by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    var deleteTrackTarget by remember { mutableStateOf<Track?>(null) }
    var editMetaTarget by remember { mutableStateOf<Track?>(null) }
    var addTracksToPlaylist by remember { mutableStateOf<Playlist?>(null) }

    val selectedPlaylist = selectedPlaylistId?.let { id -> state.library.playlists.firstOrNull { it.id == id } }
    LaunchedEffect(state.library.playlists, selectedPlaylistId) {
        if (selectedPlaylistId != null && selectedPlaylist == null) selectedPlaylistId = null
    }
    LaunchedEffect(state.entries.isEmpty()) {
        if (state.entries.isEmpty()) showNowPlaying = false
    }

    val hasAnyModal = showQueueSheet || showEffectsSheet || showSleepTimerSheet ||
        trackMenuTarget != null || addToPlaylistTrack != null || batchAddTrackIds != null ||
        showCreatePlaylist || renameTarget != null || deleteTarget != null ||
        deleteTrackTarget != null || editMetaTarget != null || addTracksToPlaylist != null

    val canPop = hasAnyModal || showNowPlaying || (activeTab == MainTab.Playlists && selectedPlaylist != null)
    LaunchedEffect(canPop) { onCanPopChanged(canPop) }

    LaunchedEffect(backEvents) {
        backEvents.collect {
            when {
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
                activeTab == MainTab.Playlists && selectedPlaylistId != null -> selectedPlaylistId = null
            }
        }
    }

    LaunchedEffect(searchInput, actions) {
        if (actions == null || searchInput == state.query) return@LaunchedEffect
        if (searchInput.isBlank()) {
            actions.search("")
        } else {
            delay(180)
            actions.search(searchInput)
        }
    }

    val navigateTo: (MainTab) -> Unit = { tab ->
        activeTab = tab
        if (tab != MainTab.Playlists) selectedPlaylistId = null
    }

    val accent = ThemeAccent.fromKey(state.settings.themeAccent)
    val hasQueue = actions != null && state.entries.isNotEmpty()

    XianqiTheme(themeMode = state.settings.themeMode, accent = accent) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 640.dp
            val railWidth = 96.dp
            val contentInsets = if (isWide) {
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
                    top = 56.dp,
                    bottom = if (hasQueue) 168.dp else 102.dp,
                )
            }

            GlassPage(
                content = {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
                        MainContentHost(
                            activeTab = activeTab,
                            state = state,
                            actions = actions,
                            contentPadding = contentInsets,
                            librarySubTab = librarySubTab,
                            onSubTabChange = { librarySubTab = it },
                            searchInput = searchInput,
                            onSearchInputChange = { searchInput = it },
                            selectedPlaylist = selectedPlaylist,
                            coverBitmap = coverBitmap,
                            onNavigate = navigateTo,
                            onSelectPlaylist = {
                                activeTab = MainTab.Playlists
                                selectedPlaylistId = it?.id
                            },
                            onCreatePlaylist = { showCreatePlaylist = true },
                            onRenamePlaylist = { renameTarget = it },
                            onDeletePlaylist = { deleteTarget = it },
                            onAddTracksToPlaylist = { addTracksToPlaylist = it },
                            onOpenTrackMenu = { trackMenuTarget = it },
                            onOpenBatchAdd = { batchAddTrackIds = it },
                            onOpenEffects = { showEffectsSheet = true },
                            onOpenSleepTimer = { showSleepTimerSheet = true },
                        )
                    }
                },
                overlay = {
                    ScrollEdgeScrim(top = true, height = 44.dp)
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
                            onSelect = { item -> MainTab.entries.firstOrNull { it.key == item.key }?.let(navigateTo) },
                            onImportAudio = actions?.let { { it.importAudio() } },
                            reservedWidth = railWidth,
                            modifier = Modifier.align(Alignment.CenterStart),
                        )
                        if (actions != null && state.entries.isNotEmpty()) {
                            WidePlayerDock(
                                state = state,
                                actions = actions,
                                coverBitmap = coverBitmap,
                                onExpand = { showNowPlaying = true },
                                onOpenQueue = { showQueueSheet = true },
                                onOpenEffects = { showEffectsSheet = true },
                                onOpenSleepTimer = { showSleepTimerSheet = true },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(start = railWidth + 16.dp, end = 18.dp, bottom = 12.dp),
                            )
                        }
                    } else {
                        // Phone compact floating header
                        Row(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.statusBars)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            XianqiEmblem(
                                Modifier.size(28.dp),
                                backgroundColor = Palette.Brand,
                                waveColor = Palette.OnBrand,
                                cornerRadiusFraction = 0.28f,
                            )
                            Text(
                                "弦栖",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Palette.TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            if (actions != null) {
                                GlassCircleButton(
                                    icon = XIcon.Plus,
                                    contentDescription = "导入音乐",
                                    onClick = actions::importAudio,
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                    accentFill = Palette.Brand,
                                    tint = Palette.OnBrand,
                                )
                            }
                        }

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
                                    onExpand = { showNowPlaying = true },
                                    onOpenQueue = { showQueueSheet = true },
                                )
                            }
                            GlassBottomDock(
                                items = NavItems,
                                selectedKey = activeTab.key,
                                onSelect = { item -> MainTab.entries.firstOrNull { it.key == item.key }?.let(navigateTo) },
                            )
                        }
                    }

                    // Full-screen Now Playing overlay
                    AnimatedVisibility(
                        visible = showNowPlaying && actions != null,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(animationSpec = tween(220)),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(animationSpec = tween(180)),
                    ) {
                        if (actions != null) {
                            NowPlayingScreen(
                                state = state,
                                actions = actions,
                                coverBitmap = coverBitmap,
                                onCollapse = { showNowPlaying = false },
                                onOpenAddToPlaylist = { addToPlaylistTrack = it },
                                onOpenSleepTimer = { showSleepTimerSheet = true },
                                onOpenEffects = { showEffectsSheet = true },
                                onOpenQueue = { showQueueSheet = true },
                            )
                        }
                    }

                    // Liquid Glass modal sheets & dialogs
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
                        PlaylistNameDialog("新建歌单", "创建", "", state.library, null, { showCreatePlaylist = false }) { name ->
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

@Composable
private fun MainContentHost(
    activeTab: MainTab,
    state: LibraryState,
    actions: LibraryActions?,
    contentPadding: PaddingValues,
    librarySubTab: LibrarySubTab,
    onSubTabChange: (LibrarySubTab) -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    selectedPlaylist: Playlist?,
    coverBitmap: (Long) -> ImageBitmap?,
    onNavigate: (MainTab) -> Unit,
    onSelectPlaylist: (Playlist?) -> Unit,
    onCreatePlaylist: () -> Unit,
    onRenamePlaylist: (Playlist) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
    onAddTracksToPlaylist: (Playlist) -> Unit,
    onOpenTrackMenu: (Track) -> Unit,
    onOpenBatchAdd: (List<Long>) -> Unit,
    onOpenEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
) {
    when (activeTab) {
        MainTab.Home -> HomeTab(
            state = state,
            actions = actions,
            contentPadding = contentPadding,
            coverBitmap = coverBitmap,
            onOpenSearch = {
                onSubTabChange(LibrarySubTab.Songs)
                onNavigate(MainTab.Library)
            },
            onOpenLibrary = {
                onSubTabChange(LibrarySubTab.Songs)
                onNavigate(MainTab.Library)
            },
            onOpenFavorites = {
                onSubTabChange(LibrarySubTab.Favorites)
                onNavigate(MainTab.Library)
            },
            onOpenRecent = {
                onSubTabChange(LibrarySubTab.Recent)
                onNavigate(MainTab.Library)
            },
            onOpenArtists = {
                onSubTabChange(LibrarySubTab.Artists)
                onNavigate(MainTab.Library)
            },
            onOpenPlaylists = { onNavigate(MainTab.Playlists) },
            onOpenPlaylist = { onSelectPlaylist(it) },
            onCreatePlaylist = onCreatePlaylist,
            onOpenTrackMenu = onOpenTrackMenu,
            onToggleTheme = {
                val next = if (state.settings.themeMode == ThemeMode.Dark) ThemeMode.Light else ThemeMode.Dark
                actions?.setThemeMode(next)
            },
        )
        MainTab.Library -> LibraryMainTab(
            state = state,
            actions = actions,
            contentPadding = contentPadding,
            subTab = librarySubTab,
            onSubTabChange = onSubTabChange,
            searchInput = searchInput,
            onSearchInputChange = onSearchInputChange,
            coverBitmap = coverBitmap,
            onOpenTrackMenu = onOpenTrackMenu,
            onOpenBatchAddToPlaylist = onOpenBatchAdd,
        )
        MainTab.Playlists -> {
            if (selectedPlaylist == null) {
                PlaylistsMainTab(
                    playlists = state.library.playlists,
                    library = state.library,
                    actions = actions,
                    contentPadding = contentPadding,
                    coverBitmap = coverBitmap,
                    onOpen = { onSelectPlaylist(it) },
                    onCreate = onCreatePlaylist,
                    onRename = onRenamePlaylist,
                    onDelete = onDeletePlaylist,
                )
            } else {
                PlaylistDetailView(
                    playlist = selectedPlaylist,
                    library = state.library,
                    currentTrackId = state.currentTrackId,
                    isPlayingNow = state.playRequested && state.stage == Stage.Playing,
                    actions = actions,
                    contentPadding = contentPadding,
                    coverBitmap = coverBitmap,
                    onBack = { onSelectPlaylist(null) },
                    onAddTracks = { onAddTracksToPlaylist(selectedPlaylist) },
                    onRename = { onRenamePlaylist(selectedPlaylist) },
                    onDelete = { onDeletePlaylist(selectedPlaylist) },
                )
            }
        }
        MainTab.Profile -> SettingsTab(
            state = state,
            actions = actions,
            contentPadding = contentPadding,
            onOpenEffects = onOpenEffects,
            onOpenSleepTimer = onOpenSleepTimer,
        )
    }
}
