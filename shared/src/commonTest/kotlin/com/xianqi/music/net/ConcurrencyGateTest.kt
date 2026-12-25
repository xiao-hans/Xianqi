package com.xianqi.music.net

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConcurrencyGateTest {
    @Test
    fun reservesForegroundSlotsWhenBackgroundIsSaturated() = runBlocking {
        val gate = ConcurrencyGate(limit = 3, reservedForForeground = 1)
        assertEquals(2, gate.getBackgroundLimit())

        val hold = CompletableDeferred<Unit>()
        val bg1Started = CompletableDeferred<Unit>()
        val bg2Started = CompletableDeferred<Unit>()
        val bg3Started = CompletableDeferred<Unit>()
        val fgStarted = CompletableDeferred<Unit>()

        val bg1 = launch {
            gate.run(background = true, group = "bg") {
                bg1Started.complete(Unit)
                hold.await()
            }
        }
        val bg2 = launch {
            gate.run(background = true, group = "bg") {
                bg2Started.complete(Unit)
                hold.await()
            }
        }
        bg1Started.await()
        bg2Started.await()

        val bg3 = launch {
            gate.run(background = true, group = "bg") {
                bg3Started.complete(Unit)
            }
        }
        yield()
        assertEquals(2, gate.activeBackgroundCount())
        assertEquals(1, gate.pendingCount())
        assertTrue(!bg3Started.isCompleted)

        // Foreground acquires the reserved slot immediately.
        val fg = launch {
            gate.run(background = false, group = "fg") {
                fgStarted.complete(Unit)
            }
        }
        fgStarted.await()
        fg.join()

        hold.complete(Unit)
        listOf(bg1, bg2, bg3).forEach { it.join() }
        assertTrue(bg3Started.isCompleted)
        assertEquals(0, gate.activeCount())
        assertEquals(0, gate.pendingCount())
    }

    @Test
    fun wakesForegroundWaitersBeforeBackgroundWaiters() = runBlocking {
        val gate = ConcurrencyGate(limit = 1, reservedForForeground = 0)
        val hold = CompletableDeferred<Unit>()
        val holderStarted = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()

        val holder = launch {
            gate.run(background = false) {
                holderStarted.complete(Unit)
                hold.await()
            }
        }
        holderStarted.await()

        val bg = launch { gate.run(background = true) { order.add("bg") } }
        yield()
        val fg = launch { gate.run(background = false) { order.add("fg") } }
        yield()

        hold.complete(Unit)
        listOf(holder, bg, fg).forEach { it.join() }
        assertEquals(listOf("fg", "bg"), order)
    }

    @Test
    fun cancelQueuedOnlyDropsMatchingGroup() = runBlocking {
        val gate = ConcurrencyGate(limit = 1, reservedForForeground = 0)
        val hold = CompletableDeferred<Unit>()
        val holderStarted = CompletableDeferred<Unit>()

        val holder = launch {
            gate.run {
                holderStarted.complete(Unit)
                hold.await()
            }
        }
        holderStarted.await()

        val dropped = async { gate.run(group = "old-search") { "old" } }
        val kept = async { gate.run(group = "new-search") { "new" } }
        yield()

        assertEquals(1, gate.cancelQueued("old-search"))
        assertNull(dropped.await())

        hold.complete(Unit)
        holder.join()
        assertNotNull(kept.await())
        assertEquals(0, gate.activeCount())
    }

    @Test
    fun cancellingQueuedCoroutineDoesNotLeakPermit() = runBlocking {
        val gate = ConcurrencyGate(limit = 1, reservedForForeground = 0)
        val hold = CompletableDeferred<Unit>()
        val holderStarted = CompletableDeferred<Unit>()

        val holder = launch {
            gate.run {
                holderStarted.complete(Unit)
                hold.await()
            }
        }
        holderStarted.await()

        val waiter = launch { gate.run { "never" } }
        yield()
        assertEquals(1, gate.pendingCount())
        waiter.cancel()
        waiter.join()

        hold.complete(Unit)
        holder.join()
        assertEquals(0, gate.activeCount())
        assertEquals(0, gate.pendingCount())

        val results = (1..3).map { i -> async { gate.run { i } } }.awaitAll()
        assertEquals(listOf(1, 2, 3), results)
    }
}
