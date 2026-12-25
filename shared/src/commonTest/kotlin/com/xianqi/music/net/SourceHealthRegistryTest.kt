package com.xianqi.music.net

import com.xianqi.music.search.MusicSource
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SourceHealthRegistryTest {
    @Test
    fun windowClampsAtEightAndSuccessNoDataIsNeutral() {
        var h = SourceHealthRules.newHealth("Cloud")
        repeat(10) { h = SourceHealthRules.record(h, SourceHealthRules.Outcome.Ok) }
        assertEquals(8, h.score)
        assertEquals(SourceHealthRules.HEALTH_WINDOW, h.samples)
        assertEquals(SourceHealthRules.State.Active, SourceHealthRules.stateOf(h))

        h = SourceHealthRules.record(h, SourceHealthRules.Outcome.SuccessNoData)
        assertEquals(8, h.score)

        var neutral = SourceHealthRules.newHealth("Kuwo")
        neutral = SourceHealthRules.record(neutral, SourceHealthRules.Outcome.SuccessNoData)
        assertEquals(0, neutral.score)
        assertEquals(SourceHealthRules.State.Active, SourceHealthRules.stateOf(neutral))
    }

    @Test
    fun marksSuspiciousAtMinusTwoAndSortsWithoutDropping() = runBlocking {
        val registry = SourceHealthRegistry()
        registry.record(MusicSource.Kuwo, SourceHealthRules.Outcome.Failed)
        assertEquals(
            SourceHealthRules.State.Active,
            SourceHealthRules.stateOf(registry.healthOf(MusicSource.Kuwo)!!),
        )
        registry.record(MusicSource.Kuwo, SourceHealthRules.Outcome.Failed)
        assertEquals(
            SourceHealthRules.State.Suspicious,
            SourceHealthRules.stateOf(registry.healthOf(MusicSource.Kuwo)!!),
        )
        registry.record(MusicSource.Audius, SourceHealthRules.Outcome.Ok)

        val input = listOf(MusicSource.Kuwo, MusicSource.Cloud, MusicSource.Audius)
        val sorted = registry.sortSources(input)
        assertEquals(listOf(MusicSource.Audius, MusicSource.Cloud, MusicSource.Kuwo), sorted)
        assertTrue(
            SourceHealthRules.needFallbackAll(
                listOf(
                    SourceHealthRules.Health("A", -2, 2, SourceHealthRules.Outcome.Failed),
                    SourceHealthRules.Health("B", -5, 5, SourceHealthRules.Outcome.Failed),
                ),
            ),
        )
    }
}
