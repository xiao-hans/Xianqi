package com.xianqi.music.ui

import androidx.compose.runtime.*
import com.xianqi.music.library.Library
import com.xianqi.music.library.Track
import com.xianqi.music.lyrics.LrcParser
import com.xianqi.music.lyrics.LyricMatcher
import com.xianqi.music.lyrics.ParsedLyrics
import com.xianqi.music.search.SearchService
import com.xianqi.music.search.hasLatinLetters
import kotlinx.coroutines.*

internal val LocalNativeCatalog = staticCompositionLocalOf<NativeCatalog?> { null }

/** App lifetime. Host callbacks, pending requests and UI state are confined to the main thread. */
internal class NativeCatalog(
    private val send: (String, String, String) -> Unit,
    private val preferProgressiveAudio: Boolean = false,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
) : SearchActions {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var serial = 0L
    private val pending = mutableMapOf<String, CompletableDeferred<String>>()
    private var searchJob: Job? = null
    private var resolveJob: Job? = null
    private var lyricsJob: Job? = null
    private var generation = 0L
    private var playbackTicket = ""
    private var bilibiliBuvid3: String? = null

    var online by mutableStateOf(OnlineState())
        private set
    var library by mutableStateOf(Library())
        private set
    var selected by mutableStateOf<Track?>(null)
        private set
    var selectedSong by mutableStateOf<OnlineSong?>(null)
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
        lyrics = ParsedLyrics(emptyList(), 0L, isSynced = false)
        positionMs = 0L
        lyricsExpanded = false
    }

    private suspend fun fetchHost(spec: HttpFetchSpec): String = withContext(mainDispatcher) {
        val ticket = (++serial).toString()
        val reply = CompletableDeferred<String>()
        pending[ticket] = reply
        try {
            send("fetch", ticket, encodeFetchSpec(spec))
            withTimeoutOrNull(15_000) { reply.await() } ?: error("Fetch timeout")
        } finally {
            pending.remove(ticket)
        }
    }

    private suspend fun bilibiliHeaders(): Map<String, String> = withContext(mainDispatcher) {
        val cached = bilibiliBuvid3
        val buvid3 = if (cached != null) {
            cached
        } else {
            val raw = runCatching {
                fetchHost(
                    HttpFetchSpec(
                        url = BILIBILI_SPI_URL,
                        headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                    ),
                )
            }.getOrDefault("")
            parseBilibiliBuvid3(raw).also { if (it.isNotEmpty()) bilibiliBuvid3 = it }
        }
        buildMap {
            put("Referer", BILIBILI_REFERER)
            put("User-Agent", ONLINE_USER_AGENT)
            if (buvid3.isNotEmpty()) put("Cookie", "buvid3=$buvid3")
        }
    }

    private val service = SearchService { source, query ->
        if ((source == MusicSource.JioSaavn || source == MusicSource.CcMixter) && !query.hasLatinLetters()) {
            return@SearchService emptyList()
        }
        val headers = when (source) {
            MusicSource.Bilibili -> bilibiliHeaders()
            else -> mapOf("User-Agent" to ONLINE_USER_AGENT)
        }
        val response = fetchHost(HttpFetchSpec(url = directoryRequest(source, query), headers = headers))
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
                playback = when (value) {
                    "playing" -> Playback.Playing
                    "paused" -> Playback.Paused
                    "ended" -> Playback.Ended
                    else -> Playback.Failed
                }
                if (playback == Playback.Ended || playback == Playback.Failed) playbackTicket = ""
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
        clearLyricsState()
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
        clearLyricsState()
        val ticket = (++serial).toString()
        playbackTicket = ticket
        selected = null
        selectedSong = song
        playback = Playback.Loading
        resolveJob = scope.launch {
            val resolved = try {
                resolveStream(song)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (playbackTicket != ticket) return@launch
            if (resolved != null && isSafePublicHttpsUrl(resolved.url)) {
                send("playUrl", ticket, encodePlayUrlSpec(resolved))
            } else {
                playback = Playback.Failed
                playbackTicket = ""
            }
        }
        lyricsJob = scope.launch {
            val raw = try {
                resolveLyrics(song)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            if (playbackTicket == ticket && raw.isNotBlank()) {
                lyrics = LrcParser.parse(raw)
            }
        }
    }

    private suspend fun resolveLyrics(song: OnlineSong): String {
        val headers = mapOf("User-Agent" to ONLINE_USER_AGENT)
        if (song.source == MusicSource.Cloud) {
            return parseNeteaseLyrics(fetchHost(HttpFetchSpec(neteaseLyricUrl(song.id), headers)))
        }
        val query = LyricMatcher.extractLookupQuery(song) ?: return ""
        suspend fun lookup(q: com.xianqi.music.lyrics.LyricQuery): List<com.xianqi.music.lyrics.LyricCandidate> {
            val body = runCatching { fetchHost(HttpFetchSpec(neteaseLyricSearchUrl(q.searchQuery), headers)) }
                .getOrDefault("")
            return LyricMatcher.rankCandidates(q, parseNeteaseLyricCandidates(body))
        }
        var ranked = lookup(query)
        if (ranked.isEmpty() && !query.requireArtistMatch && query.artistHint.isNotBlank()) {
            ranked = lookup(query.copy(artistHint = "", searchQuery = query.title))
        }
        var plainFallback = ""
        for (candidate in ranked) {
            val raw = runCatching {
                parseNeteaseLyrics(fetchHost(HttpFetchSpec(neteaseLyricUrl(candidate.id), headers)))
            }.getOrDefault("")
            if (LyricMatcher.isUsableSyncedLyrics(raw)) return raw
            if (plainFallback.isEmpty() && raw.isNotBlank()) plainFallback = raw
        }
        return plainFallback
    }

    private suspend fun resolveStream(song: OnlineSong): NativeStreamSpec? {
        return when (song.source) {
            MusicSource.Cloud -> {
                val id = song.id.toLongOrNull() ?: return null
                val finalUrl = fetchHost(
                    HttpFetchSpec(
                        url = "https://music.163.com/song/media/outer/url?id=$id.mp3",
                        headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                        mode = "resolve_redirect",
                    ),
                ).trim()
                finalUrl.takeIf { it.isNotEmpty() && isSafePublicHttpsUrl(it) }?.let(::NativeStreamSpec)
            }
            MusicSource.Kuwo -> {
                val body = fetchHost(
                    HttpFetchSpec(
                        url = kuwoResolveUrl(song.id),
                        headers = mapOf("User-Agent" to ONLINE_USER_AGENT),
                    ),
                )
                parseKuwoStreamUrl(body)?.let(::NativeStreamSpec)
            }
            MusicSource.Bilibili -> {
                val headers = bilibiliHeaders()
                val pagelistBody = fetchHost(HttpFetchSpec(bilibiliPagelistUrl(song.id), headers = headers))
                val cid = parseBilibiliCid(pagelistBody) ?: return null
                val playBody = fetchHost(
                    HttpFetchSpec(bilibiliPlayUrl(song.id, cid, preferProgressiveAudio), headers = headers),
                )
                var streamUrl = parseBilibiliStreamUrl(playBody, preferProgressiveAudio)
                if (streamUrl == null && !preferProgressiveAudio) {
                    val fallbackBody = fetchHost(
                        HttpFetchSpec(bilibiliPlayUrl(song.id, cid, progressiveOnly = true), headers = headers),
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
        generation++
        searchJob?.cancel()
        online = online.withQueryDraft(query)
    }

    override fun clearRecentQueries() { online = online.copy(recentQueries = emptyList()) }

    override fun searchOnline(queryOverride: String?) {
        val query = (queryOverride ?: online.query).trim()
        updateOnlineQuery(query)
        if (query.isEmpty()) return
        val request = generation
        online = online.copy(
            searchedQuery = query,
            searchBusy = true,
            recentQueries = (listOf(query) + online.recentQueries.filterNot { it == query }).take(10),
        )
        searchJob = scope.launch {
            val result = service.query(query, library, emptySet(), null)
            if (generation == request) online = online.copy(
                searchBusy = false,
                searchSongs = result.songs,
                searchMessage = result.message,
            )
        }
    }
}

@Composable
internal fun NativeCatalogHost(catalog: NativeCatalog) {
    CompositionLocalProvider(LocalNativeCatalog provides catalog) {
        LibraryScreen(state = LibraryState(ready = true, library = catalog.library, online = catalog.online))
    }
}
