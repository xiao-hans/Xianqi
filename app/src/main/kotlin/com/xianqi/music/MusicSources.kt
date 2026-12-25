package com.xianqi.music

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import com.xianqi.music.lyrics.LyricCandidate
import com.xianqi.music.lyrics.LyricMatcher
import com.xianqi.music.net.ConcurrencyGate
import com.xianqi.music.net.CoverUrlRules
import com.xianqi.music.search.JioSaavnCipher
import com.xianqi.music.search.hasLatinLetters
import com.xianqi.music.ui.BILIBILI_REFERER
import com.xianqi.music.ui.BILIBILI_SPI_URL
import com.xianqi.music.ui.CCMIXTER_REFERER
import com.xianqi.music.ui.Chart
import com.xianqi.music.ui.KUWO_VIP_NOTICE_PATH
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.ONLINE_USER_AGENT
import com.xianqi.music.ui.OnlineSong
import com.xianqi.music.ui.ccMixterContentPath
import com.xianqi.music.ui.ccMixterStreamUrl
import com.xianqi.music.ui.cleanAlias
import com.xianqi.music.ui.decodeHtmlEntities
import com.xianqi.music.ui.isSafePublicHttpsUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Locale
import kotlin.math.round

internal data class ResolvedStream(
    val uri: Uri,
    val headers: Map<String, String> = emptyMap(),
)

internal data class LyricsFetchOutcome(
    val text: String,
    val authoritative: Boolean,
)

internal interface NetworkIoRunner {
    suspend fun <T> run(background: Boolean, group: String, block: () -> T): T?
}

internal class MusicSources(
    private val diskCache: CoverLyricsDiskCache? = null,
    private val endpoint: (MusicSource) -> String,
) {
    private val bilibiliLock = Any()
    @Volatile private var bilibiliBuvid3: String? = null

    fun search(source: MusicSource, query: String): List<OnlineSong> {
        val rows = when (source) {
            MusicSource.All, MusicSource.Library -> error("Select a provider")
            MusicSource.Cloud -> request(
                source, "api/search/get", "s" to query, "type" to "1",
                "limit" to "20", "offset" to "0",
            ).getJSONObject("result").optJSONArray("songs") ?: JSONArray()
            MusicSource.Kuwo -> {
                val url = "https://search.kuwo.cn/r.s".toUri().buildUpon()
                    .appendQueryParameter("all", query)
                    .appendQueryParameter("ft", "music")
                    .appendQueryParameter("client", "kt")
                    .appendQueryParameter("cluster", "0")
                    .appendQueryParameter("strategy", "2012")
                    .appendQueryParameter("encoding", "utf8")
                    .appendQueryParameter("rformat", "json")
                    .appendQueryParameter("mobi", "1")
                    .appendQueryParameter("issubtitle", "1")
                    .appendQueryParameter("show_copyright_off", "1")
                    .appendQueryParameter("pn", "0")
                    .appendQueryParameter("rn", "30")
                    .build()
                    .toString()
                return parseKuwoRows(fetchJson(url).optJSONArray("abslist") ?: JSONArray())
            }
            MusicSource.Bilibili -> {
                val url = "https://api.bilibili.com/x/web-interface/search/type".toUri().buildUpon()
                    .appendQueryParameter("search_type", "video")
                    .appendQueryParameter("tids", "3")
                    .appendQueryParameter("keyword", query)
                    .appendQueryParameter("page", "1")
                    .appendQueryParameter("page_size", "20")
                    .build()
                    .toString()
                val json = fetchJson(url, bilibiliHeaders())
                val arr = json.optJSONObject("data")?.optJSONArray("result") ?: JSONArray()
                return parseBilibiliRows(arr)
            }
            MusicSource.Audius -> request(
                source, "tracks/search", "query" to query, "limit" to "20",
                "app_name" to "Xianqi",
            ).getJSONArray("data")
            MusicSource.JioSaavn -> {
                if (!query.hasLatinLetters()) return emptyList()
                val url = "https://www.jiosaavn.com/api.php".toUri().buildUpon()
                    .appendQueryParameter("__call", "search.getResults")
                    .appendQueryParameter("_format", "json")
                    .appendQueryParameter("_marker", "0")
                    .appendQueryParameter("cc", "in")
                    .appendQueryParameter("includeMetaTags", "1")
                    .appendQueryParameter("q", query)
                    .appendQueryParameter("p", "1")
                    .appendQueryParameter("n", "15")
                    .build()
                    .toString()
                val arr = fetchJson(url).optJSONArray("results") ?: JSONArray()
                return parseJioSaavnRows(arr)
            }
            MusicSource.CcMixter -> {
                if (!query.hasLatinLetters()) return emptyList()
                val url = "https://ccmixter.org/api/query".toUri().buildUpon()
                    .appendQueryParameter("search", query)
                    .appendQueryParameter("search_type", "all")
                    .appendQueryParameter("format", "json")
                    .appendQueryParameter("dataview", "links_dl")
                    .appendQueryParameter("limit", "8")
                    .build()
                    .toString()
                return parseCcMixterRows(fetchJsonArray(url, mapOf("User-Agent" to ONLINE_USER_AGENT)))
            }
            MusicSource.Netease, MusicSource.Xinghai -> {
                val result = request(MusicSource.Netease, "cloudsearch", "keywords" to query, "limit" to "30")
                    .getJSONObject("result")
                if (result.optInt("songCount", -1) == 0) return emptyList()
                result.getJSONArray("songs")
            }
            MusicSource.QQ -> qq("searchSong", JSONObject().put("keyword", query)).getJSONArray("songs")
            MusicSource.Youtube -> request(source, "search", "q" to query).getJSONArray("songs")
        }
        return parse(source, rows)
    }

    fun chart(chart: Chart): List<OnlineSong> {
        if (chart == Chart.Trending) {
            return parse(
                MusicSource.Audius,
                request(
                    MusicSource.Audius, "tracks/trending",
                    "limit" to "25", "app_name" to "Xianqi",
                ).getJSONArray("data"),
            )
        }
        val id = if (chart == Chart.New) "3779629" else "3778678"
        return parse(
            MusicSource.Cloud,
            request(MusicSource.Cloud, "api/playlist/detail", "id" to id)
                .getJSONObject("result").getJSONArray("tracks"),
        )
    }

    private fun parse(source: MusicSource, rows: JSONArray): List<OnlineSong> {
        return (0 until minOf(rows.length(), 30)).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = row.optString("id")
            if (source == MusicSource.Audius) {
                if (!row.optBoolean("is_streamable") || row.optBoolean("is_stream_gated") ||
                    row.optJSONObject("access")?.optBoolean("stream") == false
                ) return@mapNotNull null
                val title = row.optString("title")
                if (title.isBlank() || !id.matches(SAAVN_ID_REGEX)) return@mapNotNull null
                val artObj = row.optJSONObject("artwork")
                val artwork = artObj?.optString("480x480").orEmpty()
                    .ifBlank { artObj?.optString("150x150").orEmpty() }
                val mirrorArr = artObj?.optJSONArray("mirrors")
                val mirrors = buildList {
                    if (mirrorArr != null) {
                        for (m in 0 until minOf(mirrorArr.length(), 4)) {
                            val link = mirrorArr.optString(m).trim()
                            if (link.isNotEmpty()) add(link)
                        }
                    }
                }
                return@mapNotNull OnlineSong(
                    id, title, row.optJSONObject("user")?.optString("name").orEmpty(),
                    source, artwork, artworkMirrors = mirrors,
                )
            }
            if (source == MusicSource.Cloud && row.has("fee")) {
                val fee = row.optInt("fee", 0)
                if (fee !in setOf(0, 8)) return@mapNotNull null
            }
            val title = row.optString("name")
            if (id.isBlank() || id == "null" || title.isBlank()) return@mapNotNull null
            val artists = row.optJSONArray("ar") ?: row.optJSONArray("artists") ?: JSONArray()
            val artist = (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") }
                .joinToString(" / ")
            val alias = if (source == MusicSource.Cloud) extractCloudAlias(row, title) else ""
            OnlineSong(id, title, artist, source, row.optJSONObject("album")?.optString("picUrl").orEmpty(), alias)
        }.distinctBy { it.id }
    }

    fun lyrics(song: OnlineSong): String = runBlocking {
        lyricsFast(
            song = song,
            background = false,
            group = "lyrics:${song.key}",
            runner = object : NetworkIoRunner {
                override suspend fun <T> run(background: Boolean, group: String, block: () -> T): T? =
                    withContext(Dispatchers.IO) { HttpTransport.withCancelHook(block) }
            },
        ).text
    }

    suspend fun lyricsFast(
        song: OnlineSong,
        background: Boolean,
        group: String,
        runner: NetworkIoRunner,
    ): LyricsFetchOutcome {
        return when (song.source) {
            MusicSource.Cloud -> {
                val raw = try {
                    runner.run(background, group) {
                        request(
                            song.source, "api/song/lyric",
                            "id" to song.id, "lv" to "1", "kv" to "1", "tv" to "-1",
                        ).optJSONObject("lrc")?.optString("lyric").orEmpty()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (raw == null) LyricsFetchOutcome("", authoritative = false)
                else LyricsFetchOutcome(raw, authoritative = true)
            }
            MusicSource.Kuwo -> raceKuwoLyrics(song, background, group, runner)
            MusicSource.Bilibili, MusicSource.JioSaavn, MusicSource.Audius, MusicSource.CcMixter ->
                matchPublicLyricsFast(song, background, group, runner)
            else -> LyricsFetchOutcome("", authoritative = true)
        }
    }

    private suspend fun raceKuwoLyrics(
        song: OnlineSong,
        background: Boolean,
        group: String,
        runner: NetworkIoRunner,
    ): LyricsFetchOutcome {
        if (!song.id.matches(DIGITS_REGEX)) {
            return matchPublicLyricsFast(song, background, group, runner)
        }
        val raceGroup = "$group:race"
        val kuwoUrl = "https://m.kuwo.cn/newh5/singles/songinfoandlrc".toUri().buildUpon()
            .appendQueryParameter("musicId", song.id)
            .appendQueryParameter("httpsStatus", "1")
            .build()
            .toString()
        val kuwoResult = CompletableDeferred<LyricsFetchOutcome>()
        val publicResult = CompletableDeferred<LyricsFetchOutcome>()
        val winner = CompletableDeferred<LyricsFetchOutcome?>()
        return try {
            val outcome = withTimeoutOrNull(8_000L) {
                coroutineScope {
                    val kuwoJob = launch {
                        var text = ""
                        var hadError = false
                        for (attempt in 0 until 2) {
                            val json = try {
                                runner.run(background, raceGroup) { fetchJson(kuwoUrl) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                hadError = true
                                null
                            }
                            if (json != null) {
                                if (json.optInt("status") == 200) {
                                    val lines = json.optJSONObject("data")?.optJSONArray("lrclist")
                                    if (lines != null) text = formatKuwoLyrics(lines)
                                    hadError = false
                                    break
                                }
                                // Authoritative non-200 status (e.g., 301 upstream lookup error): do not sleep-retry.
                                break
                            }
                            if (attempt == 0) delay(250L)
                        }
                        val out = LyricsFetchOutcome(text, authoritative = !hadError)
                        kuwoResult.complete(out)
                        if (LyricMatcher.isUsableSyncedLyrics(text)) winner.complete(out)
                    }
                    val publicJob = launch {
                        val out = try {
                            matchPublicLyricsFast(song, background, raceGroup, runner)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            LyricsFetchOutcome("", authoritative = false)
                        }
                        publicResult.complete(out)
                        if (LyricMatcher.isUsableSyncedLyrics(out.text)) winner.complete(out)
                    }
                    val watcher = launch {
                        kuwoJob.join()
                        publicJob.join()
                        winner.complete(null)
                    }
                    val picked = winner.await()
                    watcher.cancel()
                    if (picked != null) {
                        kuwoJob.cancel()
                        publicJob.cancel()
                        ConcurrencyGate.outbound.cancelQueued(raceGroup)
                        picked
                    } else {
                        val k = if (kuwoResult.isCompleted && !kuwoResult.isCancelled) kuwoResult.await() else LyricsFetchOutcome("", false)
                        val p = if (publicResult.isCompleted && !publicResult.isCancelled) publicResult.await() else LyricsFetchOutcome("", false)
                        when {
                            k.text.isNotBlank() -> k
                            p.text.isNotBlank() -> p
                            else -> LyricsFetchOutcome("", authoritative = k.authoritative && p.authoritative)
                        }
                    }
                }
            }
            outcome ?: run {
                ConcurrencyGate.outbound.cancelQueued(raceGroup)
                val k = if (kuwoResult.isCompleted && !kuwoResult.isCancelled) kuwoResult.await() else null
                val p = if (publicResult.isCompleted && !publicResult.isCancelled) publicResult.await() else null
                k?.takeIf { it.text.isNotBlank() }
                    ?: p?.takeIf { it.text.isNotBlank() }
                    ?: LyricsFetchOutcome("", authoritative = false)
            }
        } catch (e: CancellationException) {
            ConcurrencyGate.outbound.cancelQueued(raceGroup)
            throw e
        }
    }

    private suspend fun matchPublicLyricsFast(
        song: OnlineSong,
        background: Boolean,
        group: String,
        runner: NetworkIoRunner,
    ): LyricsFetchOutcome {
        val query = LyricMatcher.extractLookupQuery(song) ?: return LyricsFetchOutcome("", authoritative = true)
        suspend fun lookup(q: com.xianqi.music.lyrics.LyricQuery): Pair<List<LyricCandidate>, Boolean> {
            val songs = try {
                runner.run(background, group) {
                    request(
                        MusicSource.Cloud, "api/search/get",
                        "s" to q.searchQuery, "type" to "1", "limit" to "8", "offset" to "0",
                    ).optJSONObject("result")?.optJSONArray("songs") ?: JSONArray()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } ?: return emptyList<LyricCandidate>() to false
            val candidates = (0 until songs.length()).mapNotNull { i ->
                val row = songs.optJSONObject(i) ?: return@mapNotNull null
                val id = row.optString("id").trim()
                val title = row.optString("name").trim()
                if (id.isEmpty() || id == "null" || title.isEmpty()) return@mapNotNull null
                val artists = row.optJSONArray("ar") ?: row.optJSONArray("artists") ?: JSONArray()
                val artist = (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") }
                    .joinToString(" / ")
                val alias = extractCloudAlias(row, title)
                LyricCandidate(id, title, artist, alias)
            }.distinctBy { it.id }
            return LyricMatcher.rankCandidates(q, candidates) to true
        }
        var (ranked, lookupOk) = lookup(query)
        if (ranked.isEmpty() && !query.requireArtistMatch && query.artistHint.isNotBlank()) {
            val (fallbackRanked, fallbackOk) = lookup(query.copy(artistHint = "", searchQuery = query.title))
            ranked = fallbackRanked
            lookupOk = lookupOk && fallbackOk
        }
        if (ranked.isEmpty()) {
            return LyricsFetchOutcome("", authoritative = lookupOk)
        }
        val raceGroup = "$group:cand"
        val race = try {
            withTimeoutOrNull(6_000L) {
                LyricMatcher.raceLyricCandidates(ranked, maxParallel = 4) { candidate ->
                    try {
                        runner.run(background, raceGroup) {
                            request(
                                MusicSource.Cloud, "api/song/lyric",
                                "id" to candidate.id, "lv" to "1", "kv" to "1", "tv" to "-1",
                            ).optJSONObject("lrc")?.optString("lyric").orEmpty()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        } catch (e: CancellationException) {
            ConcurrencyGate.outbound.cancelQueued(raceGroup)
            throw e
        }
        ConcurrencyGate.outbound.cancelQueued(raceGroup)
        return if (race == null) {
            LyricsFetchOutcome("", authoritative = false)
        } else {
            LyricsFetchOutcome(race.text, authoritative = !race.hadFailure && lookupOk)
        }
    }

    private fun isSlowOverseasSource(source: MusicSource): Boolean =
        source == MusicSource.Audius || source == MusicSource.JioSaavn || source == MusicSource.CcMixter

    fun cachedCoverBitmap(song: OnlineSong, thumbnail: Boolean = false): androidx.compose.ui.graphics.ImageBitmap? {
        val cache = diskCache ?: return null
        val req = CoverUrlRules.resolveCoverRequest(song.source, song.artwork, thumbnail) ?: return null
        val bytes = cache.getCoverBytes(req.url) ?: return null
        return decodeBitmap(bytes, thumbnail)
    }

    fun cover(song: OnlineSong, thumbnail: Boolean = false): androidx.compose.ui.graphics.ImageBitmap? {
        if (song.source == MusicSource.Kuwo) {
            val raw = song.artwork.ifBlank {
                if (!song.id.matches(DIGITS_REGEX)) ""
                else fetchJson(
                    "https://m.kuwo.cn/newh5/singles/songinfoandlrc".toUri().buildUpon()
                        .appendQueryParameter("musicId", song.id)
                        .appendQueryParameter("httpsStatus", "1")
                        .build()
                        .toString(),
                ).takeIf { it.optInt("status") == 200 }
                    ?.optJSONObject("data")
                    ?.optJSONObject("songinfo")
                    ?.optString("pic")
                    .orEmpty()
            }
            val primary = normalizeKuwoCoverUrl(raw, thumbnail)
            if (primary.isBlank()) return null
            val image = runCatching { downloadBitmap(primary, thumbnail, slowOverseas = false) }.getOrNull()
            if (image != null) return image
            if (!thumbnail && song.artwork.isNotBlank()) {
                val fallback = normalizeKuwoCoverUrl(song.artwork, thumbnail = true)
                if (fallback.isNotBlank() && fallback != primary) {
                    return runCatching { downloadBitmap(fallback, thumbnail, slowOverseas = false) }.getOrNull()
                }
            }
            return null
        }
        val artwork = if (song.source == MusicSource.Cloud && song.artwork.isBlank()) {
            request(song.source, "api/song/detail/", "ids" to "[${song.id}]")
                .getJSONArray("songs").getJSONObject(0).getJSONObject("album").getString("picUrl")
        } else {
            song.artwork
        }
        val candidates = CoverUrlRules.resolveCoverCandidates(
            song.source, artwork, thumbnail, song.artworkMirrors,
        )
        if (candidates.isEmpty()) return null
        val cacheKey = candidates.first().url
        diskCache?.getCoverBytes(cacheKey)?.let { cached ->
            decodeBitmap(cached, thumbnail)?.let { return it }
        }
        val slowOverseas = isSlowOverseasSource(song.source)
        for (req in candidates.take(3)) {
            val headers = if (req.referer.isNotEmpty()) mapOf("Referer" to req.referer) else emptyMap()
            try {
                val bitmap = downloadBitmap(
                    link = req.url,
                    thumbnail = thumbnail,
                    extraHeaders = headers,
                    cacheKey = cacheKey,
                    slowOverseas = slowOverseas,
                )
                if (bitmap != null) return bitmap
            } catch (e: CancellationException) {
                throw e
            } catch (e: InterruptedIOException) {
                if (e !is SocketTimeoutException && Thread.currentThread().isInterrupted) throw e
            } catch (_: Exception) {
                // Fall over to next mirror candidate.
            }
        }
        return null
    }

    private fun downloadBitmap(
        link: String,
        thumbnail: Boolean,
        extraHeaders: Map<String, String> = emptyMap(),
        cacheKey: String = link,
        slowOverseas: Boolean = false,
    ): androidx.compose.ui.graphics.ImageBitmap? {
        diskCache?.getCoverBytes(cacheKey)?.let { cached ->
            decodeBitmap(cached, thumbnail)?.let { return it }
        }
        val headers = buildMap {
            put("User-Agent", ONLINE_USER_AGENT)
            putAll(extraHeaders)
        }
        val connectMs = when {
            slowOverseas && thumbnail -> 5_500
            slowOverseas -> 6_000
            thumbnail -> 3_500
            else -> 5_000
        }
        val readMs = when {
            slowOverseas && thumbnail -> 7_000
            slowOverseas -> 8_000
            thumbnail -> 4_000
            else -> 7_000
        }
        val bytes = HttpTransport.openAndRun(
            url = URL(checkedUrl(link).toString()),
            connectTimeoutMs = connectMs,
            readTimeoutMs = readMs,
            followRedirects = true,
            headers = headers,
        ) { connection ->
            HttpTransport.readBytes64K(connection, maxBytes = 4_000_000)
        }
        val bitmap = decodeBitmap(bytes, thumbnail) ?: return null
        diskCache?.putCoverBytes(cacheKey, bytes)
        return bitmap
    }

    private fun decodeBitmap(
        bytes: ByteArray,
        thumbnail: Boolean,
    ): androidx.compose.ui.graphics.ImageBitmap? {
        if (bytes.isEmpty()) return null
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        options.inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val maxSize = if (thumbnail) 180 else 1024
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    fun resolve(source: MusicSource, song: OnlineSong): ResolvedStream {
        val link = when (source) {
            MusicSource.All, MusicSource.Library -> error("Missing provider")
            MusicSource.Cloud -> return ResolvedStream(cloudStream(song.id.toLong()))
            MusicSource.Kuwo -> return ResolvedStream(kuwoStream(song.id))
            MusicSource.Bilibili -> return bilibiliStream(song.id)
            MusicSource.Audius -> "https://api.audius.co/v1/tracks/${song.id}/stream?app_name=Xianqi"
            MusicSource.JioSaavn -> return jioSaavnStream(song.id)
            MusicSource.CcMixter -> return ccMixterStream(song.id)
            MusicSource.Netease -> request(source, "song/url", "id" to song.id)
                .getJSONArray("data").getJSONObject(0).getString("url")
            MusicSource.QQ -> qq("getSongUrl", song.id).getString("url")
            MusicSource.Xinghai -> request(
                source, "", "source" to "wy", "songmid" to song.id,
                "name" to song.title, "singer" to song.artist, "quality" to "128k",
            ).also { require(it.getInt("code") == 200) }.getString("url")
            MusicSource.Youtube -> "https://music.youtube.com/watch".toUri().buildUpon()
                .appendQueryParameter("v", song.id).build().toString()
        }
        return ResolvedStream(checkedUrl(link))
    }

    private fun bilibiliHeaders(): Map<String, String> {
        val cached = bilibiliBuvid3
        val buvid3 = if (cached != null) {
            cached
        } else {
            synchronized(bilibiliLock) {
                bilibiliBuvid3 ?: runCatching {
                    fetchJson(BILIBILI_SPI_URL, mapOf("User-Agent" to ONLINE_USER_AGENT))
                        .optJSONObject("data")?.optString("b_3").orEmpty()
                }.getOrDefault("").also { if (it.isNotEmpty()) bilibiliBuvid3 = it }
            }
        }
        return buildMap {
            put("Referer", BILIBILI_REFERER)
            put("User-Agent", ONLINE_USER_AGENT)
            if (buvid3.isNotEmpty()) put("Cookie", "buvid3=$buvid3")
        }
    }

    private fun ccMixterHeaders(): Map<String, String> = mapOf(
        "Referer" to CCMIXTER_REFERER,
        "User-Agent" to ONLINE_USER_AGENT,
    )

    private fun bilibiliStream(bvid: String): ResolvedStream {
        require(BVID_REGEX.matches(bvid))
        val headers = bilibiliHeaders()
        val pagelistUrl = "https://api.bilibili.com/x/player/pagelist".toUri().buildUpon()
            .appendQueryParameter("bvid", bvid)
            .build()
            .toString()
        val cid = fetchJson(pagelistUrl, headers)
            .optJSONArray("data")?.optJSONObject(0)?.optLong("cid", 0L) ?: 0L
        require(cid > 0L) { "Missing Bilibili cid" }

        val dashUrl = "https://api.bilibili.com/x/player/playurl".toUri().buildUpon()
            .appendQueryParameter("bvid", bvid)
            .appendQueryParameter("cid", cid.toString())
            .appendQueryParameter("qn", "64")
            .appendQueryParameter("fnval", "16")
            .appendQueryParameter("fourk", "0")
            .build()
            .toString()
        val dashCandidates = runCatching {
            val json = fetchJson(dashUrl, headers)
            extractBilibiliDashCandidates(json)
        }.getOrDefault(emptyList())

        val streamHeaders = mapOf("Referer" to BILIBILI_REFERER, "User-Agent" to ONLINE_USER_AGENT)
        for (candidate in dashCandidates.take(6)) {
            val probed = runCatching {
                probeStream(candidate, streamHeaders, allowUpgradeHost = ::isBilibiliCdnHost)
            }.getOrNull()
            if (probed != null) return ResolvedStream(probed, streamHeaders)
        }

        val html5Url = "https://api.bilibili.com/x/player/playurl".toUri().buildUpon()
            .appendQueryParameter("bvid", bvid)
            .appendQueryParameter("cid", cid.toString())
            .appendQueryParameter("qn", "16")
            .appendQueryParameter("platform", "html5")
            .appendQueryParameter("high_quality", "0")
            .build()
            .toString()
        val fallbackUrl = fetchJson(html5Url, headers)
            .optJSONObject("data")?.optJSONArray("durl")?.optJSONObject(0)?.optString("url").orEmpty()
        require(fallbackUrl.isNotBlank()) { "Bilibili stream unavailable" }
        val probedFallback = probeStream(
            fallbackUrl, streamHeaders, allowUpgradeHost = ::isBilibiliCdnHost, acceptVideoMp4 = true,
        )
        return ResolvedStream(probedFallback, streamHeaders)
    }

    private fun jioSaavnStream(id: String): ResolvedStream {
        require(SAAVN_ID_REGEX.matches(id))
        val url = "https://www.jiosaavn.com/api.php".toUri().buildUpon()
            .appendQueryParameter("__call", "song.getDetails")
            .appendQueryParameter("_format", "json")
            .appendQueryParameter("_marker", "0")
            .appendQueryParameter("cc", "in")
            .appendQueryParameter("pids", id)
            .build()
            .toString()
        val root = fetchJson(url)
        val item = root.optJSONObject(id) ?: root.optJSONArray("songs")?.optJSONObject(0)
            ?: error("JioSaavn song unavailable")
        val more = item.optJSONObject("more_info")
        val enc = item.optString("encrypted_media_url")
            .ifBlank { more?.optString("encrypted_media_url").orEmpty() }
        require(enc.isNotBlank()) { "Missing encrypted_media_url" }
        val prefer320 = item.optString("320kbps")
            .ifBlank { more?.optString("320kbps").orEmpty() }
            .equals("true", ignoreCase = true)
        val candidates = listOfNotNull(
            JioSaavnCipher.decryptUrl(enc, prefer320 = prefer320),
            if (prefer320) JioSaavnCipher.decryptUrl(enc, prefer320 = false) else null,
        ).distinct()
        require(candidates.isNotEmpty()) { "Failed to decrypt JioSaavn stream" }
        val headers = mapOf("User-Agent" to ONLINE_USER_AGENT)
        for (candidate in candidates) {
            val probed = runCatching {
                probeStream(candidate, headers, allowUpgradeHost = { it.endsWith(".saavncdn.com") })
            }.getOrNull()
            if (probed != null) return ResolvedStream(probed)
        }
        error("JioSaavn stream unavailable")
    }

    private fun ccMixterStream(id: String): ResolvedStream {
        val streamUrl = ccMixterStreamUrl(id) ?: error("Invalid ccMixter path")
        val streamHeaders = ccMixterHeaders()
        val probed = probeStream(streamUrl, streamHeaders, allowUpgradeHost = { it == "ccmixter.org" })
        return ResolvedStream(probed, streamHeaders)
    }

    private fun probeStream(
        rawUrl: String,
        headers: Map<String, String>,
        allowUpgradeHost: (String) -> Boolean,
        acceptVideoMp4: Boolean = false,
    ): Uri {
        var current = upgradeIfAllowed(rawUrl, allowUpgradeHost)
        repeat(5) {
            require(isSafePublicHttpsUrl(current.toString()))
            val reqHeaders = buildMap {
                putAll(headers)
                put("Range", "bytes=0-255")
            }
            val nextUrl = HttpTransport.openAndRun(
                url = current,
                connectTimeoutMs = 6_000,
                readTimeoutMs = 8_000,
                followRedirects = false,
                headers = reqHeaders,
            ) { connection ->
                when (connection.responseCode) {
                    200, 206 -> {
                        val type = connection.contentType.orEmpty().substringBefore(';').lowercase()
                        val validType = type.startsWith("audio/") ||
                            type == "application/octet-stream" ||
                            (acceptVideoMp4 && type == "video/mp4")
                        require(validType) { "Unexpected content type: $type" }
                        val (eof, hasData) = HttpTransport.probeAndDrain(connection)
                        require(hasData)
                        eof to null
                    }
                    301, 302, 303, 307, 308 -> {
                        val location = requireNotNull(connection.getHeaderField("Location"))
                        val target = URL(current, location)
                        false to upgradeIfAllowed(target.toString(), allowUpgradeHost)
                    }
                    else -> error("Stream unavailable: HTTP ${connection.responseCode}")
                }
            }
            if (nextUrl == null) return checkedUrl(current.toString())
            current = nextUrl
        }
        error("Too many redirects")
    }

    private fun upgradeIfAllowed(rawUrl: String, allowUpgradeHost: (String) -> Boolean): URL {
        val parsed = URL(rawUrl.trim())
        require(parsed.userInfo == null)
        return when (parsed.protocol) {
            "https" -> parsed
            "http" -> {
                require(allowUpgradeHost(parsed.host.lowercase()))
                URL("https", parsed.host, parsed.port, parsed.file)
            }
            else -> error("Unsupported scheme")
        }
    }

    private fun cloudStream(id: Long): Uri {
        var url = URL("https://music.163.com/song/media/outer/url?id=$id.mp3")
        repeat(5) {
            val nextUrl = HttpTransport.openAndRun(
                url = url,
                connectTimeoutMs = 6_000,
                readTimeoutMs = 8_000,
                followRedirects = false,
                headers = mapOf("Range" to "bytes=0-255"),
            ) { connection ->
                when (connection.responseCode) {
                    200, 206 -> {
                        val type = connection.contentType.orEmpty().substringBefore(';')
                        require(type.startsWith("audio/") || type == "application/octet-stream")
                        val (eof, hasData) = HttpTransport.probeAndDrain(connection)
                        require(hasData)
                        eof to null
                    }
                    301, 302, 303, 307, 308 -> {
                        val target = URL(url, requireNotNull(connection.getHeaderField("Location")))
                        require(target.protocol in listOf("http", "https"))
                        require(target.host.endsWith(".music.126.net") || target.host.endsWith(".music.163.com"))
                        false to URL("https", target.host, target.file)
                    }
                    else -> error("Stream unavailable")
                }
            }
            if (nextUrl == null) return checkedUrl(url.toString())
            url = nextUrl
        }
        error("Too many redirects")
    }

    private fun kuwoStream(id: String): Uri {
        require(id.matches(DIGITS_REGEX))
        val endpointUrl = "https://antiserver.kuwo.cn/anti.s".toUri().buildUpon()
            .appendQueryParameter("type", "convert_url3")
            .appendQueryParameter("rid", id)
            .appendQueryParameter("format", "mp3")
            .build()
            .toString()
        val json = fetchJson(endpointUrl)
        require(json.optInt("code") == 200)
        var url = normalizeKuwoStreamUrl(json.optString("url").trim())
        repeat(5) {
            val nextUrl = HttpTransport.openAndRun(
                url = url,
                connectTimeoutMs = 6_000,
                readTimeoutMs = 8_000,
                followRedirects = false,
                headers = mapOf("User-Agent" to ONLINE_USER_AGENT, "Range" to "bytes=0-255"),
            ) { connection ->
                when (connection.responseCode) {
                    200, 206 -> {
                        val type = connection.contentType.orEmpty().substringBefore(';')
                        require(type.startsWith("audio/") || type == "application/octet-stream")
                        val (eof, hasData) = HttpTransport.probeAndDrain(connection)
                        require(hasData)
                        require(!url.path.endsWith(KUWO_VIP_NOTICE_PATH))
                        eof to null
                    }
                    301, 302, 303, 307, 308 -> {
                        val target = URL(url, requireNotNull(connection.getHeaderField("Location")))
                        false to normalizeKuwoStreamUrl(target.toString())
                    }
                    else -> error("Stream unavailable")
                }
            }
            if (nextUrl == null) return checkedUrl(url.toString())
            url = nextUrl
        }
        error("Too many redirects")
    }

    private fun qq(method: String, param: Any): JSONObject =
        request(
            MusicSource.QQ, "", "vendor" to "qq", "method" to method,
            "params" to JSONArray().put(param).toString(),
        ).getJSONObject("data")

    private fun request(source: MusicSource, path: String, vararg params: Pair<String, String>): JSONObject {
        val root = when (source) {
            MusicSource.Cloud -> "https://music.163.com".toUri()
            MusicSource.Audius -> "https://api.audius.co/v1".toUri()
            else -> checkedUrl(endpoint(source).trim().trimEnd('/'))
        }
        require(root.query == null && root.fragment == null)
        val builder = root.buildUpon()
        if (path.isNotEmpty()) builder.appendEncodedPath(path)
        params.forEach { (key, value) -> builder.appendQueryParameter(key, value) }
        return fetchJson(builder.build().toString())
    }

    private fun fetchJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject =
        JSONObject(fetchBody(url, headers))

    private fun fetchJsonArray(url: String, headers: Map<String, String> = emptyMap()): JSONArray =
        JSONArray(fetchBody(url, headers))

    private fun fetchBody(url: String, headers: Map<String, String> = emptyMap()): String {
        val reqHeaders = buildMap {
            put("User-Agent", ONLINE_USER_AGENT)
            putAll(headers)
        }
        return HttpTransport.openAndRun(
            url = URL(checkedUrl(url).toString()),
            connectTimeoutMs = 6_000,
            readTimeoutMs = 10_000,
            followRedirects = false,
            headers = reqHeaders,
        ) { connection ->
            require(connection.responseCode == 200)
            HttpTransport.readText64K(connection, maxChars = 2_000_000)
        }
    }

    private fun checkedUrl(value: String): Uri {
        val uri = value.toUri()
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
        return uri
    }

    companion object {
        private val DIGITS_REGEX = Regex("\\d+")
        private val BVID_REGEX = Regex("^BV[0-9A-Za-z]+$")
        private val SAAVN_ID_REGEX = Regex("^[A-Za-z0-9_-]+$")
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val KWCDN_REGEX = Regex("^https?://img\\d*\\.kwcdn\\.kuwo\\.cn/", RegexOption.IGNORE_CASE)

        private fun isBilibiliCdnHost(host: String): Boolean =
            host.endsWith(".bilivideo.com") || host.endsWith(".bilivideo.cn")

        private fun parseDurationSeconds(raw: String): Int? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            val parts = trimmed.split(':').map { it.toIntOrNull() ?: return null }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> null
            }
        }

        private fun normalizeBilibiliCoverUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val fixed = when {
                trimmed.startsWith("//") -> "https:$trimmed"
                trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
                trimmed.startsWith("https://") -> trimmed
                else -> return ""
            }
            return fixed.takeIf(::isSafePublicHttpsUrl).orEmpty()
        }

        private fun firstCcMixterMp3Path(row: JSONObject): String? {
            ccMixterContentPath(row.optString("download_url"))?.let { return it }
            val files = row.optJSONArray("files") ?: return null
            for (i in 0 until files.length()) {
                val entry = files.optJSONObject(i) ?: continue
                ccMixterContentPath(entry.optString("download_url"))?.let { return it }
            }
            return null
        }

        private fun extractCloudAlias(row: JSONObject, title: String): String {
            val aliases = row.optJSONArray("alias") ?: row.optJSONArray("alia") ?: return ""
            for (i in 0 until aliases.length()) {
                val cleaned = cleanAlias(aliases.optString(i), title)
                if (cleaned.isNotEmpty()) return cleaned
            }
            return ""
        }

        internal fun parseCloudRows(rows: JSONArray): List<OnlineSong> =
            (0 until minOf(rows.length(), 30)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                if (row.has("fee")) {
                    val fee = row.optInt("fee", 0)
                    if (fee !in setOf(0, 8)) return@mapNotNull null
                }
                val id = row.optString("id")
                val title = row.optString("name")
                if (id.isBlank() || id == "null" || title.isBlank()) return@mapNotNull null
                val artists = row.optJSONArray("ar") ?: row.optJSONArray("artists") ?: JSONArray()
                val artist = (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") }
                    .joinToString(" / ")
                val alias = extractCloudAlias(row, title)
                OnlineSong(id, title, artist, MusicSource.Cloud, row.optJSONObject("album")?.optString("picUrl").orEmpty(), alias)
            }.distinctBy { it.id }

        internal fun parseBilibiliRows(rows: JSONArray): List<OnlineSong> =
            (0 until minOf(rows.length(), 30)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val bvid = row.optString("bvid").trim()
                if (!BVID_REGEX.matches(bvid)) return@mapNotNull null
                val durSec = parseDurationSeconds(row.optString("duration"))
                if (durSec != null && durSec !in 15..900) return@mapNotNull null
                val title = decodeHtmlEntities(row.optString("title").replace(HTML_TAG_REGEX, "")).trim()
                if (title.isBlank()) return@mapNotNull null
                val artist = decodeHtmlEntities(row.optString("author")).trim()
                val artwork = normalizeBilibiliCoverUrl(row.optString("pic"))
                OnlineSong(bvid, title, artist, MusicSource.Bilibili, artwork)
            }.distinctBy { it.id }

        internal fun extractBilibiliDashCandidates(json: JSONObject): List<String> {
            if (json.optInt("code", -1) != 0) return emptyList()
            val audio = json.optJSONObject("data")?.optJSONObject("dash")?.optJSONArray("audio")
                ?: return emptyList()
            val sorted = (0 until audio.length()).mapNotNull { audio.optJSONObject(it) }
                .sortedByDescending { it.optLong("bandwidth", 0L) }
            val all = buildList {
                for (track in sorted) {
                    val base = track.optString("baseUrl").ifBlank { track.optString("base_url") }.trim()
                    if (base.isNotEmpty()) add(base)
                    val backups = track.optJSONArray("backupUrl") ?: track.optJSONArray("backup_url")
                    if (backups != null) {
                        for (j in 0 until backups.length()) {
                            val b = backups.optString(j).trim()
                            if (b.isNotEmpty()) add(b)
                        }
                    }
                }
            }.distinct()
            val official = all.filter { raw ->
                runCatching { isBilibiliCdnHost(URL(raw).host.lowercase()) }.getOrDefault(false)
            }
            val other = all.filterNot { it in official }
            return official + other
        }

        internal fun parseJioSaavnRows(rows: JSONArray): List<OnlineSong> =
            (0 until minOf(rows.length(), 30)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val more = row.optJSONObject("more_info")
                val enc = row.optString("encrypted_media_url")
                    .ifBlank { more?.optString("encrypted_media_url").orEmpty() }
                if (enc.isBlank()) return@mapNotNull null
                val id = row.optString("id").trim()
                if (!SAAVN_ID_REGEX.matches(id)) return@mapNotNull null
                val title = decodeHtmlEntities(row.optString("song").ifBlank { row.optString("title") }).trim()
                if (title.isBlank()) return@mapNotNull null
                val artist = decodeHtmlEntities(
                    row.optString("primary_artists").ifBlank { row.optString("singers") },
                ).trim()
                val artwork = row.optString("image").replaceFirst("http://", "https://")
                    .takeIf(::isSafePublicHttpsUrl).orEmpty()
                OnlineSong(id, title, artist, MusicSource.JioSaavn, artwork)
            }.distinctBy { it.id }

        internal fun parseCcMixterRows(rows: JSONArray): List<OnlineSong> =
            (0 until minOf(rows.length(), 30)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val contentPath = firstCcMixterMp3Path(row) ?: return@mapNotNull null
                val title = decodeHtmlEntities(row.optString("upload_name")).trim()
                if (title.isBlank()) return@mapNotNull null
                val artist = decodeHtmlEntities(
                    row.optString("user_real_name").ifBlank { row.optString("user_name") },
                ).trim()
                OnlineSong(contentPath, title, artist, MusicSource.CcMixter)
            }.distinctBy { it.id }

        internal fun parseKuwoRows(rows: JSONArray): List<OnlineSong> =
            (0 until minOf(rows.length(), 30)).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val payInfo = row.optJSONObject("payInfo")
                if (payInfo != null) {
                    if (payInfo.optString("cannotOnlinePlay") == "1") return@mapNotNull null
                    if (payInfo.optInt("paytype", 0) != 0) return@mapNotNull null
                    val fee = payInfo.optJSONObject("feeType")
                    if (fee != null && listOf("vip", "song", "album").any { key ->
                            val value = fee.optString(key)
                            value.isNotEmpty() && value != "0"
                        }
                    ) return@mapNotNull null
                }
                val id = row.optString("MUSICRID").removePrefix("MUSIC_").trim()
                if (!id.matches(DIGITS_REGEX)) return@mapNotNull null
                val title = decodeHtmlEntities(row.optString("SONGNAME").ifBlank { row.optString("NAME") }).trim()
                if (title.isBlank()) return@mapNotNull null
                val artist = decodeHtmlEntities(row.optString("ARTIST"))
                    .split('&')
                    .map(String::trim)
                    .filter(String::isNotEmpty)
                    .joinToString(" / ")
                val albumPic = row.optString("web_albumpic_short").trim()
                val artistPic = row.optString("web_artistpic_short").trim()
                val artwork = when {
                    albumPic.isNotEmpty() -> "https://img1.kuwo.cn/star/albumcover/$albumPic"
                    artistPic.isNotEmpty() -> "https://img1.kuwo.cn/star/starheads/$artistPic"
                    else -> ""
                }
                val alias = cleanAlias(row.optString("ALIAS").ifBlank { row.optString("SUBTITLE") }, title)
                OnlineSong(id, title, artist, MusicSource.Kuwo, artwork, alias)
            }.distinctBy { it.id }

        internal fun normalizeKuwoStreamUrl(raw: String): URL {
            val parsed = URL(raw)
            require(parsed.protocol in listOf("http", "https"))
            require(parsed.host.endsWith(".kuwo.cn") && parsed.userInfo == null)
            require(!parsed.path.endsWith(KUWO_VIP_NOTICE_PATH))
            return URL("https", parsed.host, parsed.file)
        }

        internal fun normalizeKuwoCoverUrl(raw: String, thumbnail: Boolean): String =
            CoverUrlRules.normalizeKuwoCoverUrl(raw, thumbnail)

        internal fun formatKuwoLyrics(lines: JSONArray): String = buildString {
            var appended = false
            for (i in 0 until lines.length()) {
                val item = lines.optJSONObject(i) ?: continue
                val text = item.optString("lineLyric").trim()
                val time = item.optString("time").toDoubleOrNull()
                if (text.isEmpty() || time == null || !time.isFinite() || time < 0.0) continue
                val totalMs = round(time * 1000.0).toLong().coerceAtLeast(0L)
                if (appended) append('\n')
                append(
                    String.format(
                        Locale.US,
                        "[%02d:%02d.%02d]%s",
                        totalMs / 60_000L,
                        (totalMs % 60_000L) / 1_000L,
                        (totalMs % 1_000L) / 10L,
                        text,
                    ),
                )
                appended = true
            }
        }
    }
}
