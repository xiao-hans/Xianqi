package com.xianqi.music.net

import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Pure Kotlin LRU + TTL in-memory cache with refcounted in-flight deduplication.
 *
 * Cancelling one waiter leaves shared work alive for remaining waiters; cancelling
 * all waiters cancels the underlying loader job immediately.
 */
class TtlMemoryCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val ttlMs: Long,
    private val nowMs: () -> Long = defaultMonotonicMs,
    loaderDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private data class Entry<V>(val value: V, val savedAtMs: Long)

    private class Flight<V>(
        val deferred: CompletableDeferred<V>,
        var waiters: Int,
        var job: Job? = null,
    )

    private val mutex = Mutex()
    private val entries = LinkedHashMap<K, Entry<V>>()
    private val inFlight = mutableMapOf<K, Flight<V>>()
    private val scope = CoroutineScope(SupervisorJob() + loaderDispatcher)

    suspend fun getIfFresh(key: K): V? = mutex.withLock {
        val entry = entries[key] ?: return@withLock null
        if (nowMs() - entry.savedAtMs > ttlMs) {
            entries.remove(key)
            return@withLock null
        }
        // Promote entry to most-recently-used tail.
        entries.remove(key)
        entries[key] = entry
        entry.value
    }

    suspend fun put(key: K, value: V) {
        if (maxEntries <= 0) return
        mutex.withLock {
            entries.remove(key)
            entries[key] = Entry(value, nowMs())
            while (entries.size > maxEntries) {
                val oldestKey = entries.entries.first().key
                entries.remove(oldestKey)
            }
        }
    }

    suspend fun invalidate(key: K) {
        mutex.withLock {
            entries.remove(key)
        }
    }

    suspend fun clear() {
        mutex.withLock {
            entries.clear()
        }
    }

    suspend fun getOrLoad(
        key: K,
        shouldCache: (V) -> Boolean = { true },
        loader: suspend () -> V,
    ): V {
        val (cached, flight, isOwner) = mutex.withLock {
            val entry = entries[key]
            if (entry != null) {
                if (nowMs() - entry.savedAtMs <= ttlMs) {
                    entries.remove(key)
                    entries[key] = entry
                    return@withLock Triple(entry.value, null, false)
                }
                entries.remove(key)
            }
            val existing = inFlight[key]
            if (existing != null) {
                existing.waiters++
                Triple(null, existing, false)
            } else {
                val created = Flight<V>(CompletableDeferred(), waiters = 1)
                inFlight[key] = created
                Triple(null, created, true)
            }
        }
        if (cached != null) return cached
        val activeFlight = checkNotNull(flight)

        if (isOwner) {
            val job = scope.launch {
                try {
                    val value = loader()
                    withContext(NonCancellable) {
                        mutex.withLock {
                            if (inFlight[key] === activeFlight) {
                                inFlight.remove(key)
                            }
                            if (maxEntries > 0 && shouldCache(value)) {
                                entries.remove(key)
                                entries[key] = Entry(value, nowMs())
                                while (entries.size > maxEntries) {
                                    val oldestKey = entries.entries.first().key
                                    entries.remove(oldestKey)
                                }
                            }
                        }
                        activeFlight.deferred.complete(value)
                    }
                } catch (e: CancellationException) {
                    withContext(NonCancellable) {
                        mutex.withLock {
                            if (inFlight[key] === activeFlight) {
                                inFlight.remove(key)
                            }
                        }
                        activeFlight.deferred.completeExceptionally(e)
                    }
                    throw e
                } catch (t: Throwable) {
                    withContext(NonCancellable) {
                        mutex.withLock {
                            if (inFlight[key] === activeFlight) {
                                inFlight.remove(key)
                            }
                        }
                        activeFlight.deferred.completeExceptionally(t)
                    }
                }
            }
            var cancelImmediately = false
            withContext(NonCancellable) {
                mutex.withLock {
                    activeFlight.job = job
                    if (activeFlight.waiters <= 0) {
                        if (inFlight[key] === activeFlight) {
                            inFlight.remove(key)
                        }
                        cancelImmediately = true
                    }
                }
            }
            if (cancelImmediately) job.cancel()
        }

        try {
            return activeFlight.deferred.await()
        } catch (e: CancellationException) {
            var jobToCancel: Job? = null
            withContext(NonCancellable) {
                mutex.withLock {
                    activeFlight.waiters--
                    if (activeFlight.waiters <= 0) {
                        if (inFlight[key] === activeFlight) {
                            inFlight.remove(key)
                        }
                        jobToCancel = activeFlight.job
                    }
                }
            }
            jobToCancel?.cancel(e)
            throw e
        }
    }

    companion object {
        private val monotonicOrigin = TimeSource.Monotonic.markNow()
        private val defaultMonotonicMs: () -> Long = {
            monotonicOrigin.elapsedNow().inWholeMilliseconds
        }
    }
}
