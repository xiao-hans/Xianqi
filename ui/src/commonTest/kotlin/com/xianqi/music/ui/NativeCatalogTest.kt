package com.xianqi.music.ui

import com.xianqi.music.net.ConcurrencyGate
import com.xianqi.music.search.SearchService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeCatalogTest {
    @Test fun directoryQueriesEncodeUserTextAsOneParameter() {
        for (source in SearchService.builtInProviders) {
            val url = directoryRequest(source, "云 &+#")
            assertTrue(url.startsWith("https://"), "Not HTTPS for $source: $url")
            assertTrue("%E4%BA%91%20%26%2B%23" in url, "Missing encoded query for $source: $url")
        }
    }

    @Test fun directoryResultsKeepProviderIdentifiersArtistsAndFilterUnplayable() {
        val cloud = directoryRows(
            MusicSource.Cloud,
            """{"result":{"songs":[
                {"id":1,"name":"VIP","fee":1,"artists":[{"name":"X"}]},
                {"id":7,"name":"T","fee":8,"alias":["Piano"],"artists":[{"name":"A"},{"name":"B"}]},
                {"id":8,"name":"Same","fee":0,"alia":["same"],"artists":[{"name":"A"}]}
            ]}}""",
        )
        val kuwo = directoryRows(
            MusicSource.Kuwo,
            """{"abslist":[
                {"MUSICRID":"MUSIC_9","SONGNAME":"Paid","ARTIST":"Z","payInfo":{"paytype":2}},
                {"MUSICRID":"MUSIC_7","SONGNAME":"T&apos;s","ARTIST":"A&amp;B","ALIAS":"Sub&nbsp;Name","web_albumpic_short":"120/x.jpg",
                 "payInfo":{"paytype":0,"cannotOnlinePlay":"0","feeType":{"vip":"0","song":"0","album":"0"}}},
                null
            ]}""",
        )
        val audius = directoryRows(
            MusicSource.Audius,
            """{"data":[
                {"id":"bad1","title":"No","is_streamable":false,"user":{"name":"C"}},
                {"id":"bad2","title":"Gated","is_stream_gated":true,"user":{"name":"C"}},
                {"id":"7","title":"T","is_streamable":true,"access":{"stream":true},"user":{"name":"C"}}
            ]}""",
        )
        val bili = directoryRows(
            MusicSource.Bilibili,
            """{"data":{"result":[
                {"bvid":"BV1short","title":"Short","author":"Up","duration":"0:10"},
                {"bvid":"BV1long","title":"Long","author":"Up","duration":"20:00"},
                {"bvid":"BV1abc123","title":"<em>晴天</em> &amp; Live","author":"VV","duration":"4:30","pic":"//i0.hdslb.com/a.jpg"}
            ]}}""",
        )
        val saavn = directoryRows(
            MusicSource.JioSaavn,
            """{"results":[
                {"id":"noenc","song":"MissingEnc"},
                {"id":"pyJaNwrF","song":"Faded &amp; More","primary_artists":"Artist","is_drm":"1","encrypted_media_url":"XYZ"}
            ]}""",
        )
        val ccmixter = directoryRows(
            MusicSource.CcMixter,
            """[
                {"upload_id":1,"upload_name":"NoMp3","user_name":"u","files":[{"download_url":"https://ccmixter.org/content/a/b.ogg"}]},
                {"upload_id":71611,"upload_name":"Warm Breeze","user_name":"speck","download_url":"https://ccmixter.org/content/speck/warm.mp3"}
            ]""",
        )
        assertEquals(
            listOf(
                "Cloud:7",
                "Cloud:8",
                "Kuwo:7",
                "Audius:7",
                "Bilibili:BV1abc123",
                "JioSaavn:pyJaNwrF",
                "CcMixter:speck/warm.mp3",
            ),
            (cloud + kuwo + audius + bili + saavn + ccmixter).map { it.key },
        )
        assertEquals("A / B", cloud[0].artist)
        assertEquals("Piano", cloud[0].alias)
        assertEquals("", cloud[1].alias)
        assertEquals("T's", kuwo.single().title)
        assertEquals("Sub Name", kuwo.single().alias)
        assertEquals("https://img1.kuwo.cn/star/albumcover/120/x.jpg", kuwo.single().artwork)
        assertEquals("晴天 & Live", bili.single().title)
        assertEquals("https://i0.hdslb.com/a.jpg", bili.single().artwork)
        assertEquals("Faded & More", saavn.single().title)
    }

    @Test fun streamUrlParsersValidateHostsAndRejectVipNotice() {
        assertNull(parseKuwoStreamUrl("""{"code":200,"url":"https://kw-bj.kuwo.cn/a/588957081.mp3"}"""))
        assertNull(parseKuwoStreamUrl("""{"code":200,"url":"https://evil.example.com/a.mp3"}"""))
        assertEquals(
            "https://kw-bj.kuwo.cn/a/12345.mp3",
            parseKuwoStreamUrl("""{"code":200,"url":"http://kw-bj.kuwo.cn/a/12345.mp3"}"""),
        )

        val dashBody = """{"code":0,"data":{"dash":{"audio":[
            {"bandwidth":90000,"baseUrl":"https://edge.mountaintoys.cn/low.m4s","backupUrl":["https://upos-sz-mirrorhw.bilivideo.com/low.m4s"]},
            {"bandwidth":180000,"baseUrl":"https://xy1.mcdn.bilivideo.cn:8082/hi.m4s","backupUrl":["https://upos-sz-mirrorcos.bilivideo.com/hi.m4s"]}
        ]}}}"""
        assertEquals(
            "https://xy1.mcdn.bilivideo.cn:8082/hi.m4s",
            parseBilibiliStreamUrl(dashBody, progressiveOnly = false),
        )
        val progBody = """{"code":0,"data":{"durl":[{"url":"https://upos-sz-estgcos.bilivideo.com/full.mp4"}]}}"""
        assertEquals(
            "https://upos-sz-estgcos.bilivideo.com/full.mp4",
            parseBilibiliStreamUrl(progBody, progressiveOnly = true),
        )

        val saavnBody = """{"pyJaNwrF":{"is_drm":"1","320kbps":"true","encrypted_media_url":"ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDywEJgms1+V9O7GRSgcBlXZNjsdwqLexJU6UzNjj0z7w075h9s5H3TuRw7tS9a8Gtq"}}"""
        val saavnUrl = parseJioSaavnStreamUrl("pyJaNwrF", saavnBody)
        assertNotNull(saavnUrl)
        assertTrue(saavnUrl.startsWith("https://aac.saavncdn.com/") && saavnUrl.endsWith("_320.mp4"))

        assertEquals("https://ccmixter.org/content/speck/test.mp3", ccMixterStreamUrl("speck/test.mp3"))
        assertNull(ccMixterStreamUrl("../evil/test.mp3"))
        assertNull(ccMixterStreamUrl("speck/test.ogg"))
        assertNull(ccMixterContentPath("https://ccmixter.org/content/speck/../evil.mp3"))

        assertTrue(!isSafePublicHttpsUrl("http://music.163.com/a.mp3"))
        assertTrue(!isSafePublicHttpsUrl("https://127.0.0.1/a.mp3"))
        assertTrue(!isSafePublicHttpsUrl("https://192.168.1.5/a.mp3"))
        assertTrue(!isSafePublicHttpsUrl("https://user@music.163.com/a.mp3"))
    }

    @Test fun latePlaybackCallbacksCannotChangeTheNewSelection() {
        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(send = { command, key, value -> commands.add(Triple(command, key, value)) })
        host.receive("file", "1", "A - First.wav")
        host.receive("file", "2", "Second.wav")
        val tracks = host.library.tracks
        assertEquals("A", tracks.first().artist)
        host.play(tracks.first())
        host.play(tracks.last())
        val key = commands.last().second
        host.receive("state", key, "playing")
        host.receive("state", commands.first().second, "ended")
        host.receive("pickerError", "", "")
        host.play(tracks.last())
        assertEquals(Triple("pause", key, "2"), commands.last())
        host.receive("state", key, "ended")
        host.receive("state", key, "playing")
        host.play(tracks.last())
        assertEquals("play", commands.last().first)
        assertTrue(commands.last().second != key)
    }

    @Test fun playSongResolvesStreamsCancelsStaleSwitchAndTogglesPlayback() {
        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
        )
        val songA = OnlineSong("123", "A", "Artist", MusicSource.Kuwo)
        val songB = OnlineSong("abc123", "B", "Artist", MusicSource.Audius)

        // Start resolving Kuwo (suspends waiting for fetch)
        host.playSong(songA)
        val fetchTicket = commands.first { it.first == "fetch" && "antiserver.kuwo.cn" in it.third }.second

        // Rapidly switch to Audius before Kuwo responds
        host.playSong(songB)
        val playB = commands.last { it.first == "playUrl" }
        val playBJson = Json.parseToJsonElement(playB.third).jsonObject
        assertEquals(
            "https://api.audius.co/v1/tracks/abc123/stream?app_name=Xianqi",
            playBJson["url"]?.jsonPrimitive?.content,
        )

        // Late Kuwo resolve response must NOT emit playUrl or override songB
        val countBeforeLate = commands.size
        host.receive("fetch", fetchTicket, """{"code":200,"url":"https://kw-bj.kuwo.cn/late.mp3"}""")
        assertEquals(countBeforeLate, commands.size)
        assertEquals(songB.key, host.selectedSong?.key)

        // Playing -> Pause -> Paused -> Resume
        host.receive("state", playB.second, "playing")
        assertEquals(NativeCatalog.Playback.Playing, host.playback)
        host.playSong(songB)
        assertEquals(Triple("pause", playB.second, songB.key), commands.last())
        host.receive("state", playB.second, "paused")
        host.playSong(songB)
        assertEquals(Triple("resume", playB.second, songB.key), commands.last())
    }

    @Test fun lyricCandidatesIncludeVipSongsAndNativeCatalogSyncsPosition() {
        val candidates = parseNeteaseLyricCandidates(
            """{"result":{"songs":[
                {"id":36990266,"name":"Faded","fee":1,"artists":[{"name":"Alan Walker"}],"alias":["Faded VIP"]}
            ]}}""",
        )
        assertEquals(1, candidates.size)
        assertEquals("36990266", candidates.single().id)
        assertEquals("Faded VIP", candidates.single().alias)

        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
        )
        val cloudSong = OnlineSong("36990266", "Faded", "Alan Walker", MusicSource.Cloud)
        host.playSong(cloudSong)
        val outerFetchTicket = commands.first { it.first == "fetch" && "outer/url" in it.third }.second
        val lyricTicket = commands.first { it.first == "fetch" && "api/song/lyric" in it.third }.second
        host.receive("fetch", outerFetchTicket, "https://m701.music.126.net/faded.mp3")
        val playbackTicket = commands.last { it.first == "playUrl" }.second
        host.receive(
            "fetch",
            lyricTicket,
            """{"lrc":{"lyric":"[00:01.00] First line\n[00:05.00] Second line\n[00:10.00] Third line"}}""",
        )
        assertTrue(host.lyrics.isSynced)
        host.receive("position", playbackTicket, "6000")
        assertEquals("Second line", host.currentLyricLine)

        // Switching songs resets lyrics and discards late position callbacks
        val nextSong = OnlineSong("abc123", "Other", "Artist", MusicSource.Audius)
        host.playSong(nextSong)
        assertEquals("", host.currentLyricLine)
        host.receive("position", playbackTicket, "9000")
        assertEquals(0L, host.positionMs)
    }

    @Test fun progressiveSearchCachesResultsCancelsStaleFetchesAndPrefetchesNextSong() {
        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            workDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
            prefetchDelayMs = 0L,
        )

        host.searchOnline("piano")
        val firstBatch = commands.filter { it.first == "fetch" }
        assertTrue(firstBatch.isNotEmpty())
        val cloudSearch = firstBatch.first { "music.163.com" in it.third }
        val kuwoSearch = firstBatch.first { "search.kuwo.cn" in it.third }
        val biliSpi = firstBatch.first { "finger/spi" in it.third }
        val audiusSearch = firstBatch.first { "api.audius.co" in it.third }
        val saavnSearch = firstBatch.first { "jiosaavn.com" in it.third }
        val ccSearch = firstBatch.firstOrNull { "ccmixter.org" in it.third }
            ?: error("Missing ccmixter fetch in: ${firstBatch.map { it.third }}")

        // Fast Cloud & Kuwo return first -> progressive UI already shows songs while searchBusy stays true!
        host.receive(
            "fetch",
            cloudSearch.second,
            """{"result":{"songs":[{"id":101,"name":"Piano A","fee":0,"artists":[{"name":"One"}]}]}}""",
        )
        assertTrue(host.online.searchBusy)
        assertEquals(listOf("Cloud:101"), host.online.searchSongs.map { it.key })

        host.receive(
            "fetch",
            kuwoSearch.second,
            """{"abslist":[{"MUSICRID":"MUSIC_202","SONGNAME":"Piano B","ARTIST":"Two","payInfo":{"paytype":0}}]}""",
        )
        assertTrue(host.online.searchBusy)
        assertEquals(2, host.online.searchSongs.size)

        // Complete Bilibili SPI -> triggers Bilibili search request, then complete remaining providers.
        host.receive("fetch", biliSpi.second, """{"data":{"b_3":"TESTBUVID"}}""")
        val biliSearch = commands.last { it.first == "fetch" && "web-interface/search/type" in it.third }
        host.receive("fetch", biliSearch.second, """{"data":{"result":[]}}""")
        host.receive("fetch", audiusSearch.second, """{"data":[]}""")
        host.receive("fetch", saavnSearch.second, """{"results":[]}""")
        host.receive("fetch", ccSearch.second, """[]""")
        assertTrue(!host.online.searchBusy)
        assertEquals("", host.online.searchMessage)

        // Repeating the same query hits searchCache with ZERO new fetch commands!
        val fetchCountBeforeCacheHit = commands.count { it.first == "fetch" }
        host.searchOnline("piano")
        assertEquals(fetchCountBeforeCacheHit, commands.count { it.first == "fetch" })
        assertEquals(2, host.online.searchSongs.size)

        // Play first song (Cloud:101) -> after resolve completes, silently prefetches Kuwo:202!
        val songA = host.online.searchSongs.first { it.key == "Cloud:101" }
        val songB = host.online.searchSongs.first { it.key == "Kuwo:202" }
        host.playSong(songA)
        val cloudResolve = commands.last { it.first == "fetch" && "outer/url" in it.third }
        host.receive("fetch", cloudResolve.second, "https://m701.music.126.net/a.mp3")

        val prefetchKuwo = commands.last { it.first == "fetch" && "antiserver.kuwo.cn" in it.third }
        host.receive("fetch", prefetchKuwo.second, """{"code":200,"url":"https://kw-bj.kuwo.cn/b.mp3"}""")

        // Playing Kuwo:202 hits warmed streamCache with ZERO new Kuwo resolve fetch!
        val kuwoResolveCountBefore = commands.count { it.first == "fetch" && "antiserver.kuwo.cn" in it.third }
        host.playSong(songB)
        assertEquals(
            kuwoResolveCountBefore,
            commands.count { it.first == "fetch" && "antiserver.kuwo.cn" in it.third },
        )
        val playB = commands.last { it.first == "playUrl" }
        assertTrue("kw-bj.kuwo.cn/b.mp3" in playB.third)

        // Playback failure invalidates streamCache so retrying resolves fresh!
        host.receive("state", playB.second, "failed")
        host.playSong(songB)
        assertEquals(
            kuwoResolveCountBefore + 1,
            commands.count { it.first == "fetch" && "antiserver.kuwo.cn" in it.third },
        )
    }

    @Test fun supersedingSearchEmitsCancelFetchForPreviousInFlightRequests() {
        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            workDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
        )
        host.searchOnline("alpha")
        val oldTickets = commands.filter { it.first == "fetch" }.map { it.second }.toSet()
        assertTrue(oldTickets.isNotEmpty())

        host.updateOnlineQuery("beta")
        val cancelledTickets = commands.filter { it.first == "cancelFetch" }.map { it.second }.toSet()
        assertTrue(cancelledTickets.containsAll(oldTickets))
    }

    @Test fun playSongRacesLyricsCandidatesAndPrefetchesNextSongCoverAndLyrics() {
        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            workDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
            prefetchDelayMs = 0L,
        )
        val songA = OnlineSong(
            "BV1xx411c7mD", "【Hi-Res】《晴天》- 周杰伦", "UP主", MusicSource.Bilibili,
            artwork = "https://i0.hdslb.com/bfs/archive/a.jpg",
        )
        val songB = OnlineSong(
            "202", "Faded", "Alan Walker", MusicSource.Cloud,
            artwork = "https://p1.music.126.net/b/cover.jpg",
        )
        host.searchOnline("demo")
        val batch = commands.filter { it.first == "fetch" }
        val biliSpi = batch.first { "finger/spi" in it.third }
        val cloudSearch = batch.first { "music.163.com" in it.third }
        val kuwoSearch = batch.first { "search.kuwo.cn" in it.third }
        val audiusSearch = batch.first { "api.audius.co" in it.third }
        val saavnSearch = batch.first { "jiosaavn.com" in it.third }
        val ccSearch = batch.first { "ccmixter.org" in it.third }

        host.receive("fetch", biliSpi.second, """{"data":{"b_3":"TESTBUVID"}}""")
        val biliSearch = commands.last { it.first == "fetch" && "web-interface/search/type" in it.third }
        host.receive(
            "fetch",
            biliSearch.second,
            """{"data":{"result":[{"bvid":"${songA.id}","title":"${songA.title}","author":"UP主","duration":"04:29","pic":"${songA.artwork}"}]}}""",
        )
        host.receive(
            "fetch",
            cloudSearch.second,
            """{"result":{"songs":[{"id":202,"name":"Faded","fee":0,"artists":[{"name":"Alan Walker"}],"album":{"picUrl":"${songB.artwork}"}}]}}""",
        )
        host.receive("fetch", kuwoSearch.second, """{"abslist":[]}""")
        host.receive("fetch", audiusSearch.second, """{"data":[]}""")
        host.receive("fetch", saavnSearch.second, """{"results":[]}""")
        host.receive("fetch", ccSearch.second, """[]""")

        val loadedA = host.online.searchSongs.firstOrNull { it.source == MusicSource.Bilibili }
            ?: error("Missing Bilibili song in ${host.online.searchSongs}")
        host.playSong(loadedA)

        // Cover uses mode=base64 with Bilibili webp resize and Referer
        val coverA = commands.firstOrNull { it.first == "fetch" && "base64" in it.third && "hdslb.com" in it.third }
            ?: error("Missing coverA fetch in ${commands.filter { it.first == "fetch" }.map { it.third }}")
        assertTrue("@600w_600h_1c.webp" in coverA.third)
        assertTrue("www.bilibili.com" in coverA.third)

        // Lyrics search returns 2 candidates -> both candidate lyric fetches are issued in PARALLEL!
        val lyricSearch = commands.firstOrNull {
            it.first == "fetch" && "music.163.com/api/search/get" in it.third && "%E6%99%B4%E5%A4%A9" in it.third
        } ?: error("Missing lyricSearch in ${commands.filter { it.first == "fetch" }.map { it.third }}")
        host.receive(
            "fetch",
            lyricSearch.second,
            """{"result":{"songs":[
                {"id":1001,"name":"晴天","artists":[{"name":"周杰伦"}]},
                {"id":1002,"name":"晴天","artists":[{"name":"周杰伦"}]}
            ]}}""",
        )
        val candFetches = commands.filter { it.first == "fetch" && "api/song/lyric" in it.third }
        assertEquals(2, candFetches.size)

        // Candidate #2 wins with synced lyrics -> candidate #1 is cancelled immediately!
        val winner = candFetches.first { "id=1002" in it.third }
        val loser = candFetches.first { "id=1001" in it.third }
        host.receive(
            "fetch",
            winner.second,
            """{"lrc":{"lyric":"[00:01.00] L1\n[00:05.00] L2\n[00:10.00] L3"}}""",
        )
        assertTrue(host.lyrics.isSynced)
        assertTrue(commands.any { it.first == "cancelFetch" && it.second == loser.second })

        // Playing songB (first in merged order) prefetches loadedA (second) stream + lyrics + cover!
        val loadedB = host.online.searchSongs.first { it.source == MusicSource.Cloud }
        host.playSong(loadedB)
        val cloudResolve = commands.firstOrNull { it.first == "fetch" && "outer/url" in it.third && "id=202" in it.third }
            ?: error("Missing cloudResolve")
        host.receive("fetch", cloudResolve.second, "https://m701.music.126.net/202.mp3")

        val prefetchedCover = commands.any { it.first == "fetch" && "base64" in it.third && "hdslb.com" in it.third }
        val prefetchedBiliStream = commands.any { it.first == "fetch" && "x/player/pagelist" in it.third }
        assertTrue(prefetchedCover, "Expected Bilibili cover prefetch")
        assertTrue(prefetchedBiliStream, "Expected Bilibili stream prefetch")
        // Verify songB lyric fetch was issued as well
        assertTrue(commands.any { it.first == "fetch" && "api/song/lyric" in it.third && "id=202" in it.third })
    }

    @Test fun audiusDecentralizedCoverHostsAreAllowedWhileArbitraryHostsAreBlocked() {
        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            workDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
        )
        val cid = "baeaaaiqseblz6zzy5zyvctdpgno7sw43ucqglrpo2mymwkdvrmjhldbnja5ge"
        val indexedSong = OnlineSong(
            "a1", "Indexed", "Artist", MusicSource.Audius,
            artwork = "https://cn0.mainnet.audiusindex.org/content/$cid/480x480.jpg",
        )
        val dynamicNodeSong = OnlineSong(
            "a2", "Dynamic", "Artist", MusicSource.Audius,
            artwork = "https://node99.new-validator.example/content/$cid/480x480.jpg",
        )
        val evilSong = OnlineSong(
            "a3", "Evil", "Artist", MusicSource.Audius,
            artwork = "https://evil.example.com/art.jpg",
        )

        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { host.thumbnail(indexedSong) }
        val fetch1 = commands.lastOrNull { it.first == "fetch" }
            ?: error("Expected fetch for audiusindex.org artwork")
        assertTrue("mode\":\"base64\"" in fetch1.third)
        assertTrue("cn0.mainnet.audiusindex.org/content/$cid/150x150.jpg" in fetch1.third)
        host.receive("fetch", fetch1.second, "")

        scope.launch { host.thumbnail(dynamicNodeSong) }
        val fetch2 = commands.lastOrNull { it.first == "fetch" && it.second != fetch1.second }
            ?: error("Expected fetch for decentralized Audius content path")
        assertTrue("mode\":\"base64\"" in fetch2.third)
        assertTrue("node99.new-validator.example/content/$cid/150x150.jpg" in fetch2.third)
        host.receive("fetch", fetch2.second, "")

        val countBeforeEvil = commands.count { it.first == "fetch" }
        var evilResult: androidx.compose.ui.graphics.ImageBitmap? = null
        scope.launch { evilResult = host.thumbnail(evilSong) }
        assertNull(evilResult)
        assertEquals(countBeforeEvil, commands.count { it.first == "fetch" })
    }

    @Test fun audiusDirectoryParsesMirrorsAndThumbnailFailsOverToMirror() {
        val cid = "baeaaaiqseblz6zzy5zyvctdpgno7sw43ucqglrpo2mymwkdvrmjhldbnja5ge"
        val rows = directoryRows(
            MusicSource.Audius,
            """{"data":[{
                "id":"aud1",
                "title":"Mirror Song",
                "is_streamable":true,
                "user":{"name":"DJ"},
                "artwork":{
                    "480x480":"https://v.monophonic.digital/content/$cid/480x480.jpg",
                    "mirrors":[
                        "https://val008.open-audio-validator.com",
                        "https://cn0.mainnet.audiusindex.org"
                    ]
                }
            }]}""",
        )
        assertEquals(1, rows.size)
        val song = rows.single()
        assertEquals(
            listOf("https://val008.open-audio-validator.com", "https://cn0.mainnet.audiusindex.org"),
            song.artworkMirrors,
        )

        val commands = mutableListOf<Triple<String, String, String>>()
        val host = NativeCatalog(
            send = { command, key, value -> commands.add(Triple(command, key, value)) },
            mainDispatcher = Dispatchers.Unconfined,
            workDispatcher = Dispatchers.Unconfined,
            gate = ConcurrencyGate(limit = 12, reservedForForeground = 4),
        )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { host.thumbnail(song) }
        val primaryFetch = commands.last { it.first == "fetch" }
        assertTrue("v.monophonic.digital/content/$cid/150x150.jpg" in primaryFetch.third)

        // Primary fails (empty response) -> automatically fails over to mirror #1!
        host.receive("fetch", primaryFetch.second, "")
        val mirrorFetch = commands.last { it.first == "fetch" && it.second != primaryFetch.second }
        assertTrue("val008.open-audio-validator.com/content/$cid/150x150.jpg" in mirrorFetch.third)
        host.receive("fetch", mirrorFetch.second, "")
    }
}
