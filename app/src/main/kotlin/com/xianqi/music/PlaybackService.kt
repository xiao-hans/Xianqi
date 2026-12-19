package com.xianqi.music

import android.content.Intent
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.xianqi.music.library.Library
import com.xianqi.music.library.LibraryEdit
import com.xianqi.music.library.Track
import com.xianqi.music.player.*
import com.xianqi.music.ui.LibraryState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.Executors

/** UI commands and system transport commands share the same player on the application looper. */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val audioEffects = AudioEffectsController()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val io = Executors.newSingleThreadExecutor()
    private val ioDispatcher = io.asCoroutineDispatcher()
    private val store by lazy { QueueStore(applicationContext) }
    private val screen = MutableStateFlow(LibraryState(notice = "正在读取曲库…"))

    private var catalog = Catalog(Library(), emptyMap())
    private var settings = AppSettings()
    private var sleepTimer = SleepTimerState()
    private var missingTrackIds = emptySet<Long>()
    private var coverPaths = emptyMap<Long, String>()
    private var items = emptyList<LocalItem>()
    private var queueEntries = emptyList<QueueEntry>()
    private var currentQuery = ""
    private var resolvedQuery = ""
    private var searchResults = emptyList<Track>()
    private var catalogVersion = 0L
    private var searchVersion = 0L
    private var searchJob: Job? = null
    private var sleepJob: Job? = null
    private var lastRecordedEntryId: String? = null

    private var playback = PlaybackState()
    private var ticker: Job? = null
    private var loaded = false
    private var notice: String? = null

    inner class Controls : Binder() {
        val state = screen.asStateFlow()

        fun coverPathFor(trackId: Long): String? = coverPaths[trackId]

        fun add(uris: List<Uri>) {
            if (uris.isEmpty()) return
            io.execute {
                val imported = uris.mapNotNull { applicationContext.readDocument(it) }
                imported.forEach { doc ->
                    applicationContext.cacheCoverArt(doc.uri, doc.coverBytes)
                }
                val updated = try {
                    if (imported.isNotEmpty()) {
                        store.importFiles(imported)
                        store.catalog()
                    } else null
                } catch (_: SQLiteException) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "无法保存曲库改动，请检查设备存储。"
                        refresh()
                    }
                    return@execute
                }
                val nextCovers = updated?.let(::resolveCoverPaths)
                scope.launch {
                    if (!loaded) return@launch
                    notice = if (imported.size < uris.size) {
                        "部分文件无法保留读取权限。请从设备存储的 Music 文件夹重新选择。"
                    } else {
                        "已导入 ${imported.size} 首本地音频。"
                    }
                    if (updated != null && nextCovers != null) {
                        coverPaths = nextCovers
                        missingTrackIds = missingTrackIds - imported.mapNotNull { doc ->
                            updated.locations.entries.firstOrNull { it.value.toString() == doc.uri }?.key
                        }.toSet()
                        applyCatalog(updated)
                    } else {
                        refresh()
                    }
                }
            }
        }

        fun importFolder(treeUri: Uri) {
            scope.launch {
                if (!loaded) return@launch
                notice = "正在扫描文件夹…"
                refresh()
            }
            io.execute {
                val scanned = applicationContext.scanAudioTree(treeUri)
                scanned.forEach { doc ->
                    applicationContext.cacheCoverArt(doc.uri, doc.coverBytes)
                }
                val updated = try {
                    if (scanned.isNotEmpty()) {
                        store.importFiles(scanned)
                        store.catalog()
                    } else null
                } catch (_: SQLiteException) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "无法保存导入的文件夹曲目，请检查设备存储。"
                        refresh()
                    }
                    return@execute
                }
                val nextCovers = updated?.let(::resolveCoverPaths)
                val pairedLyrics = scanned.count { it.lyrics.isNotBlank() }
                scope.launch {
                    if (!loaded) return@launch
                    if (updated != null && nextCovers != null) {
                        coverPaths = nextCovers
                        notice = if (pairedLyrics > 0) {
                            "已从文件夹导入 ${scanned.size} 首音频，并自动配对 $pairedLyrics 份 LRC 歌词。"
                        } else {
                            "已从文件夹导入 ${scanned.size} 首音频。"
                        }
                        applyCatalog(updated)
                    } else {
                        notice = "该文件夹下未找到可读取的音频文件。"
                        refresh()
                    }
                }
            }
        }

        fun importLyrics(trackId: Long, uri: Uri) {
            io.execute {
                val text = applicationContext.readTextDocument(uri)
                if (text.isNullOrBlank()) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "无法读取歌词文件，请确认是 UTF-8 编码且小于 512 KB 的 .lrc 文件。"
                        refresh()
                    }
                    return@execute
                }
                val updated = try {
                    store.edit(LibraryEdit.UpdateLyrics(trackId, text, 0L))
                    store.catalog()
                } catch (_: SQLiteException) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "无法保存歌词，请检查设备存储。"
                        refresh()
                    }
                    return@execute
                }
                scope.launch {
                    if (!loaded) return@launch
                    notice = "已导入歌词。"
                    applyCatalog(updated)
                }
            }
        }

        fun search(query: String) {
            currentQuery = query
            if (!loaded) return
            runSearch(query)
        }

        fun edit(edit: LibraryEdit) {
            io.execute {
                val result = try {
                    store.edit(edit)
                    val nextCatalog = store.catalog()
                    val nextSnapshot = if (edit is LibraryEdit.DeleteTrack) store.read() else null
                    nextCatalog to nextSnapshot
                } catch (_: SQLiteConstraintException) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "歌单名称无效或已存在。"
                        refresh()
                    }
                    return@execute
                } catch (_: SQLiteException) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "无法保存曲库改动，请检查设备存储。"
                        refresh()
                    }
                    return@execute
                } catch (_: IllegalArgumentException) {
                    scope.launch {
                        if (!loaded) return@launch
                        notice = "操作参数无效。"
                        refresh()
                    }
                    return@execute
                }
                val (updated, updatedSnapshot) = result
                scope.launch {
                    if (!loaded) return@launch
                    notice = when (edit) {
                        is LibraryEdit.DeleteTrack -> "已从曲库移除曲目。"
                        is LibraryEdit.Delete -> "已删除歌单。"
                        is LibraryEdit.UpdateTrackMeta -> "已保存歌曲信息。"
                        is LibraryEdit.BatchAppend -> "已批量添加到歌单。"
                        is LibraryEdit.BatchFavorite -> "已更新收藏。"
                        else -> null
                    }
                    if (edit is LibraryEdit.DeleteTrack && updatedSnapshot != null) {
                        missingTrackIds = missingTrackIds - edit.trackId
                        syncQueueAfterTrackDelete(updated, updatedSnapshot)
                    }
                    applyCatalog(updated)
                }
            }
        }

        fun playTracks(trackIds: List<Long>, startIndex: Int) {
            if (!loaded || trackIds.isEmpty() || startIndex !in trackIds.indices) return
            val resolved = catalog.library.resolve(trackIds) ?: return
            val nextItems = resolved.map { track ->
                val uri = catalog.locations[track.id] ?: return
                LocalItem(QueueEntry(UUID.randomUUID().toString(), track.title), uri, track.id)
            }
            val nextEntries = PlaybackQueue(nextItems.map { it.entry }).entries
            val target = nextItems[startIndex]
            notice = null
            items = nextItems
            queueEntries = nextEntries
            begin(target.entry.id)
            player.setMediaItems(nextItems.map { it.mediaItem() }, startIndex, 0L)
            player.prepare()
            player.play()
            refresh()
            save()
        }

        fun shufflePlayAll() {
            if (!loaded || catalog.library.tracks.isEmpty()) return
            val shuffled = catalog.library.tracks.shuffled().map { it.id }
            playTracks(shuffled, 0)
        }

        fun playNext(trackId: Long) {
            if (!loaded) return
            if (items.isEmpty()) {
                playTracks(listOf(trackId), 0)
                return
            }
            val track = catalog.library.track(trackId) ?: return
            val uri = catalog.locations[trackId] ?: return
            val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, items.size)
            val newItem = LocalItem(QueueEntry(UUID.randomUUID().toString(), track.title), uri, track.id)
            val nextItems = items.toMutableList().apply { add(insertAt, newItem) }.toList()
            items = nextItems
            queueEntries = PlaybackQueue(nextItems.map { it.entry }).entries
            player.addMediaItem(insertAt, newItem.mediaItem())
            notice = "已将「${track.title}」加入下一首播放。"
            refresh()
            save()
        }

        fun enqueue(trackId: Long) {
            if (!loaded) return
            if (items.isEmpty()) {
                playTracks(listOf(trackId), 0)
                return
            }
            val track = catalog.library.track(trackId) ?: return
            val uri = catalog.locations[trackId] ?: return
            val newItem = LocalItem(QueueEntry(UUID.randomUUID().toString(), track.title), uri, track.id)
            val nextItems = items + newItem
            items = nextItems
            queueEntries = PlaybackQueue(nextItems.map { it.entry }).entries
            player.addMediaItem(newItem.mediaItem())
            notice = "已将「${track.title}」加入队列。"
            refresh()
            save()
        }

        fun removeFromQueue(index: Int) {
            if (!loaded || index !in items.indices) return
            val wasCurrent = index == player.currentMediaItemIndex
            val nextItems = items.toMutableList().apply { removeAt(index) }.toList()
            items = nextItems
            if (nextItems.isEmpty()) {
                clearQueueInternal("已清空播放队列。")
                return
            }
            queueEntries = PlaybackQueue(nextItems.map { it.entry }).entries
            player.removeMediaItem(index)
            if (wasCurrent) {
                player.currentMediaItem?.mediaId?.let(::begin)
            }
            notice = "已从队列移出。"
            refresh()
            save()
        }

        fun clearQueue() {
            if (!loaded) return
            clearQueueInternal("已清空播放队列。")
        }

        fun selectQueue(index: Int) {
            val item = items.getOrNull(index) ?: return
            notice = null
            begin(item.entry.id)
            player.seekTo(index, 0L)
            player.prepare()
            player.play()
            refresh()
        }

        fun toggle() {
            if (items.isEmpty()) return
            when {
                player.playerError != null || player.playbackState == Player.STATE_ENDED ->
                    selectQueue(player.currentMediaItemIndex.coerceIn(items.indices))
                player.playWhenReady -> player.pause()
                else -> {
                    player.prepare()
                    player.play()
                }
            }
        }

        fun seek(positionMs: Long) {
            if (player.isCurrentMediaItemSeekable) player.seekTo(positionMs.coerceAtLeast(0))
        }

        fun cycleRepeatMode() = setRepeatMode(settings.repeatMode.next())

        fun setRepeatMode(mode: RepeatMode) {
            settings = settings.copy(repeatMode = mode)
            applyPlayerModes()
            persistSettings()
            refresh()
        }

        fun toggleShuffle() {
            settings = settings.copy(shuffleEnabled = !settings.shuffleEnabled)
            applyPlayerModes()
            persistSettings()
            refresh()
        }

        fun setPlaybackSpeed(speed: Float) {
            val safe = if (speed in SupportedPlaybackSpeeds) speed else 1.0f
            settings = settings.copy(playbackSpeed = safe)
            applyPlayerModes()
            persistSettings()
            refresh()
        }

        fun toggleSkipSilence() {
            settings = settings.copy(skipSilence = !settings.skipSilence)
            applyPlayerModes()
            persistSettings()
            refresh()
        }

        fun setEqPreset(preset: EqPreset) {
            settings = settings.copy(
                eqPreset = preset,
                customEqBands = if (preset == EqPreset.Custom) settings.customEqBands else preset.bandsDb,
            )
            audioEffects.attach(player.audioSessionId, settings)
            persistSettings()
            refresh()
        }

        fun setCustomEqBand(bandIndex: Int, db: Int) {
            if (bandIndex !in 0..4) return
            val base = settings.effectiveEqBands().toMutableList()
            base[bandIndex] = db.coerceIn(-12, 12)
            settings = settings.copy(eqPreset = EqPreset.Custom, customEqBands = base)
            audioEffects.attach(player.audioSessionId, settings)
            persistSettings()
            refresh()
        }

        fun setBassBoost(strength: Int) {
            settings = settings.copy(bassBoostStrength = strength.coerceIn(0, 1000))
            audioEffects.attach(player.audioSessionId, settings)
            persistSettings()
            refresh()
        }

        fun setThemeMode(mode: ThemeMode) {
            settings = settings.copy(themeMode = mode)
            persistSettings()
            refresh()
        }

        fun setThemeAccent(accent: String) {
            settings = settings.copy(themeAccent = accent)
            persistSettings()
            refresh()
        }

        fun setTrackSort(sort: TrackSort) {
            settings = settings.copy(trackSort = sort)
            persistSettings()
            refresh()
        }

        fun setSleepTimer(option: SleepTimerOption) {
            sleepJob?.cancel()
            sleepJob = null
            when (option) {
                SleepTimerOption.Off -> {
                    sleepTimer = SleepTimerState()
                    notice = "已关闭定时停止。"
                }
                SleepTimerOption.EndOfTrack -> {
                    sleepTimer = SleepTimerState(option, null)
                    notice = "将在当前曲目播完后暂停。"
                }
                else -> {
                    val totalMs = option.durationMs ?: 0L
                    sleepTimer = SleepTimerState(option, totalMs)
                    notice = "定时关闭已开启：${option.label}。"
                    sleepJob = scope.launch {
                        var left = totalMs
                        while (isActive && left > 0L) {
                            delay(1000L)
                            left = (left - 1000L).coerceAtLeast(0L)
                            sleepTimer = SleepTimerState(option, left)
                            refresh()
                        }
                        if (isActive) {
                            sleepTimer = SleepTimerState()
                            player.pause()
                            notice = "定时关闭已生效，已暂停播放。"
                            refresh()
                        }
                    }
                }
            }
            refresh()
        }

        fun verifyLibraryFiles() {
            if (!loaded) return
            val locationsSnapshot = catalog.locations
            if (locationsSnapshot.isEmpty()) {
                missingTrackIds = emptySet()
                notice = "曲库为空，无需检查。"
                refresh()
                return
            }
            io.execute {
                val missing = locationsSnapshot.entries
                    .filter { (_, uri) -> !applicationContext.isDocumentReadable(uri) }
                    .map { it.key }
                    .toSet()
                scope.launch {
                    if (!loaded) return@launch
                    missingTrackIds = missing
                    notice = if (missing.isEmpty()) {
                        "已检查 ${locationsSnapshot.size} 首本地音频，全部可正常读取。"
                    } else {
                        "发现 ${missing.size} 首音频暂时无法读取，请重新授权或从曲库移除。"
                    }
                    refresh()
                }
            }
        }

        fun clearNotice() {
            if (notice == null) return
            notice = null
            refresh()
        }
    }

    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == LOCAL) Controls() else super.onBind(intent)

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaSession.Builder(this, player).build()
        addSession(session)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioEffects.attach(audioSessionId, settings)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (sleepTimer.option == SleepTimerOption.EndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepTimer = SleepTimerState()
                    player.pause()
                    notice = "当前曲目已播完，已按定时暂停。"
                }
                mediaItem?.let { if (playback.token?.entryId != it.mediaId) begin(it.mediaId) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && sleepTimer.option == SleepTimerOption.EndOfTrack) {
                    sleepTimer = SleepTimerState()
                    notice = "当前曲目已播完，已按定时暂停。"
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                refresh()
                if (player.isPlaying) {
                    maybeRecordCurrentPlay()
                }
                if (events.containsAny(
                        Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                    )
                ) save()
            }
        })
        io.execute {
            try {
                val snapshot = store.read()
                val restoredCatalog = store.catalog()
                val restoredSettings = store.readSettings()
                val restoredCovers = resolveCoverPaths(restoredCatalog)
                scope.launch {
                    catalog = restoredCatalog
                    coverPaths = restoredCovers
                    settings = restoredSettings
                    catalogVersion++
                    items = snapshot.items
                    queueEntries = PlaybackQueue(items.map { it.entry }).entries
                    searchResults = restoredCatalog.library.tracks
                    resolvedQuery = ""
                    applyPlayerModes()
                    audioEffects.attach(player.audioSessionId, settings)
                    if (items.isNotEmpty()) {
                        begin(items[snapshot.index].entry.id)
                        player.setMediaItems(items.map { it.mediaItem() }, snapshot.index, snapshot.positionMs)
                        player.prepare()
                    }
                    loaded = true
                    notice = null
                    if (currentQuery.isNotBlank()) {
                        runSearch(currentQuery)
                    } else {
                        refresh()
                    }
                }
            } catch (_: RuntimeException) {
                scope.launch { screen.value = LibraryState(notice = "无法恢复曲库，已保留原数据。") }
            }
        }
    }

    private fun resolveCoverPaths(cat: Catalog): Map<Long, String> = buildMap {
        cat.locations.forEach { (trackId, uri) ->
            val file = applicationContext.coverCacheFile(uri.toString())
            if (file.exists() && file.length() > 0L) put(trackId, file.absolutePath)
        }
    }

    private fun maybeRecordCurrentPlay() {
        val current = items.getOrNull(player.currentMediaItemIndex) ?: return
        if (lastRecordedEntryId == current.entry.id) return
        lastRecordedEntryId = current.entry.id
        val trackId = current.trackId
        val now = System.currentTimeMillis()
        io.execute {
            try {
                store.recordPlay(trackId, now)
                val updated = store.catalog()
                scope.launch {
                    if (!loaded) return@launch
                    applyCatalog(updated)
                }
            } catch (_: SQLiteException) {
                // Non-critical history metric failure must not interrupt playback.
            }
        }
    }

    private fun clearQueueInternal(message: String) {
        sleepJob?.cancel()
        sleepJob = null
        sleepTimer = SleepTimerState()
        ticker?.cancel()
        items = emptyList()
        queueEntries = emptyList()
        playback = PlaybackState()
        lastRecordedEntryId = null
        player.stop()
        player.clearMediaItems()
        notice = message
        refresh()
        io.execute {
            try {
                store.clearQueue()
            } catch (_: SQLiteException) {
                scope.launch {
                    notice = "无法清空持久化队列，请检查设备存储。"
                    refresh()
                }
            }
        }
    }

    private fun syncQueueAfterTrackDelete(updated: Catalog, snapshot: Snapshot) {
        val currentId = player.currentMediaItem?.mediaId
        val wasPlaying = player.isPlaying
        val keepSame = items.map { it.entry.id } == snapshot.items.map { it.entry.id }
        if (keepSame) return
        catalog = updated
        items = snapshot.items
        if (items.isEmpty()) {
            sleepJob?.cancel()
            sleepJob = null
            sleepTimer = SleepTimerState()
            ticker?.cancel()
            queueEntries = emptyList()
            playback = PlaybackState()
            lastRecordedEntryId = null
            player.stop()
            player.clearMediaItems()
            return
        }
        queueEntries = PlaybackQueue(items.map { it.entry }).entries
        val newIndex = snapshot.index.coerceIn(items.indices)
        val newCurrent = items[newIndex]
        val resumePos = if (newCurrent.entry.id == currentId) player.currentPosition.coerceAtLeast(0L) else snapshot.positionMs
        begin(newCurrent.entry.id)
        player.setMediaItems(items.map { it.mediaItem() }, newIndex, resumePos)
        player.prepare()
        if (wasPlaying && newCurrent.entry.id == currentId) player.play() else player.pause()
    }

    private fun applyPlayerModes() {
        player.repeatMode = when (settings.repeatMode) {
            RepeatMode.Off -> Player.REPEAT_MODE_OFF
            RepeatMode.All -> Player.REPEAT_MODE_ALL
            RepeatMode.One -> Player.REPEAT_MODE_ONE
        }
        player.shuffleModeEnabled = settings.shuffleEnabled
        player.setPlaybackSpeed(settings.playbackSpeed)
        player.skipSilenceEnabled = settings.skipSilence
    }

    private fun persistSettings() {
        val snapshot = settings
        io.execute {
            try {
                store.saveSettings(snapshot)
            } catch (_: SQLiteException) {
                scope.launch {
                    notice = "无法保存设置，请检查设备存储。"
                    refresh()
                }
            }
        }
    }

    private fun applyCatalog(updated: Catalog) {
        catalog = updated
        catalogVersion++
        if (currentQuery.isBlank()) {
            resolvedQuery = ""
            searchResults = updated.library.tracks
            refresh()
        } else {
            runSearch(currentQuery)
        }
    }

    private fun runSearch(query: String) {
        val reqSearch = ++searchVersion
        searchJob?.cancel()
        if (query.isBlank()) {
            resolvedQuery = ""
            searchResults = catalog.library.tracks
            refresh()
            return
        }
        val reqCatalog = catalogVersion
        val librarySnapshot = catalog.library
        searchJob = scope.launch {
            val found = withContext(ioDispatcher) { librarySnapshot.search(query) }
            if (!isActive || reqSearch != searchVersion || reqCatalog != catalogVersion) return@launch
            resolvedQuery = query
            searchResults = found
            refresh()
        }
    }

    private fun LocalItem.mediaItem(): MediaItem {
        val track = catalog.library.track(trackId)
        val metadata = MediaMetadata.Builder()
            .setTitle(track?.title ?: entry.title)
            .apply {
                if (!track?.artist.isNullOrBlank()) setArtist(track!!.artist)
                if (!track?.album.isNullOrBlank()) setAlbumTitle(track!!.album)
            }
            .build()
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(entry.id)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun begin(entryId: String) {
        playback = playback.select(entryId)
        val origin = checkNotNull(playback.token)
        ticker?.cancel()
        ticker = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(500)
                if (playback.token != origin || player.currentMediaItem?.mediaId != origin.entryId) break
                if (player.isPlaying) {
                    refresh()
                    if (++ticks % 4 == 0) save()
                }
            }
        }
    }

    private fun refresh() {
        if (!loaded) return
        val token = playback.token
        if (token != null && token.entryId == player.currentMediaItem?.mediaId) {
            val stage = when {
                player.playerError != null -> Stage.Failed
                player.playbackState == Player.STATE_ENDED -> Stage.Ended
                player.playbackState == Player.STATE_BUFFERING -> Stage.Buffering
                player.isPlaying -> Stage.Playing
                else -> Stage.Paused
            }
            playback = playback.report(token, stage)
        }
        val index = player.currentMediaItemIndex
        screen.value = LibraryState(
            library = catalog.library,
            query = resolvedQuery,
            results = if (resolvedQuery.isBlank()) catalog.library.tracks else searchResults,
            entries = queueEntries,
            index = index,
            currentTrackId = items.getOrNull(index)?.trackId,
            stage = playback.stage,
            playRequested = player.playWhenReady && playback.stage != Stage.Ended && playback.stage != Stage.Failed,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = player.duration.coerceAtLeast(0),
            settings = settings,
            sleepTimer = sleepTimer,
            missingTrackIds = missingTrackIds,
            notice = notice,
        )
    }

    private fun save() {
        if (!loaded) return
        if (items.isEmpty()) {
            io.execute {
                try {
                    store.clearQueue()
                } catch (_: SQLiteException) {
                    scope.launch {
                        notice = "无法保存播放进度，请检查设备存储。"
                        refresh()
                    }
                }
            }
            return
        }
        if (player.currentMediaItemIndex !in items.indices) return
        val snapshot = Snapshot(items, player.currentMediaItemIndex, player.currentPosition.coerceAtLeast(0))
        io.execute {
            try {
                store.save(snapshot)
            } catch (_: SQLiteException) {
                scope.launch {
                    notice = "无法保存播放进度，请检查设备存储。"
                    refresh()
                }
            }
        }
    }

    override fun onDestroy() {
        save()
        audioEffects.release()
        sleepJob?.cancel()
        scope.cancel()
        session.release()
        player.release()
        io.execute { store.close() }
        io.shutdown()
        super.onDestroy()
    }

    companion object {
        const val LOCAL = "com.xianqi.music.LOCAL"
    }
}
