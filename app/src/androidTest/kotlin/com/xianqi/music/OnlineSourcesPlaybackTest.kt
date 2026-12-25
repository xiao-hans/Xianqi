package com.xianqi.music

import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.xianqi.music.lyrics.LrcParser
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.OnlineSong
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class OnlineSourcesPlaybackTest {
    private val client = MusicSources { error("Unexpected external server") }

    @Test
    fun parseCloudRowsFiltersPaidFeeValues() {
        val rows = JSONArray()
            .put(JSONObject().put("id", 1).put("name", "VIP").put("fee", 1))
            .put(JSONObject().put("id", 2).put("name", "Album").put("fee", 4))
            .put(JSONObject().put("id", 3).put("name", "Free0").put("fee", 0).put("alias", JSONArray().put("free0")))
            .put(JSONObject().put("id", 4).put("name", "Free8").put("fee", 8).put("alias", JSONArray().put("Piano")))
            .put(JSONObject().put("id", 5).put("name", "NoFee"))
        val parsed = MusicSources.parseCloudRows(rows)
        assertEquals(listOf("3", "4", "5"), parsed.map { it.id })
        assertEquals("", parsed[0].alias)
        assertEquals("Piano", parsed[1].alias)
        assertEquals("", parsed[2].alias)
    }

    @Test
    fun parseBilibiliJioSaavnAndCcMixterRowsValidateFields() {
        val biliRows = JSONArray()
            .put(JSONObject().put("bvid", "BV1short").put("title", "Short").put("duration", "0:08"))
            .put(JSONObject().put("bvid", "BV1long").put("title", "Long").put("duration", "16:00"))
            .put(JSONObject().put("bvid", "invalid").put("title", "Bad").put("duration", "3:00"))
            .put(
                JSONObject()
                    .put("bvid", "BV1good99")
                    .put("title", "<em>晴天</em> &amp; Live")
                    .put("author", "Up")
                    .put("duration", "4:20")
                    .put("pic", "//i0.hdslb.com/cover.jpg"),
            )
        val bili = MusicSources.parseBilibiliRows(biliRows)
        assertEquals(1, bili.size)
        assertEquals("晴天 & Live", bili.single().title)
        assertEquals("https://i0.hdslb.com/cover.jpg", bili.single().artwork)

        val saavnRows = JSONArray()
            .put(JSONObject().put("id", "bad2").put("song", "NoEnc"))
            .put(
                JSONObject()
                    .put("id", "pyJaNwrF")
                    .put("song", "Faded &amp; Mix")
                    .put("primary_artists", "Artist")
                    .put("is_drm", "1")
                    .put("encrypted_media_url", "XYZ"),
            )
        assertEquals(listOf("pyJaNwrF"), MusicSources.parseJioSaavnRows(saavnRows).map { it.id })

        val ccRows = JSONArray()
            .put(
                JSONObject().put("upload_id", 1).put("upload_name", "Ogg")
                    .put("files", JSONArray().put(JSONObject().put("download_url", "https://ccmixter.org/content/a/b.ogg"))),
            )
            .put(
                JSONObject().put("upload_id", 71611).put("upload_name", "Warm")
                    .put("user_name", "speck")
                    .put("download_url", "https://ccmixter.org/content/speck/warm.mp3"),
            )
        assertEquals(listOf("speck/warm.mp3"), MusicSources.parseCcMixterRows(ccRows).map { it.id })
    }

    @Test
    fun pureChineseQueryShortCircuitsJioSaavnAndCcMixter() {
        assertTrue(client.search(MusicSource.JioSaavn, "晴天").isEmpty())
        assertTrue(client.search(MusicSource.CcMixter, "海阔天空").isEmpty())
    }

    @Test
    fun bilibiliLivePlaybackAdvancesPosition() {
        verifyLiveSource(MusicSource.Bilibili, "晴天")
    }

    @Test
    fun jioSaavnLivePlaybackAdvancesPosition() {
        verifyLiveSource(MusicSource.JioSaavn, "Faded")
    }

    @Test
    fun ccMixterLivePlaybackAdvancesPosition() {
        verifyLiveSource(MusicSource.CcMixter, "piano")
    }

    @Test
    fun neteaseFreeLivePlaybackAdvancesPosition() {
        verifyLiveSource(MusicSource.Cloud, "海阔天空")
    }

    @Test
    fun bilibiliAndJioSaavnAutoMatchSyncedLyrics() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val biliLrc = client.lyrics(
            OnlineSong(
                "BV1BZbSzZEGT",
                "【𝐇𝐢-𝐑𝐞𝐬无损音质】｜《晴天》- 周杰伦 -‘故事的小黄花’",
                "VV音乐局",
                MusicSource.Bilibili,
            ),
        )
        val biliParsed = LrcParser.parse(biliLrc)
        assertTrue(
            "Expected synced lyrics for Bilibili 晴天, got synced=${biliParsed.isSynced} lines=${biliParsed.lines.size}",
            biliParsed.isSynced && biliParsed.lines.size >= 5,
        )

        val fadedLrc = client.lyrics(OnlineSong("test", "Faded", "Alan Walker", MusicSource.JioSaavn))
        val fadedParsed = LrcParser.parse(fadedLrc)
        assertTrue(
            "Expected synced lyrics for JioSaavn Faded (Alan Walker), got synced=${fadedParsed.isSynced} lines=${fadedParsed.lines.size}",
            fadedParsed.isSynced && fadedParsed.lines.size >= 5,
        )

        val wrongArtistLrc = client.lyrics(OnlineSong("test", "Faded", "Gurinder Gill", MusicSource.JioSaavn))
        assertTrue(
            "Must not attach Alan Walker lyrics to Gurinder Gill track",
            !wrongArtistLrc.contains("Alan Walker"),
        )
        Log.i(
            "OnlineSourcesTest",
            "Lyrics matched bili=${biliParsed.lines.size} lines, faded=${fadedParsed.lines.size} lines, wrongArtistBlank=${wrongArtistLrc.isBlank()}",
        )
    }

    private fun verifyLiveSource(source: MusicSource, query: String) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val songs = client.search(source, query)
        assertTrue("Expected non-empty search results for $source ($query)", songs.isNotEmpty())

        val resolvedPair = songs.take(5).firstNotNullOfOrNull { song ->
            runCatching { song to client.resolve(source, song) }.getOrNull()
        }
        assertNotNull("Expected at least one playable track for $source ($query)", resolvedPair)
        val (song, resolved) = resolvedPair!!
        assertEquals("https", resolved.uri.scheme)
        Log.i(
            "OnlineSourcesTest",
            "Resolved source=$source id=${song.id} host=${resolved.uri.host} headers=${resolved.headers.keys}",
        )

        val tokenUri = "xianqi://test-stream/${source.name}-${song.id}".toUri()
        val previousResolver = PlayerSingleton.currentStreamResolver()
        var player: ExoPlayer? = null
        try {
            PlayerSingleton.setStreamResolver { spec ->
                if (spec.uri == tokenUri) {
                    spec.buildUpon()
                        .setUri(resolved.uri)
                        .setHttpRequestHeaders(resolved.headers)
                        .build()
                } else {
                    previousResolver?.invoke(spec) ?: spec
                }
            }
            instrumentation.runOnMainSync {
                player = PlayerSingleton.getOrCreate(instrumentation.targetContext).apply {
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
            assertNull("Unexpected ExoPlayer error for $source: ${playerError?.message}", playerError)
            assertEquals(1, PlayerSingleton.instanceCreationCount())
            Log.i("OnlineSourcesTest", "Played source=$source ready=$ready playing=$playing pos=$pos")
            assertTrue(
                "Expected $source ready=$ready playing=$playing pos=$pos >= 1500ms",
                ready && playing && pos >= 1_500L,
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
        }
    }
}
