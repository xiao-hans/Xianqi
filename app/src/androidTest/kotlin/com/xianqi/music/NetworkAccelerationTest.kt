package com.xianqi.music

import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.xianqi.music.library.Library
import com.xianqi.music.net.SourceHealthRegistry
import com.xianqi.music.net.TtlMemoryCache
import com.xianqi.music.search.SearchService
import com.xianqi.music.ui.MusicSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class NetworkAccelerationTest {
    private val client = MusicSources { error("Unexpected external server") }

    @Test
    fun mediaAudioCacheInitializesAndWrapsHttpFactory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cache = MediaAudioCache.getOrCreate(context)
        assertNotNull(cache)
        assertTrue(MediaAudioCache.isReady())
        val wrapped = MediaAudioCache.wrap(context, DefaultHttpDataSource.Factory())
        assertNotNull(wrapped)
    }

    @Test
    fun progressiveSearchEmitsBeforeAllProvidersFinish() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val service = SearchService { source, query ->
            withContext(Dispatchers.IO) {
                HttpTransport.withCancelHook { client.search(source, query) }
            }
        }
        val health = SourceHealthRegistry()
        val startMs = System.currentTimeMillis()
        var firstEmissionMs = -1L
        var emissions = 0
        val result = service.queryProgressive(
            query = "piano",
            library = Library(),
            missing = emptySet(),
            extension = null,
            health = health,
        ) { progress ->
            if (progress.songs.isNotEmpty() && firstEmissionMs < 0L) {
                firstEmissionMs = System.currentTimeMillis() - startMs
            }
            emissions++
        }
        val totalMs = System.currentTimeMillis() - startMs
        Log.i(
            "NetAccelTest",
            "Progressive search piano: firstEmissionMs=$firstEmissionMs totalMs=$totalMs emissions=$emissions songs=${result.songs.size}",
        )
        assertTrue("Expected non-empty search results", result.songs.isNotEmpty())
        assertTrue("Expected first emission recorded", firstEmissionMs in 0..totalMs)
        assertTrue("Expected multiple progressive emissions, got $emissions", emissions >= 2)
    }

    @Test
    fun streamCacheAndMediaAudioCacheAccelerateReplay(): Unit = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val songs = client.search(MusicSource.Cloud, "海阔天空")
        assertTrue("Expected Netease results", songs.isNotEmpty())
        val song = songs.first()

        val cache = TtlMemoryCache<String, ResolvedStream>(
            maxEntries = 16,
            ttlMs = 240_000L,
            loaderDispatcher = Dispatchers.IO,
        )
        val resolveStart = System.currentTimeMillis()
        val firstResolved = cache.getOrLoad(song.key) {
            withContext(Dispatchers.IO) {
                HttpTransport.withCancelHook { client.resolve(song.source, song) }
            }
        }
        val firstResolveMs = System.currentTimeMillis() - resolveStart

        val cachedStart = System.currentTimeMillis()
        val secondResolved = cache.getOrLoad(song.key) {
            error("Cache hit must not re-resolve")
        }
        val cachedResolveMs = System.currentTimeMillis() - cachedStart
        assertEquals(firstResolved.uri, secondResolved.uri)
        assertTrue("Expected cache hit < 50ms, got ${cachedResolveMs}ms", cachedResolveMs < 50L)

        val cacheKey = "song:test-${song.key}"
        val tokenUri = "xianqi://test-cache/${song.key}".toUri()
        val previousResolver = PlayerSingleton.currentStreamResolver()
        var player: ExoPlayer? = null
        try {
            MediaAudioCache.remove(cacheKey)
            PlayerSingleton.setStreamResolver { spec ->
                if (spec.uri == tokenUri) {
                    spec.buildUpon()
                        .setUri(firstResolved.uri)
                        .setHttpRequestHeaders(firstResolved.headers)
                        .setKey(cacheKey)
                        .build()
                } else {
                    previousResolver?.invoke(spec) ?: spec
                }
            }
            instrumentation.runOnMainSync {
                player = PlayerSingleton.getOrCreate(context).apply {
                    volume = 1f
                    setMediaItem(MediaItem.fromUri(tokenUri))
                    playWhenReady = true
                    prepare()
                }
            }
            val deadline = System.currentTimeMillis() + 20_000L
            var ready = false
            var playing = false
            var pos = 0L
            var playerError: Throwable? = null
            while (System.currentTimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    val p = checkNotNull(player)
                    ready = p.playbackState == Player.STATE_READY
                    playing = p.isPlaying
                    pos = p.currentPosition
                    playerError = p.playerError
                }
                if (playerError != null || (ready && playing && pos >= 1_500L)) break
                Thread.sleep(200L)
            }
            assertNull("Unexpected ExoPlayer error: ${playerError?.message}", playerError)
            assertTrue("Expected ready=$ready playing=$playing pos=$pos >= 1500ms", ready && playing && pos >= 1_500L)
            val diskBytes = MediaAudioCache.sizeBytes()
            assertTrue("Expected MediaAudioCache sizeBytes > 0, got $diskBytes", diskBytes > 0L)
            assertEquals(1, PlayerSingleton.instanceCreationCount())
            Log.i(
                "NetAccelTest",
                "StreamCache firstResolveMs=$firstResolveMs cachedResolveMs=$cachedResolveMs diskCacheBytes=$diskBytes pos=$pos",
            )
        } finally {
            PlayerSingleton.setStreamResolver(previousResolver)
            instrumentation.runOnMainSync {
                player?.apply {
                    playWhenReady = false
                    stop()
                    clearMediaItems()
                }
            }
            MediaAudioCache.remove(cacheKey)
        }
    }

    @Test
    fun coverAndLyricsDiskCacheRoundTripAndEvict() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = java.io.File(context.cacheDir, "test_cover_lyrics_cache_${System.nanoTime()}")
        var now = 1_000_000L
        try {
            val cache = CoverLyricsDiskCache(
                baseDir = dir,
                maxCoverBytes = 10,
                maxLyricsBytes = 100,
                coverTtlMs = 5_000L,
                lyricsHitTtlMs = 5_000L,
                lyricsMissTtlMs = 1_000L,
                nowMs = { now },
            )
            cache.putCoverBytes("https://example.com/a.jpg", byteArrayOf(1, 2, 3, 4, 5, 6))
            assertEquals(6, cache.getCoverBytes("https://example.com/a.jpg")?.size)
            now += 100L
            cache.putCoverBytes("https://example.com/b.jpg", byteArrayOf(7, 8, 9, 10, 11, 12))
            assertNull(cache.getCoverBytes("https://example.com/a.jpg"))
            assertEquals(6, cache.getCoverBytes("https://example.com/b.jpg")?.size)

            cache.putLyricsHit("Cloud:1", "[00:01.00] Hello")
            assertEquals(
                CoverLyricsDiskCache.LyricsCacheEntry.Hit("[00:01.00] Hello"),
                cache.getLyrics("Cloud:1"),
            )
            cache.putLyricsMiss("Cloud:2")
            assertEquals(
                CoverLyricsDiskCache.LyricsCacheEntry.AuthoritativeEmpty,
                cache.getLyrics("Cloud:2"),
            )
            now += 2_000L
            assertNull(cache.getLyrics("Cloud:2"))
            assertNotNull(cache.getLyrics("Cloud:1"))
            // Reading Cloud:1 refreshed its mtime (touch), so advance strictly past lyricsHitTtlMs (5000ms).
            now += 5_001L
            assertNull(cache.getLyrics("Cloud:1"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audiusTrendingCoversLoadWithMirrorFailover(): Unit = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val songs = client.chart(com.xianqi.music.ui.Chart.Trending)
        assertTrue("Expected non-empty Audius trending list", songs.isNotEmpty())
        assertTrue(
            "Expected at least one Audius track with artworkMirrors",
            songs.any { it.artworkMirrors.isNotEmpty() },
        )
        val startMs = System.currentTimeMillis()
        var loaded = 0
        for (song in songs.take(6)) {
            val bitmap = runCatching { client.cover(song, thumbnail = true) }.getOrNull()
            if (bitmap != null) loaded++
            Log.i(
                "NetAccelTest",
                "Audius cover id=${song.id} mirrors=${song.artworkMirrors.size} ok=${bitmap != null}",
            )
        }
        val totalMs = System.currentTimeMillis() - startMs
        Log.i("NetAccelTest", "Audius covers loaded=$loaded/6 totalMs=$totalMs")
        assertTrue("Expected >= 5/6 Audius covers loaded, got $loaded/6", loaded >= 5)
    }
}
