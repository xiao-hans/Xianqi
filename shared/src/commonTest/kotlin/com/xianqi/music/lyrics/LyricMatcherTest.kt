package com.xianqi.music.lyrics

import com.xianqi.music.search.MusicSource
import com.xianqi.music.search.OnlineSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LyricMatcherTest {
    @Test fun extractsCleanTitleAndArtistHintFromNoisyBilibiliTitles() {
        val q1 = LyricMatcher.extractLookupQuery(
            OnlineSong("BV1", "【Hi-Res无损音质】｜《晴天》- 周杰伦 -‘故事的小黄花’", "VV音乐局", MusicSource.Bilibili),
        )
        assertNotNull(q1)
        assertEquals("晴天", q1.title)
        assertEquals("周杰伦", q1.artistHint)
        assertFalse(q1.requireArtistMatch)

        val q2 = LyricMatcher.extractLookupQuery(
            OnlineSong("BV2", "【4K修复】周杰伦 - 晴天MV 2160P修复版", "音乐搬运", MusicSource.Bilibili),
        )
        assertNotNull(q2)
        assertEquals("晴天", q2.title)
        assertEquals("周杰伦", q2.artistHint)

        val q3 = LyricMatcher.extractLookupQuery(
            OnlineSong("BV3", "“回到最初的美好吧~”—《稻香》", "云端音乐铺", MusicSource.Bilibili),
        )
        assertNotNull(q3)
        assertEquals("稻香", q3.title)
        assertEquals("", q3.artistHint)

        val q4 = LyricMatcher.extractLookupQuery(
            OnlineSong("BV4", "【无损音乐】《海阔天空》—Beyond", "音乐馆", MusicSource.Bilibili),
        )
        assertNotNull(q4)
        assertEquals("海阔天空", q4.title)
        assertEquals("Beyond", q4.artistHint)
    }

    @Test fun guardsAgainstWrongArtistAndAllowsOriginalSingerTag() {
        val gurinder = LyricMatcher.extractLookupQuery(
            OnlineSong("1", "Faded", "Gurinder Gill", MusicSource.JioSaavn),
        )!!
        assertTrue(gurinder.requireArtistMatch)
        val candidates = listOf(
            LyricCandidate("36990266", "Faded", "Alan Walker"),
            LyricCandidate("999", "Unrelated", "Gurinder Gill"),
        )
        assertTrue(LyricMatcher.rankCandidates(gurinder, candidates).isEmpty())

        val jayQuery = LyricMatcher.extractLookupQuery(
            OnlineSong("2", "晴天 (KTV版伴奏)", "周杰伦", MusicSource.Kuwo),
        )!!
        val jayCandidates = listOf(
            LyricCandidate("2668397359", "晴天 (原唱 周杰伦)", "RyaVocal"),
            LyricCandidate("1945894789", "晴天 (钢琴版) [原唱: 周杰伦]", "纪钧瀚"),
        )
        val ranked = LyricMatcher.rankCandidates(jayQuery, jayCandidates)
        assertEquals(listOf("2668397359", "1945894789"), ranked.map { it.id })
    }

    @Test fun demotesInstrumentalVariantsAndValidatesSyncedLrc() {
        val query = LyricMatcher.extractLookupQuery(
            OnlineSong("BV3", "“回到最初的美好吧~”—《稻香》", "云端", MusicSource.Bilibili),
        )!!
        val candidates = listOf(
            LyricCandidate("1", "稻香 (钢琴版)", "A"),
            LyricCandidate("2", "稻香(治愈版)", "B"),
            LyricCandidate("3", "稻香", "音屿"),
        )
        assertEquals("3", LyricMatcher.rankCandidates(query, candidates).first().id)

        assertFalse(LyricMatcher.isUsableSyncedLyrics("[00:00.00] 纯音乐，请欣赏"))
        assertFalse(LyricMatcher.isUsableSyncedLyrics("只有纯文本\n没有时间戳"))
        assertTrue(
            LyricMatcher.isUsableSyncedLyrics(
                "[00:01.00] 第一句\n[00:05.00] 第二句\n[00:10.00] 第三句",
            ),
        )
    }

    @Test fun raceLyricCandidatesCancelsSlowLoserWhenSyncedWins() = runBlocking {
        val slowCancelled = CompletableDeferred<Boolean>()
        val synced = "[00:01.00] L1\n[00:05.00] L2\n[00:10.00] L3"
        val candidates = listOf(
            LyricCandidate("slow", "Song", "Artist"),
            LyricCandidate("fast", "Song", "Artist"),
        )
        val result = LyricMatcher.raceLyricCandidates(candidates, maxParallel = 2) { cand ->
            if (cand.id == "slow") {
                try {
                    CompletableDeferred<Unit>().await()
                    ""
                } catch (e: CancellationException) {
                    slowCancelled.complete(true)
                    throw e
                }
            } else {
                synced
            }
        }
        assertEquals(synced, result.text)
        assertFalse(result.hadFailure)
        assertTrue(slowCancelled.await())
    }

    @Test fun raceLyricCandidatesKeepsRankOrderForPlainFallbackAndTracksFailure() = runBlocking {
        val candidates = listOf(
            LyricCandidate("first", "Song", "Artist"),
            LyricCandidate("second", "Song", "Artist"),
        )
        val plain = LyricMatcher.raceLyricCandidates(candidates, maxParallel = 2) { cand ->
            if (cand.id == "first") "rank-1 plain" else "rank-2 plain"
        }
        assertEquals("rank-1 plain", plain.text)
        assertFalse(plain.hadFailure)

        val failed = LyricMatcher.raceLyricCandidates(candidates, maxParallel = 2) { cand ->
            if (cand.id == "first") null else ""
        }
        assertEquals("", failed.text)
        assertTrue(failed.hadFailure)
    }
}
