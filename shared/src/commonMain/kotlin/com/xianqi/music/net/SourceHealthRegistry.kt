package com.xianqi.music.net

import com.xianqi.music.search.MusicSource
import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** In-memory 8-sample rolling health scoring rules for music sources. */
object SourceHealthRules {
    const val HEALTH_WINDOW = 8

    enum class Outcome {
        Ok,
        SuccessNoData,
        Failed,
    }

    enum class State {
        Active,
        Suspicious,
    }

    private const val SCORE_MIN = -8
    private const val SCORE_MAX = 8
    private const val SUSPICIOUS_THRESHOLD = -2

    data class Health(
        val key: String,
        val score: Int,
        val samples: Int,
        val lastOutcome: Outcome,
    )

    fun newHealth(key: String): Health = Health(key, 0, 0, Outcome.Ok)

    fun record(h: Health, outcome: Outcome): Health {
        val delta = when (outcome) {
            Outcome.Ok -> 1
            Outcome.Failed -> -1
            Outcome.SuccessNoData -> 0
        }
        val next = (h.score + delta).coerceIn(SCORE_MIN, SCORE_MAX)
        val n = h.samples + 1
        return Health(
            key = h.key,
            score = next,
            samples = if (n > HEALTH_WINDOW) HEALTH_WINDOW else n,
            lastOutcome = outcome,
        )
    }

    fun stateOf(h: Health): State =
        if (h.score <= SUSPICIOUS_THRESHOLD) State.Suspicious else State.Active

    /** Stable sort descending by health score without dropping any source. */
    fun <T> sortByHealth(
        items: List<T>,
        keyOf: (T) -> String,
        healthOf: (String) -> Health?,
    ): List<T> = items.withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<T>> { healthOf(keyOf(it.value))?.score ?: 0 }
                .thenBy { it.index },
        )
        .map { it.value }

    fun needFallbackAll(healths: List<Health>): Boolean =
        healths.isNotEmpty() && healths.all { stateOf(it) == State.Suspicious }
}

/** Thread-safe in-memory registry tracking source health across requests. */
class SourceHealthRegistry {
    private val mutex = Mutex()

    @Volatile
    private var snapshot: Map<String, SourceHealthRules.Health> = emptyMap()

    suspend fun record(source: MusicSource, outcome: SourceHealthRules.Outcome) {
        mutex.withLock {
            val current = snapshot[source.name] ?: SourceHealthRules.newHealth(source.name)
            val updated = SourceHealthRules.record(current, outcome)
            snapshot = snapshot + (source.name to updated)
        }
    }

    fun healthOf(source: MusicSource): SourceHealthRules.Health? = snapshot[source.name]

    fun sortSources(sources: List<MusicSource>): List<MusicSource> {
        val snap = snapshot
        if (snap.isEmpty()) return sources
        return SourceHealthRules.sortByHealth(
            items = sources,
            keyOf = { it.name },
            healthOf = { snap[it] },
        )
    }

    fun reset() {
        snapshot = emptyMap()
    }
}
