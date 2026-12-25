package com.xianqi.music.ui

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import com.xianqi.music.library.Library
import com.xianqi.music.library.Track
import com.xianqi.music.lyrics.LrcParser
import com.xianqi.music.lyrics.LyricMatcher
import com.xianqi.music.lyrics.ParsedLyrics
import com.xianqi.music.net.ConcurrencyGate
import com.xianqi.music.net.CoverUrlRules
import com.xianqi.music.net.SourceHealthRegistry
import com.xianqi.music.net.SourceHealthRules
import com.xianqi.music.net.TtlMemoryCache
import com.xianqi.music.search.SearchService
import com.xianqi.music.search.SearchSession
import com.xianqi.music.search.hasLatinLetters
import com.xianqi.music.search.mergeSearchResults
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal val LocalNativeCatalog = staticCompositionLocalOf<NativeCatalog?> { null }

/** App lifetime. Host callbacks, pending requests and UI state are confined to the main thread. */
internal class NativeCatalog(
    private val send: (String, String, String) -> Unit,
    private val preferProgressiveAudio: Boolean = false,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val gate: ConcurrencyGate = ConcurrencyGate.outbound,
    private val prefetchDelayMs: Long = 350L,
) : SearchActions {
    private class StreamUnavailableException : Exception("Stream unavailable")

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var serial = 0L
    private val pending = mutableMapOf<String, CompletableDeferred<String>>()
    private var searchJob: Job? = null
    private var resolveJob: Job? = null
    private var lyricsJob: Job? = null
    private var coverJob: Job? = null
    private var prefetchJob: Job? = null
    private var prefetchActive = false
    private val fastThumbSlots = Semaphore(6)
    private val slowThumbSlots = Semaphore(2)
    private val searchSession = SearchSession()
    private val sourceHealth = SourceHealthRegistry()
    private val searchCache = TtlMemoryCache<String, List<OnlineSong>>(
        maxEntries = 32,
        ttlMs = 180_000L,
        loaderDispatcher = mainDispatcher,
    )
    private val streamCache = TtlMemoryCache<String, NativeStreamSpec>(
        maxEntries = 48,
        ttlMs = 240_000L,
        loaderDispatcher = mainDispatcher,
    )
    private val lyricsCache = TtlMemoryCache<String, String>(
        maxEntries = 64,
        ttlMs = 1_800_000L,
        loaderDispatcher = mainDispatcher,
    )
    private val coverCache = TtlMemoryCache<String, ImageBitmap>(
        maxEntries = 96,
        ttlMs = 1_800_000L,
        loaderDispatcher = mainDispatcher,
    )
    private val fullCoverCache = TtlMemoryCache<String, ImageBitmap>(
        maxEntries = 16,
        ttlMs = 1_800_000L,
        loaderDispatcher = mainDispatcher,
    )
    private val thumbSnapshot = mutableMapOf<String, ImageBitmap>()
    private val fullCoverSnapshot = mutableMapOf<String, ImageBitmap>()
    private var activeSearchGroup: String? = null
    private var activeLyricsGroup: String? = null
    private var activeCoverGroup: String? = null
    private var playbackTicket = ""
    private var bilibiliBuvid3: String? = null
    private var bilibiliBuvid3Flight: CompletableDeferred<String>? = null

    var online by mutableStateOf(OnlineState())
        private set
    var library by mutableStateOf(Library())
        private set
    var selected by mutableStateOf<Track?>(null)
        private set
    var selectedSong by mutableStateOf<OnlineSong?>(null)
        private set
    var currentCover by mutableStateOf<ImageBitmap?>(null)
        private set
    val activeTitle: String?
        get() = selected?.title ?: selectedSong?.let {
            if (it.alias.isNotBlank()) "${it.title} (${it.alias})" else it.title
        }

    enum class Playback(val label: String) {
        Idle(""),
        Loading("正在加载"),
        Playing("播放中"),
        Paused("已暂停"),
        Ended("播放结束"),
        Failed("当前曲目暂不可播放"),
    }

    var playback by mutableStateOf(Playback.Idle)
        private set
    var pickerError by mutableStateOf(false)
        private set
    var lyrics by mutableStateOf(ParsedLyrics(emptyList(), 0L, isSynced = false))
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var lyricsExpanded by mutableStateOf(false)
        private set

    val activeLyricIndex: Int
        get() = LrcParser.activeIndex(lyrics, positionMs)

    val currentLyricLine: String
        get() = lyrics.lines.getOrNull(activeLyricIndex)?.text
            ?: lyrics.lines.firstOrNull()?.text.orEmpty()

    fun toggleLyrics() {
        lyricsExpanded = !lyricsExpanded
    }

    private fun clearLyricsState() {
        lyricsJob?.cancel()
        lyricsJob = null
        activeLyricsGroup?.let { prev ->
            activeLyricsGroup = null
            scope.launch { gate.cancelQueued(prev) }
        }
        lyrics = ParsedLyrics(emptyList(), 0L, isSynced = false)
        positionMs = 0L
        lyricsExpanded = false
    }

    private fun clearCoverState(seed: ImageBitmap? = null) {
        coverJob?.cancel()
        coverJob = null
        activeCoverGroup?.let { prev ->
            activeCoverGroup = null
            scope.launch { gate.cancelQueued(prev) }
        }
        currentCover = seed
    }

    fun cachedThumbnail(song: OnlineSong): ImageBitmap? = thumbSnapshot[song.key]

    private fun recordThumbSnapshot(key: String, image: ImageBitmap) {
        thumbSnapshot.remove(key)
        thumbSnapshot[key] = image
        while (thumbSnapshot.size > 96) {
            val first = thumbSnapshot.keys.firstOrNull() ?: break
            thumbSnapshot.remove(first)
        }
    }

    private fun recordFullCoverSnapshot(key: String, image: ImageBitmap) {
        fullCoverSnapshot.remove(key)
        fullCoverSnapshot[key] = image
        while (fullCoverSnapshot.size > 16) {
            val first = fullCoverSnapshot.keys.firstOrNull() ?: break
            fullCoverSnapshot.remove(first)
        }
    }

    private fun isSlowCoverSource(source: MusicSource): Boolean =
        source == MusicSource.Audius || source == MusicSource.JioSaavn || source == MusicSource.CcMixter

    @OptIn(ExperimentalEncodingApi::class)
    private suspend fun fetchDecodedCover(
        song: OnlineSong,
        thumbnail: Boolean,
        background: Boolean,
        group: String,
    ): ImageBitmap? {
        val candidates = CoverUrlRules.resolveCoverCandidates(
            song.source, song.artwork, thumbnail, song.artworkMirrors,
        ).filter { CoverUrlRules.isAllowedNativeCoverUrl(it.url) }.take(3)
        if (candidates.isEmpty()) return null
        suspend fun attemptCandidates(): ImageBitmap? {
            for (req in candidates) {
                val headers = buildMap {
                    put("User-Agent", ONLINE_USER_AGENT)
                    if (req.referer.isNotEmpty()) put("Referer", req.referer)
                }
                val b64 = try {
                    fetchHost(HttpFetchSpec(req.url, headers, mode = "base64"), background = background, group = group)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ""
                }
                if (b64.isBlank()) continue
                val bytes = runCatching { Base64.decode(b64.trim()) }.getOrNull() ?: continue
                val decoded = withContext(workDispatcher) {
                    decodeCoverBytes(bytes, thumbnail = thumbnail)
                }
                if (decoded != null) return decoded
            }
            return null
        }
        return if (thumbnail) {
            val lane = if (isSlowCoverSource(song.source)) slowThumbSlots else fastThumbSlots
            lane.withPermit { attemptCandidates() }
        } else {
            attemptCandidates()
        }
    }

    suspend fun thumbnail(song: OnlineSong): ImageBitmap? {
        if (song.artwork.isBlank()) return null
        coverCache.getIfFresh(song.key)?.let {
            recordThumbSnapshot(song.key, it)
            return it
        }
        return try {
            coverCache.getOrLoad(song.key) {
                fetchDecodedCover(song, thumbnail = true, background = true, group = "thumbs")
                    ?: error("Cover unavailable")
            }.also { recordThumbSnapshot(song.key, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun loadFullCoverCached(
        song: OnlineSong,
        background: Boolean,
        group: String,
    ): ImageBitmap? {
        if (song.artwork.isBlank()) return null
        fullCoverCache.getIfFresh(song.key)?.let {
            recordFullCoverSnapshot(song.key, it)
            return it
        }
        return try {
            fullCoverCache.getOrLoad(song.key) {
                fetchDecodedCover(song, thumbnail = false, background = background, group = group)
                    ?: error("Cover unavailable")
            }.also { recordFullCoverSnapshot(song.key, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun cancelPrefetch() {
        val wasActive = prefetchActive || prefetchJob != null
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchActive = false
        if (wasActive) {
            scope.launch { gate.cancelQueued(PREFETCH_GROUP) }
        }
    }

    private suspend fun fetchHost(
        spec: HttpFetchSpec,
        background: Boolean = false,
        group: String? = null,
    ): String {
        val body = gate.run(background = background, group = group) {
            withContext(mainDispatcher) {
                val ticket = (++serial).toString()
                val reply = CompletableDeferred<String>()
                pending[ticket] = reply
                try {
                    send("fetch", ticket, encodeFetchSpec(spec))
                    val result = withTimeoutOrNull(15_000) { reply.await() }
                    if (result == null) {
                        send("cancelFetch", ticket, "")
                        error("Fetch timeout")
                    }
                    result
                } catch (e: CancellationException) {
                    send("cancelFetch", ticket, "")
                    throw e
                } finally {
                    pending.remove(ticket)
                }
            }
        }
        return body ?: throw CancellationException("Request dropped from queue")
    }

    private suspend fun bilibiliHeaders(
        background: Boolean = false,
        group: String? = null,
    ): Map<String, String> = withContext(mainDispatcher) {
        val cached = bilibiliBuvid3
        val buvid3 = if (cached != null) {
            cached
        } else {
            val existing = bilibiliBuvid3Flight
            if (existing != null) {
                runCatching { existing.await() }.getOrDefault("")
            } else {
                val flight = CompletableDeferred<String>()
                bilibiliBuvid3Flight = flight
                try {
                    val raw = try {
                        fetchHost(
                            HttpFetchSpec(
                                url = BILIBILI_SPI_URL,
                                headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                            ),
                            background = background,
                            group = group,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        ""
                    }
                    val parsed = parseBilibiliBuvid3(raw)
                    if (parsed.isNotEmpty()) bilibiliBuvid3 = parsed
                    flight.complete(parsed)
                    parsed
                } catch (e: CancellationException) {
                    flight.completeExceptionally(e)
                    throw e
                } finally {
                    if (bilibiliBuvid3Flight === flight) {
                        bilibiliBuvid3Flight = null
                    }
                }
            }
        }
        buildMap {
            put("Referer", BILIBILI_REFERER)
            put("User-Agent", ONLINE_USER_AGENT)
            if (buvid3.isNotEmpty()) put("Cookie", "buvid3=$buvid3")
        }
    }

    private val service = SearchService(workDispatcher = workDispatcher) { source, query ->
        if ((source == MusicSource.JioSaavn || source == MusicSource.CcMixter) && !query.hasLatinLetters()) {
            return@SearchService emptyList()
        }
        val group = activeSearchGroup
        val headers = when (source) {
            MusicSource.Bilibili -> bilibiliHeaders(background = false, group = group)
            else -> mapOf("User-Agent" to ONLINE_USER_AGENT)
        }
        val response = fetchHost(
            HttpFetchSpec(url = directoryRequest(source, query), headers = headers),
            background = false,
            group = group,
        )
        if (response.isBlank()) error("Empty response")
        directoryRows(source, response)
    }

    fun receive(event: String, ticket: String, value: String) {
        when (event) {
            "fetch", "search" -> pending.remove(ticket)?.complete(value)
            "file" -> {
                val id = ticket.toLongOrNull() ?: return
                if (value.isBlank() || id <= 0 || library.track(id) != null) return
                val name = value.substringBeforeLast('.')
                val artist = name.substringBefore(" - ", "").trim()
                val title = name.substringAfter(" - ").trim().ifEmpty { value }
                pickerError = false
                library = Library(library.tracks + Track(id, title, artist, value))
                updateOnlineQuery("")
            }
            "pickerError" -> pickerError = true
            "state" -> if (playbackTicket == ticket && ticket.isNotEmpty()) {
                val nextState = when (value) {
                    "playing" -> Playback.Playing
                    "paused" -> Playback.Paused
                    "ended" -> Playback.Ended
                    else -> Playback.Failed
                }
                playback = nextState
                if (nextState == Playback.Failed) {
                    selectedSong?.let { failedSong ->
                        scope.launch { streamCache.invalidate(failedSong.key) }
                    }
                }
                if (nextState == Playback.Ended || nextState == Playback.Failed) playbackTicket = ""
            }
            "position" -> if (playbackTicket == ticket && ticket.isNotEmpty()) {
                value.toLongOrNull()?.let { positionMs = it.coerceAtLeast(0L) }
            }
        }
    }

    fun pick() {
        pickerError = false
        send("pick", "", "")
    }

    fun toggleActive() {
        selected?.let(::play) ?: selectedSong?.let(::playSong)
    }

    fun play(track: Track) {
        if (selected?.id == track.id && selectedSong == null) {
            when (playback) {
                Playback.Loading -> return
                Playback.Playing -> return send("pause", playbackTicket, track.id.toString())
                Playback.Paused -> return send("resume", playbackTicket, track.id.toString())
                else -> Unit
            }
        }
        resolveJob?.cancel()
        resolveJob = null
        cancelPrefetch()
        clearLyricsState()
        clearCoverState()
        playbackTicket = (++serial).toString()
        selectedSong = null
        selected = track
        playback = Playback.Loading
        send("play", playbackTicket, track.id.toString())
    }

    fun playSong(song: OnlineSong) {
        val localId = song.libraryId
        if (localId != null) {
            library.track(localId)?.let(::play)
            return
        }
        if (song.source == MusicSource.Youtube) return
        if (selectedSong?.key == song.key && selected == null) {
            when (playback) {
                Playback.Loading -> return
                Playback.Playing -> return send("pause", playbackTicket, song.key)
                Playback.Paused -> return send("resume", playbackTicket, song.key)
                else -> Unit
            }
        }
        resolveJob?.cancel()
        cancelPrefetch()
        clearLyricsState()
        // Seed synchronously from thumbnail or full-cover cache so switching songs never flashes empty.
        clearCoverState(seed = fullCoverSnapshot[song.key] ?: thumbSnapshot[song.key])
        val ticket = (++serial).toString()
        val lyricsGroup = "lyrics:$ticket"
        val coverGroup = "cover:$ticket"
        activeLyricsGroup = lyricsGroup
        activeCoverGroup = coverGroup
        playbackTicket = ticket
        selected = null
        selectedSong = song
        playback = Playback.Loading
        resolveJob = scope.launch {
            val resolved = try {
                resolveStreamCached(song, background = false, group = "play:$ticket")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (playbackTicket != ticket) return@launch
            if (resolved != null && isSafePublicHttpsUrl(resolved.url)) {
                send("playUrl", ticket, encodePlayUrlSpec(resolved))
                scheduleNextPrefetch(song, ticket)
            } else {
                playback = Playback.Failed
                playbackTicket = ""
            }
        }
        lyricsJob = scope.launch {
            val raw = try {
                resolveLyricsCached(song, background = false, group = lyricsGroup)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            if (playbackTicket == ticket && raw.isNotBlank()) {
                lyrics = LrcParser.parse(raw)
            }
        }
        if (CoverUrlRules.resolveCoverRequest(song.source, song.artwork, thumbnail = false) != null) {
            coverJob = scope.launch {
                val full = loadFullCoverCached(song, background = false, group = coverGroup)
                if (playbackTicket == ticket && full != null) {
                    currentCover = full
                }
            }
        }
    }

    private fun scheduleNextPrefetch(currentSong: OnlineSong, ticket: String) {
        val list = online.searchSongs
        val idx = list.indexOfFirst { it.key == currentSong.key }
        if (idx < 0) return
        val nextSong = list.drop(idx + 1).firstOrNull {
            it.libraryId == null && it.source != MusicSource.Youtube
        } ?: return
        prefetchJob?.cancel()
        prefetchActive = true
        prefetchJob = scope.launch {
            if (prefetchDelayMs > 0L) delay(prefetchDelayMs)
            if (playbackTicket != ticket) return@launch
            try {
                coroutineScope {
                    launch {
                        try {
                            resolveStreamCached(nextSong, background = true, group = PREFETCH_GROUP)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Silent background prefetch failures never surface to UI.
                        }
                    }
                    launch {
                        try {
                            resolveLyricsCached(nextSong, background = true, group = PREFETCH_GROUP)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Silent background lyrics prefetch failures never surface to UI.
                        }
                    }
                    if (CoverUrlRules.resolveCoverRequest(nextSong.source, nextSong.artwork, thumbnail = false) != null) {
                        launch {
                            try {
                                if (coverCache.getIfFresh(nextSong.key) == null) {
                                    coverCache.getOrLoad(nextSong.key) {
                                        fetchDecodedCover(nextSong, thumbnail = true, background = true, group = PREFETCH_GROUP)
                                            ?: error("Cover unavailable")
                                    }.also { recordThumbSnapshot(nextSong.key, it) }
                                }
                                loadFullCoverCached(nextSong, background = true, group = PREFETCH_GROUP)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                // Silent background cover prefetch failures never surface to UI.
                            }
                        }
                    }
                }
            } finally {
                if (playbackTicket == ticket) prefetchActive = false
            }
        }
    }

    private suspend fun resolveLyricsCached(
        song: OnlineSong,
        background: Boolean = false,
        group: String?,
    ): String =
        lyricsCache.getOrLoad(
            key = song.key,
            shouldCache = { it.isNotBlank() },
        ) {
            resolveLyrics(song, background, group)
        }

    private suspend fun resolveLyrics(
        song: OnlineSong,
        background: Boolean,
        group: String?,
    ): String {
        val headers = mapOf("User-Agent" to ONLINE_USER_AGENT)
        if (song.source == MusicSource.Cloud) {
            return parseNeteaseLyrics(
                fetchHost(HttpFetchSpec(neteaseLyricUrl(song.id), headers), background = background, group = group),
            )
        }
        val query = LyricMatcher.extractLookupQuery(song) ?: return ""
        suspend fun lookup(q: com.xianqi.music.lyrics.LyricQuery): List<com.xianqi.music.lyrics.LyricCandidate> {
            val body = try {
                fetchHost(
                    HttpFetchSpec(neteaseLyricSearchUrl(q.searchQuery), headers),
                    background = background,
                    group = group,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            return LyricMatcher.rankCandidates(q, parseNeteaseLyricCandidates(body))
        }
        var ranked = lookup(query)
        if (ranked.isEmpty() && !query.requireArtistMatch && query.artistHint.isNotBlank()) {
            ranked = lookup(query.copy(artistHint = "", searchQuery = query.title))
        }
        if (ranked.isEmpty()) return ""
        val raceGroup = "${group.orEmpty()}:cand"
        val race = try {
            withTimeoutOrNull(6_000L) {
                LyricMatcher.raceLyricCandidates(ranked, maxParallel = 4) { candidate ->
                    try {
                        parseNeteaseLyrics(
                            fetchHost(
                                HttpFetchSpec(neteaseLyricUrl(candidate.id), headers),
                                background = background,
                                group = raceGroup,
                            ),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        } catch (e: CancellationException) {
            gate.cancelQueued(raceGroup)
            throw e
        }
        gate.cancelQueued(raceGroup)
        return race?.text.orEmpty()
    }

    private suspend fun resolveStreamCached(
        song: OnlineSong,
        background: Boolean,
        group: String?,
    ): NativeStreamSpec? {
        return try {
            streamCache.getOrLoad(song.key) {
                val resolved = resolveStream(song, background, group)
                    ?: throw StreamUnavailableException()
                sourceHealth.record(song.source, SourceHealthRules.Outcome.Ok)
                resolved
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            sourceHealth.record(song.source, SourceHealthRules.Outcome.Failed)
            null
        }
    }

    private suspend fun resolveStream(
        song: OnlineSong,
        background: Boolean,
        group: String?,
    ): NativeStreamSpec? {
        return when (song.source) {
            MusicSource.Cloud -> {
                val id = song.id.toLongOrNull() ?: return null
                val finalUrl = fetchHost(
                    HttpFetchSpec(
                        url = "https://music.163.com/song/media/outer/url?id=$id.mp3",
                        headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                        mode = "resolve_redirect",
                    ),
                    background = background,
                    group = group,
                ).trim()
                finalUrl.takeIf { it.isNotEmpty() && isSafePublicHttpsUrl(it) }?.let(::NativeStreamSpec)
            }
            MusicSource.Kuwo -> {
                val body = fetchHost(
                    HttpFetchSpec(
                        url = kuwoResolveUrl(song.id),
                        headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                    ),
                    background = background,
                    group = group,
                )
                parseKuwoStreamUrl(body)?.let(::NativeStreamSpec)
            }
            MusicSource.Bilibili -> {
                val headers = bilibiliHeaders(background = background, group = group)
                val pagelistBody = fetchHost(
                    HttpFetchSpec(bilibiliPagelistUrl(song.id), headers = headers),
                    background = background,
                    group = group,
                )
                val cid = parseBilibiliCid(pagelistBody) ?: return null
                val playBody = fetchHost(
                    HttpFetchSpec(bilibiliPlayUrl(song.id, cid, preferProgressiveAudio), headers = headers),
                    background = background,
                    group = group,
                )
                var streamUrl = parseBilibiliStreamUrl(playBody, preferProgressiveAudio)
                if (streamUrl == null && !preferProgressiveAudio) {
                    val fallbackBody = fetchHost(
                        HttpFetchSpec(bilibiliPlayUrl(song.id, cid, progressiveOnly = true), headers = headers),
                        background = background,
                        group = group,
                    )
                    streamUrl = parseBilibiliStreamUrl(fallbackBody, progressiveOnly = true)
                }
                streamUrl?.let {
                    NativeStreamSpec(it, mapOf("Referer" to BILIBILI_REFERER, "User-Agent" to ONLINE_USER_AGENT))
                }
            }
            MusicSource.Audius -> {
                if (!song.id.matches(Regex("^[A-Za-z0-9_-]+$"))) return null
                NativeStreamSpec("https://api.audius.co/v1/tracks/${song.id}/stream?app_name=Xianqi")
            }
            MusicSource.JioSaavn -> {
                val body = fetchHost(
                    HttpFetchSpec(
                        url = jioSaavnDetailUrl(song.id),
                        headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                    ),
                    background = background,
                    group = group,
                )
                parseJioSaavnStreamUrl(song.id, body)?.let(::NativeStreamSpec)
            }
            MusicSource.CcMixter -> {
                ccMixterStreamUrl(song.id)?.let {
                    NativeStreamSpec(it, mapOf("Referer" to CCMIXTER_REFERER, "User-Agent" to ONLINE_USER_AGENT))
                }
            }
            else -> null
        }
    }

    override fun updateOnlineQuery(query: String) {
        searchSession.cancel()
        searchJob?.cancel()
        searchJob = null
        val prevGroup = activeSearchGroup
        activeSearchGroup = null
        if (prevGroup != null) {
            scope.launch { gate.cancelQueued(prevGroup) }
        }
        online = online.withQueryDraft(query)
    }

    override fun clearRecentQueries() { online = online.copy(recentQueries = emptyList()) }

    override fun searchOnline(queryOverride: String?) {
        val query = (queryOverride ?: online.query).trim()
        updateOnlineQuery(query)
        if (query.isEmpty()) return
        val token = searchSession.begin(query)
        val group = "search:$token"
        activeSearchGroup = group
        online = online.copy(
            searchedQuery = query,
            searchBusy = true,
            recentQueries = (listOf(query) + online.recentQueries.filterNot { it == query }).take(10),
        )
        searchJob = scope.launch {
            val cacheKey = query.lowercase()
            val cachedOnline = searchCache.getIfFresh(cacheKey)
            if (cachedOnline != null) {
                val imported = library.search(query).take(30)
                    .map { OnlineSong(it.id.toString(), it.title, it.artist, MusicSource.Library) }
                val merged = mergeSearchResults(listOf(imported, cachedOnline), query)
                if (searchSession.isCurrent(token)) {
                    searchSession.finish(token)
                    activeSearchGroup = null
                    online = online.copy(
                        searchBusy = false,
                        searchSongs = merged,
                        searchMessage = if (merged.isEmpty()) "没有匹配的歌曲，试试其他关键词" else "",
                    )
                }
                return@launch
            }
            val result = service.queryProgressive(
                query = query,
                library = library,
                missing = emptySet(),
                extension = null,
                health = sourceHealth,
                gate = gate,
                requestGroup = group,
            ) { progress ->
                withContext(mainDispatcher) {
                    if (searchSession.isCurrent(token)) {
                        online = online.copy(
                            searchSongs = progress.songs,
                            searchBusy = !progress.isComplete,
                            searchMessage = if (progress.isComplete) progress.message else "",
                        )
                    }
                }
            }
            if (searchSession.isCurrent(token)) {
                searchSession.finish(token)
                activeSearchGroup = null
                val onlineOnly = result.songs.filter { it.libraryId == null }
                if (result.message.isEmpty() && onlineOnly.isNotEmpty()) {
                    searchCache.put(cacheKey, onlineOnly)
                }
                online = online.copy(
                    searchBusy = false,
                    searchSongs = result.songs,
                    searchMessage = result.message,
                )
            }
        }
    }

    companion object {
        private const val PREFETCH_GROUP = "prefetch"
    }
}

@Composable
internal fun NativeCatalogHost(catalog: NativeCatalog) {
    CompositionLocalProvider(LocalNativeCatalog provides catalog) {
        LibraryScreen(state = LibraryState(ready = true, library = catalog.library, online = catalog.online))
    }
}
