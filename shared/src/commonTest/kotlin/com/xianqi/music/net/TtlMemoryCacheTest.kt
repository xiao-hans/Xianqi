package com.xianqi.music.net

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TtlMemoryCacheTest {
    @Test
    fun respectsTtlLruEvictionAndInvalidate() = runBlocking {
        var now = 0L
        val cache = TtlMemoryCache<String, String>(
            maxEntries = 2,
            ttlMs = 100L,
            nowMs = { now },
            loaderDispatcher = Dispatchers.Unconfined,
        )
        cache.put("a", "1")
        now = 20L
        cache.put("b", "2")
        // Touch "a" so "b" becomes least recently used.
        assertEquals("1", cache.getIfFresh("a"))
        cache.put("c", "3")
        assertNull(cache.getIfFresh("b"))
        assertEquals("1", cache.getIfFresh("a"))
        assertEquals("3", cache.getIfFresh("c"))

        // Advance past TTL for "a" (saved at 0) while "c" (saved at 20) stays fresh.
        now = 110L
        assertNull(cache.getIfFresh("a"))
        assertEquals("3", cache.getIfFresh("c"))

        cache.invalidate("c")
        assertNull(cache.getIfFresh("c"))
    }

    @Test
    fun deduplicatesConcurrentLoadsAndPreservesFlightWhileOneWaiterRemains() = runBlocking {
        val gate = CompletableDeferred<String>()
        var calls = 0
        val cache = TtlMemoryCache<String, String>(
            maxEntries = 4,
            ttlMs = 1_000L,
            loaderDispatcher = Dispatchers.Default,
        )
        val started = CompletableDeferred<Unit>()
        val w1 = async {
            cache.getOrLoad("k") {
                calls++
                started.complete(Unit)
                gate.await()
            }
        }
        started.await()
        val w2 = async {
            cache.getOrLoad("k") {
                calls++
                "duplicate"
            }
        }
        yield()
        w1.cancel()
        gate.complete("ok")
        assertEquals("ok", w2.await())
        assertEquals(1, calls)
        assertEquals("ok", cache.getIfFresh("k"))
    }

    @Test
    fun cancelsUnderlyingLoaderWhenAllWaitersCancel() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val never = CompletableDeferred<String>()
        val cache = TtlMemoryCache<String, String>(
            maxEntries = 4,
            ttlMs = 1_000L,
            loaderDispatcher = Dispatchers.Default,
        )
        val w1 = async {
            cache.getOrLoad("k") {
                started.complete(Unit)
                try {
                    never.await()
                } finally {
                    cancelled.complete(Unit)
                }
            }
        }
        started.await()
        w1.cancel()
        cancelled.await()
        assertTrue(cancelled.isCompleted)
        assertNull(cache.getIfFresh("k"))
    }
}
