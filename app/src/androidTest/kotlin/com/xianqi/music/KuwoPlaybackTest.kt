package com.xianqi.music

import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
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

class KuwoPlaybackTest {
    private val client = MusicSources { error("Unexpected external server") }

    @Test
    fun parseKuwoRowsFiltersPaidAndDecodesEntities() {
        val rows = JSONArray()
            .put(
                JSONObject()
                    .put("MUSICRID", "MUSIC_101")
                    .put("SONGNAME", "Pay&nbsp;Type")
                    .put("ARTIST", "Artist A")
                    .put("payInfo", JSONObject().put("paytype", 3)),
            )
            .put(
                JSONObject()
                    .put("MUSICRID", "MUSIC_102")
                    .put("SONGNAME", "Cannot Play")
                    .put("ARTIST", "Artist B")
                    .put("payInfo", JSONObject().put("cannotOnlinePlay", "1")),
            )
            .put(
                JSONObject()
                    .put("MUSICRID", "MUSIC_103")
                    .put("SONGNAME", "Vip Fee")
                    .put("ARTIST", "Artist C")
                    .put("payInfo", JSONObject().put("feeType", JSONObject().put("vip", "1"))),
            )
            .put(
                JSONObject()
                    .put("MUSICRID", "MUSIC_104")
                    .put("SONGNAME", "Song Fee")
                    .put("ARTIST", "Artist D")
                    .put("payInfo", JSONObject().put("feeType", JSONObject().put("song", "1"))),
            )
            .put(
                JSONObject()
                    .put("MUSICRID", "MUSIC_105")
                    .put("SONGNAME", "Album Fee")
                    .put("ARTIST", "Artist E")
                    .put("payInfo", JSONObject().put("feeType", JSONObject().put("album", "1"))),
            )
            .put(
                JSONObject()
                    .put("MUSICRID", "MUSIC_540844")
                    .put("SONGNAME", "晴天&nbsp;It&apos;s &quot;OK&quot; &amp; Fine")
                    .put("ARTIST", "吴雨霏&amp;Guest")
                    .put("web_albumpic_short", "120/s4s62/73/3496301654.jpg")
                    .put(
                        "payInfo",
                        JSONObject()
                            .put("paytype", 0)
                            .put("cannotOnlinePlay", "0")
                            .put(
                                "feeType",
                                JSONObject().put("vip", "0").put("song", "0").put("album", "0"),
                            ),
                    ),
            )

        val parsed = MusicSources.parseKuwoRows(rows)
        assertEquals(1, parsed.size)
        val song = parsed.single()
        assertEquals("540844", song.id)
        assertEquals("晴天 It's \"OK\" & Fine", song.title)
        assertEquals("吴雨霏 / Guest", song.artist)
        assertEquals(MusicSource.Kuwo, song.source)
        assertEquals("https://img1.kuwo.cn/star/albumcover/120/s4s62/73/3496301654.jpg", song.artwork)
    }

    @Test
    fun normalizeKuwoStreamUrlRejectsVipPlaceholderAndUntrustedHost() {
        val upgraded = MusicSources.normalizeKuwoStreamUrl(
            "http://kw-bj.kuwo.cn/token/nf/resource/n1/57/53/2807689603.mp3",
        )
        assertEquals("https", upgraded.protocol)
        assertEquals("kw-bj.kuwo.cn", upgraded.host)
        assertEquals("/token/nf/resource/n1/57/53/2807689603.mp3", upgraded.path)

        assertTrue(
            runCatching {
                MusicSources.normalizeKuwoStreamUrl(
                    "https://kw-bj.kuwo.cn/token/nf/resource/n1/69/32/588957081.mp3",
                )
            }.isFailure,
        )
        assertTrue(
            runCatching {
                MusicSources.normalizeKuwoStreamUrl("https://evil.example.com/a.mp3")
            }.isFailure,
        )
    }

    @Test
    fun normalizeKuwoCoverUrlRewritesBrokenKwcdnHost() {
        val fixed = MusicSources.normalizeKuwoCoverUrl(
            "http://img1.kwcdn.kuwo.cn/star/albumcover/240/s3s94/93/211513640.jpg",
            thumbnail = true,
        )
        assertEquals(
            "https://img1.kuwo.cn/star/albumcover/240/s3s94/93/211513640.jpg",
            fixed,
        )
        val upgraded = MusicSources.normalizeKuwoCoverUrl(
            "http://img1.kuwo.cn/star/albumcover/120/s4s62/73/3496301654.jpg",
            thumbnail = false,
        )
        assertEquals(
            "https://img1.kuwo.cn/star/albumcover/500/s4s62/73/3496301654.jpg",
            upgraded,
        )
    }

    @Test
    fun formatKuwoLyricsProducesSyncedLrc() {
        val lines = JSONArray()
            .put(JSONObject().put("time", "0.0").put("lineLyric", "晴天 - 周杰伦"))
            .put(JSONObject().put("time", "2.25").put("lineLyric", "词：周杰伦"))
            .put(JSONObject().put("time", "65.5").put("lineLyric", "故事的小黄花"))
            .put(JSONObject().put("time", "-1").put("lineLyric", "无效时间"))
            .put(JSONObject().put("time", "10.0").put("lineLyric", "   "))

        val lrc = MusicSources.formatKuwoLyrics(lines)
        val parsed = LrcParser.parse(lrc)
        assertTrue(parsed.isSynced)
        assertEquals(3, parsed.lines.size)
        assertEquals(0L, parsed.lines[0].timeMs)
        assertEquals(2250L, parsed.lines[1].timeMs)
        assertEquals(65_500L, parsed.lines[2].timeMs)
        assertEquals("故事的小黄花", parsed.lines[2].text)
    }

    @Test
    fun kuwoLiveSearchResolveAndExoPlayerAdvancesPosition() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val songs = client.search(MusicSource.Kuwo, "晴天")
        assertTrue("Expected non-empty Kuwo search results", songs.isNotEmpty())
        assertTrue(songs.all { it.source == MusicSource.Kuwo })

        val resolved = songs.take(5).firstNotNullOfOrNull { song ->
            runCatching { song to client.resolve(MusicSource.Kuwo, song) }.getOrNull()
        }
        assertNotNull("Expected at least one playable Kuwo result", resolved)
        val (song, resolvedStream) = resolved!!
        val uri = resolvedStream.uri
        assertEquals("https", uri.scheme)
        assertTrue(uri.host.orEmpty().endsWith(".kuwo.cn"))
        assertTrue(!uri.path.orEmpty().endsWith("/588957081.mp3"))
        Log.i("KuwoPlaybackTest", "Resolved song=${song.id} title=${song.title} host=${uri.host}")

        var player: ExoPlayer? = null
        try {
            instrumentation.runOnMainSync {
                player = PlayerSingleton.getOrCreate(instrumentation.targetContext).apply {
                    volume = 1f
                    setMediaItem(MediaItem.fromUri(uri))
                    playWhenReady = true
                    prepare()
                }
            }
            val deadline = System.currentTimeMillis() + 15_000L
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
            Log.i("KuwoPlaybackTest", "Playback state ready=$ready playing=$playing pos=$pos")
            assertTrue(
                "Expected ExoPlayer ready=$ready playing=$playing pos=$pos >= 1500ms",
                ready && playing && pos >= 1_500L,
            )
        } finally {
            instrumentation.runOnMainSync {
                player?.apply {
                    playWhenReady = false
                    stop()
                    clearMediaItems()
                }
            }
        }
    }

    @Test
    fun kuwoVipTrackIsRejected() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val vipSong = OnlineSong("26445261", "起风了", "买辣椒也用券", MusicSource.Kuwo)
        assertTrue(runCatching { client.resolve(MusicSource.Kuwo, vipSong) }.isFailure)
    }

    @Test
    fun kuwoLiveLyricsAndCoverWork() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("livePlayback") == "true")
        val lyricSong = OnlineSong("228908", "晴天", "周杰伦", MusicSource.Kuwo)
        val parsed = LrcParser.parse(client.lyrics(lyricSong))
        assertTrue("Expected synced Kuwo lyrics", parsed.lines.isNotEmpty() && parsed.isSynced)

        val songs = client.search(MusicSource.Kuwo, "十年")
        val withArtwork = songs.firstOrNull { it.artwork.isNotBlank() }
        assertNotNull("Expected a Kuwo search result with artwork", withArtwork)
        val bitmap = client.cover(withArtwork!!, thumbnail = true)
        assertNotNull("Expected Kuwo thumbnail bitmap to decode", bitmap)
        Log.i("KuwoPlaybackTest", "Cover decoded ${bitmap!!.width}x${bitmap.height} for ${withArtwork.id}")
    }
}
