package com.xianqi.music

import android.content.Intent
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.core.net.toUri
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
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.OnlineSong
import com.xianqi.music.ui.OnlineState
import com.xianqi.music.ui.Chart
import com.xianqi.music.ui.OnlineShelf
import com.xianqi.music.ui.withQueryDraft
import com.xianqi.music.ui.withSearchRejected
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    private data class Stream(
        override val entry: QueueEntry,
        override val uri: Uri,
        val song: OnlineSong,
    ) : PlaybackItem {
        override val trackId: Long? = null
    }

    private var localItems = emptyList<LocalItem>()
    @Volatile private var streams = emptyList<Stream>()
    private val stream get() = streams.getOrNull(player.currentMediaItemIndex)
    private val onlineStore by lazy { OnlineStore(getSharedPreferences("online_library", MODE_PRIVATE)) }
    private var shelf = OnlineShelf()
    private var onlineTrack: Track? = null
    private var cover: androidx.compose.ui.graphics.ImageBitmap? = null
    private var metadataJob: Job? = null
    private val thumbnails = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(48)
    private val thumbnailSlots = Semaphore(3)
    private var fallbackJob: Job? = null
    private var attemptedFallback = false
    private val client by lazy { MusicSources { endpoints.getString(it.name, "").orEmpty() } }
    private val items: List<PlaybackItem>
        get() = streams.ifEmpty { localItems }

    private fun replaceLocal(queue: List<LocalItem>) {
        streams = emptyList()
        localItems = queue
    }

    private val endpoints by lazy { getSharedPreferences("online_sources", MODE_PRIVATE) }
    private var online = OnlineState()
    private val chartCache = mutableMapOf<Chart, List<OnlineSong>>()
    private var mixJob: Job? = null
    private var chartJob: Job? = null
    private var searchOnlineJob: Job? = null
    private var altJob: Job? = null
    private var mixReqId = 0L
    private var chartReqId = 0L
    private var searchReqId = 0L
    private var altReqId = 0L
    private var pendingDiscoverForce: Boolean? = null

    private fun launchDiscover(force: Boolean) {
        if (!force && (online.mixSongs.isNotEmpty() || online.mixBusy || online.mixFailed)) return
        val id = ++mixReqId
        mixJob?.cancel()
        online = online.copy(mixBusy = true, mixMessage = "", mixFailed = false)
        refresh()
        mixJob = scope.launch {
            try {
                val results = coroutineScope {
                    listOf(Chart.Hot, Chart.Trending).map { section ->
                        async(Dispatchers.IO) {
                            try {
                                client.chart(section)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll()
                }
                if (id != mixReqId) return@launch
                results.getOrNull(0)?.takeIf { it.isNotEmpty() }?.let { chartCache[Chart.Hot] = it }
                results.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { chartCache[Chart.Trending] = it }
                val songs = interleave(results)
                online = online.copy(
                    mixSongs = songs,
                    mixMessage = if (songs.isEmpty()) "暂时无法加载推荐内容，请检查网络后重试" else "",
                    mixFailed = songs.isEmpty(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id != mixReqId) return@launch
                online = online.copy(
                    mixMessage = "暂时无法加载推荐内容，请检查网络后重试",
                    mixFailed = true,
                )
            } finally {
                if (id == mixReqId) {
                    online = online.copy(mixBusy = false)
                    refresh()
                }
            }
        }
    }

    private fun validateExternalEndpoint(source: MusicSource, address: String): Boolean {
        if (source.builtIn) return true
        val uri = address.toUri()
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.userInfo != null ||
            uri.query != null || uri.fragment != null
        ) {
            return false
        }
        endpoints.edit().putString(source.name, address).apply()
        return true
    }

    private fun interleave(lists: List<List<OnlineSong>>) =
        (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { index ->
            lists.mapNotNull { it.getOrNull(index) }
        }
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

        fun configure(source: MusicSource, endpoint: String?) {
            val nextEndpoint = endpoint ?: endpoints.getString(source.name, "").orEmpty()
            if (endpoint != null && !source.builtIn) {
                endpoints.edit().putString(source.name, nextEndpoint).apply()
            }
            searchReqId++
            searchOnlineJob?.cancel()
            online = online.copy(
                source = source,
                endpoint = nextEndpoint,
                searchedQuery = "",
                searchSongs = emptyList(),
                searchBusy = false,
                searchMessage = "",
            )
            refresh()
        }

        fun loadDiscover(force: Boolean) {
            if (!loaded) {
                pendingDiscoverForce = (pendingDiscoverForce ?: false) || force
                return
            }
            launchDiscover(force)
        }

        fun loadChart(chart: Chart) {
            if (!loaded) return
            val cached = chartCache[chart]
            val id = ++chartReqId
            chartJob?.cancel()
            online = online.copy(
                chart = chart,
                chartSongs = cached.orEmpty(),
                chartBusy = cached.isNullOrEmpty(),
                chartMessage = "",
            )
            refresh()
            if (!cached.isNullOrEmpty()) return
            chartJob = scope.launch {
                try {
                    val songs = withContext(Dispatchers.IO) {
                        if (chart == Chart.Mix) {
                            val results = listOf(Chart.Hot, Chart.Trending).map { section ->
                                try {
                                    client.chart(section)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    emptyList()
                                }
                            }
                            interleave(results)
                        } else {
                            client.chart(chart)
                        }
                    }
                    if (id != chartReqId) return@launch
                    if (songs.isNotEmpty()) chartCache[chart] = songs
                    online = online.copy(
                        chartSongs = songs,
                        chartMessage = if (songs.isEmpty()) "榜单加载失败，请重试" else "",
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (id != chartReqId) return@launch
                    online = online.copy(chartMessage = "榜单加载失败，请检查网络后重试")
                } finally {
                    if (id == chartReqId) {
                        online = online.copy(chartBusy = false)
                        refresh()
                    }
                }
            }
        }

        fun updateOnlineQuery(query: String) {
            searchReqId++
            searchOnlineJob?.cancel()
            online = online.withQueryDraft(query)
            refresh()
        }

        fun clearRecentQueries() {
            online = online.copy(recentQueries = emptyList())
            io.execute { onlineStore.writeRecentQueries(emptyList()) }
            refresh()
        }

        fun searchOnline(queryOverride: String?) {
            if (!loaded) return
            val source = online.source
            val query = (queryOverride ?: online.query).trim()
            if (query.isEmpty()) {
                searchReqId++
                searchOnlineJob?.cancel()
                online = online.withSearchRejected(
                    query = "",
                    searchedQuery = "",
                    message = "请输入歌曲或歌手",
                )
                refresh()
                return
            }
            val address = online.endpoint.trim()
            if (!validateExternalEndpoint(source, address)) {
                searchReqId++
                searchOnlineJob?.cancel()
                online = online.withSearchRejected(
                    query = query,
                    searchedQuery = query.trim(),
                    message = "请先在「我的 → 在线音源」填写合法 HTTPS 地址",
                )
                refresh()
                return
            }
            val updatedRecent = (listOf(query) + online.recentQueries.filterNot { it.equals(query, ignoreCase = true) }).take(10)
            val id = ++searchReqId
            searchOnlineJob?.cancel()
            online = online.copy(
                query = query,
                searchedQuery = query,
                recentQueries = updatedRecent,
                searchSongs = emptyList(),
                searchBusy = true,
                searchMessage = "",
            )
            io.execute { onlineStore.writeRecentQueries(updatedRecent) }
            refresh()
            searchOnlineJob = scope.launch {
                try {
                    val providers = if (source == MusicSource.All) {
                        listOf(MusicSource.Cloud, MusicSource.Audius)
                    } else listOf(source)
                    val results = coroutineScope {
                        providers.map { provider ->
                            async(Dispatchers.IO) {
                                try {
                                    client.search(provider, query)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            }
                        }.awaitAll()
                    }
                    if (id != searchReqId) return@launch
                    val unavailable = providers.filterIndexed { i, _ -> results[i] == null }
                    val lists = results.filterNotNull()
                    val songs = interleave(lists)
                    val message = when {
                        unavailable.isNotEmpty() && songs.isEmpty() -> unavailable.joinToString("、") { it.label } + " 暂时无法连接"
                        unavailable.isNotEmpty() -> unavailable.joinToString("、") { it.label } + " 暂时无法连接，已展示其余结果"
                        songs.isEmpty() -> "没有匹配的歌曲，试试其他关键词或音源"
                        else -> ""
                    }
                    online = online.copy(searchSongs = songs, searchMessage = message)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (id != searchReqId) return@launch
                    online = online.copy(searchMessage = "搜索失败，请检查网络或服务地址")
                } finally {
                    if (id == searchReqId) {
                        online = online.copy(searchBusy = false)
                        refresh()
                    }
                }
            }
        }

        suspend fun thumbnail(song: OnlineSong): androidx.compose.ui.graphics.ImageBitmap? {
            thumbnails.get(song.key)?.let { return it }
            return thumbnailSlots.withPermit {
                val image = withContext(Dispatchers.IO) { runCatching { client.cover(song, thumbnail = true) }.getOrNull() }
                if (image != null) thumbnails.put(song.key, image)
                image
            }
        }

        fun choosePlaylist(song: OnlineSong?) {
            online = online.copy(editing = song)
            refresh()
        }

        fun createOnlinePlaylist(name: String) {
            val trimmed = name.trim()
            if (trimmed.isEmpty() || trimmed == com.xianqi.music.ui.LIKED ||
                shelf.lists.keys.any { it.equals(trimmed, ignoreCase = true) }
            ) return
            shelf = OnlineShelf(shelf.lists + (trimmed to emptyList()))
            val snapshot = shelf
            io.execute { onlineStore.write(snapshot) }
            notice = "已创建歌单「$trimmed」"
            refresh()
        }

        fun deleteOnlinePlaylist(name: String) {
            if (name == com.xianqi.music.ui.LIKED || name !in shelf.lists) return
            shelf = OnlineShelf(shelf.lists - name)
            val snapshot = shelf
            io.execute { onlineStore.write(snapshot) }
            notice = "已删除歌单「$name」"
            refresh()
        }

        fun saveSong(song: OnlineSong, name: String, remove: Boolean) {
            if (!song.source.builtIn || name.isBlank()) return
            val songs = shelf.lists[name].orEmpty().filterNot { it.key == song.key }
            val updated = if (remove) songs else songs + song
            shelf = OnlineShelf(shelf.lists + (name to updated))
            val snapshot = shelf
            io.execute { onlineStore.write(snapshot) }
            notice = if (remove) "已从「$name」移除" else "已加入「$name」"
            refresh()
        }

        fun alternatives() {
            val song = stream?.song ?: return
            val target = if (song.source == MusicSource.Cloud) MusicSource.Audius else MusicSource.Cloud
            val id = ++altReqId
            altJob?.cancel()
            online = online.copy(
                switching = true,
                alternativesSource = target,
                alternativesQuery = song.title,
                alternativesSongs = emptyList(),
                alternativesBusy = true,
                alternativesMessage = "",
            )
            refresh()
            altJob = scope.launch {
                try {
                    val found = withContext(Dispatchers.IO) { client.search(target, song.title) }
                    if (id != altReqId) return@launch
                    online = online.copy(
                        alternativesSongs = found,
                        alternativesMessage = if (found.isEmpty()) "没有找到其他可用版本" else "",
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (id != altReqId) return@launch
                    online = online.copy(alternativesMessage = "${target.label} 暂时无法连接")
                } finally {
                    if (id == altReqId) {
                        online = online.copy(alternativesBusy = false)
                        refresh()
                    }
                }
            }
        }

        fun dismissAlternatives() {
            altReqId++
            altJob?.cancel()
            altJob = null
            online = online.copy(
                switching = false,
                alternativesBusy = false,
                alternativesMessage = "",
            )
            refresh()
        }

        fun playOnlineQueue(songs: List<OnlineSong>, startIndex: Int, openExternal: (Uri) -> Unit) {
            if (!loaded || songs.isEmpty() || startIndex !in songs.indices) return
            val targetSong = songs[startIndex]
            if (targetSong.source == MusicSource.Youtube) {
                openExternal(MusicSources { "" }.resolve(targetSong.source, targetSong))
                return
            }
            val playable = songs.filter { it.source != MusicSource.Youtube }
            val resolvedIndex = playable.indexOfFirst { it.key == targetSong.key }.coerceAtLeast(0)
            if (playable.isEmpty()) return
            save()
            notice = null
            val queue = playable.map { item ->
                val title = listOf(item.title, item.artist).filter { it.isNotBlank() }.joinToString(" · ")
                val entry = QueueEntry(UUID.randomUUID().toString(), title)
                Stream(entry, "xianqi://stream/${entry.id}".toUri(), item)
            }
            streams = queue
            queueEntries = queue.map { it.entry }
            player.setMediaItems(queue.map { it.mediaItem() }, resolvedIndex, 0L)
            if (playback.token?.entryId != queue[resolvedIndex].entry.id) begin(queue[resolvedIndex].entry.id)
            player.prepare()
            player.play()
            refresh()
        }

        fun shuffleOnlineQueue(songs: List<OnlineSong>, openExternal: (Uri) -> Unit) {
            val playable = songs.filter { it.source != MusicSource.Youtube }.shuffled()
            if (playable.isEmpty()) return
            playOnlineQueue(playable, 0, openExternal)
        }

        fun replaceWithAlternative(song: OnlineSong) {
            if (!loaded || streams.isEmpty()) return
            val index = player.currentMediaItemIndex.coerceIn(streams.indices)
            val title = listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" · ")
            val entry = QueueEntry(UUID.randomUUID().toString(), title)
            val replacement = Stream(entry, "xianqi://stream/${entry.id}".toUri(), song)
            dismissAlternatives()
            streams = streams.toMutableList().apply { set(index, replacement) }
            queueEntries = streams.map { it.entry }
            player.replaceMediaItem(index, replacement.mediaItem())
            begin(entry.id)
            player.seekTo(index, 0L)
            player.prepare()
            player.play()
            notice = "已切换到${song.source.label}"
            refresh()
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
            replaceLocal(nextItems)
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
            if (items.isEmpty() || stream != null) {
                playTracks(listOf(trackId), 0)
                return
            }
            val track = catalog.library.track(trackId) ?: return
            val uri = catalog.locations[trackId] ?: return
            val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, items.size)
            val newItem = LocalItem(QueueEntry(UUID.randomUUID().toString(), track.title), uri, track.id)
            val nextItems = localItems.toMutableList().apply { add(insertAt, newItem) }.toList()
            replaceLocal(nextItems)
            queueEntries = PlaybackQueue(nextItems.map { it.entry }).entries
            player.addMediaItem(insertAt, newItem.mediaItem())
            notice = "已将「${track.title}」加入下一首播放。"
            refresh()
            save()
        }

        fun enqueue(trackId: Long) {
            if (!loaded) return
            if (items.isEmpty() || stream != null) {
                playTracks(listOf(trackId), 0)
                return
            }
            val track = catalog.library.track(trackId) ?: return
            val uri = catalog.locations[trackId] ?: return
            val newItem = LocalItem(QueueEntry(UUID.randomUUID().toString(), track.title), uri, track.id)
            val nextItems = localItems + newItem
            replaceLocal(nextItems)
            queueEntries = PlaybackQueue(nextItems.map { it.entry }).entries
            player.addMediaItem(newItem.mediaItem())
            notice = "已将「${track.title}」加入队列。"
            refresh()
            save()
        }

        fun removeFromQueue(index: Int) {
            if (!loaded || index !in items.indices) return
            if (streams.isNotEmpty()) {
                if (streams.size == 1) {
                    clearQueueInternal("已停止在线播放。")
                    return
                }
                streams = streams.filterIndexed { i, _ -> i != index }
                queueEntries = streams.map { it.entry }
                player.removeMediaItem(index)
                refresh()
                return
            }
            val wasCurrent = index == player.currentMediaItemIndex
            val nextItems = localItems.toMutableList().apply { removeAt(index) }.toList()
            replaceLocal(nextItems)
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
        online = online.copy(
            endpoint = endpoints.getString(online.source.name, "").orEmpty(),
            recentQueries = onlineStore.readRecentQueries(),
        )
        shelf = onlineStore.read()
        val data = ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
            if (spec.uri.scheme != "xianqi") return@Factory spec
            val id = spec.uri.lastPathSegment
            val item = streams.firstOrNull { it.entry.id == id } ?: throw IOException("Expired queue item")
            try {
                val uri = client.resolve(item.song.source, item.song)
                if (streams.none { it.entry.id == id }) throw IOException("Queue changed")
                spec.withUri(uri)
            } catch (e: Exception) {
                throw IOException("Stream unavailable", e)
            }
        }
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(data))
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

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val token = playback.token ?: return
                val current = stream ?: return
                if (token.entryId != current.entry.id || player.currentMediaItem?.mediaId != token.entryId) return
                if (attemptedFallback || !current.song.source.builtIn || current.song.artist.isBlank()) {
                    notice = "当前版本不可用，可在播放页选择其他来源"
                    refresh()
                    return
                }
                attemptedFallback = true
                val target = if (current.song.source == MusicSource.Cloud) MusicSource.Audius else MusicSource.Cloud
                val index = player.currentMediaItemIndex
                val position = player.currentPosition.coerceAtLeast(0L)
                fallbackJob = scope.launch {
                    val alternative = withContext(Dispatchers.IO) {
                        runCatching { client.search(target, current.song.title) }.getOrNull()?.firstOrNull {
                            it.title.trim().equals(current.song.title.trim(), true) &&
                                it.artist.trim().equals(current.song.artist.trim(), true)
                        }
                    }
                    if (playback.token != token || player.currentMediaItem?.mediaId != token.entryId ||
                        streams.getOrNull(index) != current || player.playerError != error
                    ) return@launch
                    if (alternative == null) {
                        notice = "没有同名同艺人的版本，可点换源手动选择"
                        refresh()
                        return@launch
                    }
                    val entry = QueueEntry(UUID.randomUUID().toString(), current.entry.title)
                    val replacement = Stream(entry, "xianqi://stream/${entry.id}".toUri(), alternative)
                    streams = streams.toMutableList().apply { set(index, replacement) }
                    queueEntries = streams.map { it.entry }
                    player.replaceMediaItem(index, replacement.mediaItem())
                    if (playback.token?.entryId != entry.id) begin(entry.id)
                    attemptedFallback = true
                    player.seekTo(index, position)
                    player.prepare()
                    notice = "已切换到${target.label}"
                    refresh()
                }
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
                    try {
                        catalog = restoredCatalog
                        coverPaths = restoredCovers
                        settings = restoredSettings
                        catalogVersion++
                        replaceLocal(snapshot.items)
                        queueEntries = PlaybackQueue(items.map { it.entry }).entries
                        searchResults = restoredCatalog.library.tracks
                        resolvedQuery = ""
                        applyPlayerModes()
                        audioEffects.attach(player.audioSessionId, settings)
                        val restoredIndex = clampRestoredQueueIndex(items.size, snapshot.index)
                        val restoredPosition = snapshot.positionMs.coerceAtLeast(0L)
                        if (items.isNotEmpty()) {
                            begin(items[restoredIndex].entry.id)
                            player.setMediaItems(items.map { it.mediaItem() }, restoredIndex, restoredPosition)
                            player.prepare()
                        }
                        loaded = true
                        notice = null
                        pendingDiscoverForce?.let { force ->
                            pendingDiscoverForce = null
                            launchDiscover(force)
                        }
                        if (currentQuery.isNotBlank()) {
                            runSearch(currentQuery)
                        } else {
                            refresh()
                        }
                    } catch (_: RuntimeException) {
                        pendingDiscoverForce = null
                        if (!loaded) {
                            loaded = true
                            notice = "无法恢复曲库，已保留原数据。"
                        }
                        refresh()
                    }
                }
            } catch (_: RuntimeException) {
                scope.launch {
                    pendingDiscoverForce = null
                    loaded = true
                    notice = "无法恢复曲库，已保留原数据。"
                    refresh()
                }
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
        val trackId = current.trackId ?: return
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
        altReqId++
        altJob?.cancel()
        altJob = null
        online = online.copy(switching = false, alternativesBusy = false, alternativesMessage = "")
        sleepJob?.cancel()
        sleepJob = null
        sleepTimer = SleepTimerState()
        ticker?.cancel()
        fallbackJob?.cancel()
        metadataJob?.cancel()
        val wasStreaming = streams.isNotEmpty()
        replaceLocal(emptyList())
        queueEntries = emptyList()
        playback = PlaybackState()
        lastRecordedEntryId = null
        player.stop()
        player.clearMediaItems()
        notice = message
        refresh()
        if (wasStreaming) return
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
        if (stream != null) return
        val currentId = player.currentMediaItem?.mediaId
        val wasPlaying = player.isPlaying
        val keepSame = items.map { it.entry.id } == snapshot.items.map { it.entry.id }
        if (keepSame) return
        catalog = updated
        replaceLocal(snapshot.items)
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

    private fun PlaybackItem.mediaItem(): MediaItem {
        val track = trackId?.let { catalog.library.track(it) }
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
        fallbackJob?.cancel()
        attemptedFallback = false
        metadataJob?.cancel()
        cover = null
        onlineTrack = null
        val song = streams.firstOrNull { it.entry.id == entryId }?.song
        if (song != null) {
            onlineTrack = Track(-1L, song.title, song.artist, song.source.label, album = song.source.label)
            metadataJob = scope.launch {
                launch {
                    val lyrics = withContext(Dispatchers.IO) { runCatching { client.lyrics(song) }.getOrDefault("") }
                    if (playback.token == origin && player.currentMediaItem?.mediaId == entryId) {
                        onlineTrack = onlineTrack?.copy(lyrics = lyrics)
                        refresh()
                    }
                }
                launch {
                    val bitmap = withContext(Dispatchers.IO) { runCatching { client.cover(song) }.getOrNull() }
                    if (playback.token == origin && player.currentMediaItem?.mediaId == entryId) {
                        cover = bitmap
                        refresh()
                    }
                }
            }
        }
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
            online = online.copy(
                playingSource = stream?.song?.source?.label,
                current = stream?.song,
                track = if (stream != null) onlineTrack else null,
                cover = if (stream != null) cover else null,
                shelf = shelf,
            ),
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
            ready = true,
        )
    }

    private fun save() {
        if (!loaded) return
        if (streams.isNotEmpty() || player.currentMediaItemIndex !in localItems.indices) return
        val snapshot = Snapshot(localItems, player.currentMediaItemIndex, player.currentPosition.coerceAtLeast(0))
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
