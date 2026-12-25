package com.xianqi.music.search

import com.xianqi.music.library.Library
import com.xianqi.music.library.Track
import com.xianqi.music.net.ConcurrencyGate
import com.xianqi.music.net.SourceHealthRegistry
import com.xianqi.music.net.SourceHealthRules
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class SearchServiceTest {
    private val library = Library(listOf(
        Track(1, "测试", "甲", "one.mp3"),
        Track(2, "测试", "乙", "two.mp3"),
    ))

    @Test fun unavailableProviderDoesNotHideOtherResults() = runBlocking {
        val service = SearchService { source, title ->
            when (source) {
                MusicSource.Cloud -> error("offline")
                MusicSource.Kuwo -> listOf(OnlineSong("7", title, "甲", source))
                MusicSource.Audius -> listOf(OnlineSong("7", title, "丙", source))
                MusicSource.Bilibili, MusicSource.JioSaavn, MusicSource.CcMixter -> emptyList()
                else -> error("unexpected provider")
            }
        }
        val result = service.query("测试", library, setOf(2L), null)
        assertEquals(listOf("Library:1", "Audius:7"), result.songs.map { it.key })
        assertEquals("部分结果暂时无法加载", result.message)
    }

    @Test fun importedDocumentsRemainSearchableOffline() = runBlocking {
        val result = SearchService { _, _ -> error("offline") }.query("one.mp3", library, emptySet(), null)
        assertEquals(1L, result.songs.single().libraryId)
        assertTrue(result.message.contains("在线搜索暂时不可用"))
    }

    @Test fun configuredExtensionJoinsTheSameList() = runBlocking {
        val service = SearchService { source, title ->
            listOf(OnlineSong("1", title, source.name, source))
        }
        val result = service.query("测试", Library(), emptySet(), MusicSource.QQ)
        assertEquals(
            listOf("Cloud:1", "Kuwo:1", "Bilibili:1", "Audius:1", "JioSaavn:1", "CcMixter:1", "QQ:1"),
            result.songs.map { it.key },
        )
        assertEquals("", result.message)
    }

    @Test fun ranksExactTitleBeforeContainsAndAliasMatches() {
        val ranked = mergeSearchResults(
            listOf(
                listOf(
                    OnlineSong("fuzzy", "Random Song", "Someone", MusicSource.Cloud),
                    OnlineSong("alias", "过渡期", "Top Barry", MusicSource.Cloud, alias = "Piano"),
                    OnlineSong("contains", "My Piano", "Artist", MusicSource.Kuwo),
                    OnlineSong("starts", "Piano (Theme)", "Composer", MusicSource.JioSaavn),
                    OnlineSong("exact", "Piano", "Pianist", MusicSource.Audius),
                ),
            ),
            query = "piano",
        )
        assertEquals(
            listOf("exact", "starts", "contains", "alias", "fuzzy"),
            ranked.map { it.id },
        )

        val multiTerm = mergeSearchResults(
            listOf(
                listOf(
                    OnlineSong("aliasOnly", "另一首歌", "其他", MusicSource.Cloud, alias = "晴天 周杰伦"),
                    OnlineSong("titleOnly", "晴天", "翻唱者", MusicSource.Kuwo),
                    OnlineSong("exactPair", "晴天", "周杰伦", MusicSource.Bilibili),
                ),
            ),
            query = "晴天 周杰伦",
        )
        assertEquals(listOf("exactPair", "aliasOnly", "titleOnly"), multiTerm.map { it.id })
    }

    @Test fun progressiveSearchEmitsFastResultsBeforeSlowProviderCompletes() = runBlocking {
        val slowGate = CompletableDeferred<Unit>()
        val firstBatchSeen = CompletableDeferred<Unit>()
        val emissions = mutableListOf<SearchService.Progress>()
        val health = SourceHealthRegistry()

        val service = SearchService { source, query ->
            when (source) {
                MusicSource.Cloud -> listOf(OnlineSong("1", "Piano", "Fast", source))
                MusicSource.Kuwo -> {
                    slowGate.await()
                    listOf(OnlineSong("2", "Piano", "Slow", source))
                }
                MusicSource.Bilibili -> error("boom")
                else -> emptyList()
            }
        }

        val job = launch {
            service.queryProgressive(
                query = "piano",
                library = Library(),
                missing = emptySet(),
                extension = null,
                health = health,
                perProviderTimeoutMs = 5_000L,
            ) { progress ->
                emissions.add(progress)
                if (!progress.isComplete && progress.songs.any { it.id == "1" }) {
                    firstBatchSeen.complete(Unit)
                }
            }
        }

        // Fast provider emits before slow provider is released.
        firstBatchSeen.await()
        assertTrue(emissions.any { !it.isComplete && it.songs.map(OnlineSong::id) == listOf("1") })
        slowGate.complete(Unit)
        job.join()

        val final = emissions.last()
        assertTrue(final.isComplete)
        assertEquals(listOf("1", "2"), final.songs.map { it.id })
        assertEquals("部分结果暂时无法加载", final.message)
        assertEquals(1, health.healthOf(MusicSource.Cloud)?.score)
        assertEquals(-1, health.healthOf(MusicSource.Bilibili)?.score)
        assertEquals(0, health.healthOf(MusicSource.Audius)?.score)
        assertEquals(SourceHealthRules.Outcome.SuccessNoData, health.healthOf(MusicSource.Audius)?.lastOutcome)
    }

    @Test fun gateCancelledProviderDoesNotPenalizeHealth() = runBlocking {
        val gate = ConcurrencyGate(limit = 1, reservedForForeground = 0)
        val health = SourceHealthRegistry()
        val hold = CompletableDeferred<Unit>()
        val holderStarted = CompletableDeferred<Unit>()

        val holder = launch {
            gate.run {
                holderStarted.complete(Unit)
                hold.await()
            }
        }
        holderStarted.await()

        val service = SearchService { source, _ ->
            listOf(OnlineSong("1", "Piano", source.name, source))
        }
        val queryJob = launch {
            service.queryProgressive(
                query = "piano",
                library = Library(),
                missing = emptySet(),
                extension = null,
                health = health,
                gate = gate,
                requestGroup = "drop-me",
            ) {}
        }
        val deadline = kotlin.time.TimeSource.Monotonic.markNow() + kotlin.time.Duration.parse("2s")
        while (gate.pendingCount() < SearchService.builtInProviders.size && deadline.hasNotPassedNow()) {
            kotlinx.coroutines.delay(5)
        }
        assertEquals(SearchService.builtInProviders.size, gate.pendingCount())
        assertEquals(SearchService.builtInProviders.size, gate.cancelQueued("drop-me"))
        queryJob.join()
        hold.complete(Unit)
        holder.join()

        for (source in SearchService.builtInProviders) {
            assertNull(health.healthOf(source), "Gate-cancelled provider $source must not record health failure")
        }
    }
}
