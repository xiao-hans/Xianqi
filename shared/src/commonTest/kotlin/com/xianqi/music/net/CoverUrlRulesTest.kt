package com.xianqi.music.net

import com.xianqi.music.search.MusicSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverUrlRulesTest {
    @Test fun cloudCoverReplacesExistingParamAndUpgradesScheme() {
        val thumb = CoverUrlRules.resolveCoverRequest(
            MusicSource.Cloud,
            "http://p1.music.126.net/abc/123.jpg?param=800y800",
            thumbnail = true,
        )
        assertNotNull(thumb)
        assertEquals("https://p1.music.126.net/abc/123.jpg?param=144y144", thumb.url)
        assertEquals("", thumb.referer)

        val full = CoverUrlRules.resolveCoverRequest(
            MusicSource.Cloud,
            "https://p1.music.126.net/abc/123.jpg",
            thumbnail = false,
        )
        assertEquals("https://p1.music.126.net/abc/123.jpg?param=600y600", full?.url)
    }

    @Test fun bilibiliCoverAddsWebpSuffixAndReferer() {
        val req = CoverUrlRules.resolveCoverRequest(
            MusicSource.Bilibili,
            "//i0.hdslb.com/bfs/archive/demo.jpg",
            thumbnail = true,
        )
        assertNotNull(req)
        assertEquals("https://i0.hdslb.com/bfs/archive/demo.jpg@180w_180h_1c.webp", req.url)
        assertEquals(CoverUrlRules.BILIBILI_REFERER, req.referer)
    }

    @Test fun kuwoJioSaavnAndAudiusResizeCorrectly() {
        assertEquals(
            "https://img1.kuwo.cn/star/albumcover/500/1/2.jpg",
            CoverUrlRules.resolveCoverRequest(
                MusicSource.Kuwo,
                "http://img1.kwcdn.kuwo.cn/star/albumcover/120/1/2.jpg",
                thumbnail = false,
            )?.url,
        )
        assertEquals(
            "https://c.saavncdn.com/123/art-500x500.jpg",
            CoverUrlRules.resolveCoverRequest(
                MusicSource.JioSaavn,
                "http://c.saavncdn.com/123/art-150x150.jpg",
                thumbnail = false,
            )?.url,
        )
        assertEquals(
            "https://creatornode.audius.co/content/150x150.jpg",
            CoverUrlRules.resolveCoverRequest(
                MusicSource.Audius,
                "https://creatornode.audius.co/content/480x480.jpg",
                thumbnail = true,
            )?.url,
        )
    }

    @Test fun privateOrInvalidUrlsAreRejectedAndAllowedHostsScoped() {
        assertNull(CoverUrlRules.resolveCoverRequest(MusicSource.Cloud, "http://127.0.0.1/a.jpg", true))
        assertNull(CoverUrlRules.resolveCoverRequest(MusicSource.Bilibili, "https://192.168.1.5/a.jpg", false))
        assertNull(CoverUrlRules.resolveCoverRequest(MusicSource.CcMixter, "https://ccmixter.org/a.jpg", true))

        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("p1.music.126.net"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("img1.kuwo.cn"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("i2.hdslb.com"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("c.saavncdn.com"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("creatornode.audius.co"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("cn0.mainnet.audiusindex.org"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("val008.open-audio-validator.com"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("audius-content-2.figment.io"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("v.monophonic.digital"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverHost("audius-nodes.com"))
        assertFalse(CoverUrlRules.isAllowedNativeCoverHost("evil.example.com"))

        val cid = "baeaaaiqseblz6zzy5zyvctdpgno7sw43ucqglrpo2mymwkdvrmjhldbnja5ge"
        assertTrue(CoverUrlRules.isAllowedNativeCoverUrl("https://node99.new-validator.example/content/$cid/150x150.jpg"))
        assertTrue(CoverUrlRules.isAllowedNativeCoverUrl("https://node99.new-validator.example/content/$cid/480x480.jpg"))
        assertFalse(CoverUrlRules.isAllowedNativeCoverUrl("https://evil.example.com/a.jpg"))
        assertFalse(CoverUrlRules.isAllowedNativeCoverUrl("https://node99.new-validator.example/content/$cid/150x150.jpg?x=1"))
        assertFalse(CoverUrlRules.isAllowedNativeCoverUrl("https://node99.new-validator.example/content/../150x150.jpg"))
        assertFalse(CoverUrlRules.isAllowedNativeCoverUrl("https://127.0.0.1/content/$cid/150x150.jpg"))
    }

    @Test fun audiusCandidatesIncludeDistinctSafeMirrorsAndDropUnsafeOnes() {
        val cid = "baeaaaiqseblz6zzy5zyvctdpgno7sw43ucqglrpo2mymwkdvrmjhldbnja5ge"
        val primary = "https://audius-content-6.figment.io/content/$cid/480x480.jpg"
        val mirrors = listOf(
            "https://audius-content-6.figment.io",
            "https://val008.open-audio-validator.com",
            "http://127.0.0.1",
            "https://cn0.mainnet.audiusindex.org/",
            "https://192.168.1.1",
        )
        val candidates = CoverUrlRules.resolveCoverCandidates(
            MusicSource.Audius,
            primary,
            thumbnail = true,
            mirrors = mirrors,
        )
        assertEquals(
            listOf(
                "https://audius-content-6.figment.io/content/$cid/150x150.jpg",
                "https://val008.open-audio-validator.com/content/$cid/150x150.jpg",
            ),
            candidates.map { it.url },
        )
        val candidates3 = CoverUrlRules.resolveCoverCandidates(
            MusicSource.Audius,
            primary,
            thumbnail = true,
            mirrors = listOf(
                "https://audius-content-6.figment.io",
                "https://val008.open-audio-validator.com",
                "https://cn0.mainnet.audiusindex.org/",
                "http://127.0.0.1",
            ),
        )
        assertEquals(3, candidates3.size)
        assertEquals(
            "https://cn0.mainnet.audiusindex.org/content/$cid/150x150.jpg",
            candidates3[2].url,
        )
    }
}
