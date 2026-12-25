package com.xianqi.music.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Outbound request concurrency gate with reserved foreground capacity.
 *
 * Background work may use at most `limit - reservedForForeground` slots.
 * Freed slots wake foreground waiters FIFO before background waiters.
 */
class ConcurrencyGate(limit: Int, reservedForForeground: Int = 0) {
    private val limit: Int = if (limit >= 1) limit else 1
    private val reserved: Int = reservedForForeground.coerceIn(0, this.limit - 1)
    private val backgroundLimit: Int = this.limit - reserved

    private val mutex = Mutex()
    private var active = 0
    private var activeBg = 0
    private var peakCount = 0

    private class Waiter(
        val deferred: CompletableDeferred<Boolean>,
        val group: String?,
        var granted: Boolean = false,
    )

    private val fgWaiters = ArrayDeque<Waiter>()
    private val bgWaiters = ArrayDeque<Waiter>()

    fun getLimit(): Int = limit

    fun getBackgroundLimit(): Int = backgroundLimit

    suspend fun activeCount(): Int = mutex.withLock { active }

    suspend fun activeBackgroundCount(): Int = mutex.withLock { activeBg }

    suspend fun pendingCount(): Int = mutex.withLock { fgWaiters.size + bgWaiters.size }

    suspend fun pendingForegroundCount(): Int = mutex.withLock { fgWaiters.size }

    suspend fun peak(): Int = mutex.withLock { peakCount }

    suspend fun resetPeak() {
        mutex.withLock { peakCount = active }
    }

    suspend fun acquire(background: Boolean = false, group: String? = null): Boolean {
        val waiter: Waiter? = mutex.withLock {
            if (canTake(background)) {
                take(background)
                null
            } else {
                Waiter(CompletableDeferred(), group).also {
                    if (background) bgWaiters.addLast(it) else fgWaiters.addLast(it)
                }
            }
        }
        if (waiter == null) return true

        try {
            return waiter.deferred.await()
        } catch (e: CancellationException) {
            val needRelease = withContext(NonCancellable) {
                mutex.withLock {
                    fgWaiters.remove(waiter)
                    bgWaiters.remove(waiter)
                    waiter.granted
                }
            }
            if (needRelease) {
                withContext(NonCancellable) { release(background) }
            }
            throw e
        }
    }

    private fun canTake(background: Boolean): Boolean =
        active < limit && (!background || activeBg < backgroundLimit)

    private fun take(background: Boolean) {
        active++
        if (background) activeBg++
        if (active > peakCount) peakCount = active
    }

    suspend fun release(background: Boolean = false) {
        mutex.withLock {
            if (active <= 0) return
            active--
            if (background && activeBg > 0) activeBg--

            val fg = fgWaiters.removeFirstOrNull()
            if (fg != null) {
                take(background = false)
                fg.granted = true
                fg.deferred.complete(true)
                return
            }
            val bg = bgWaiters.firstOrNull()
            if (bg != null && canTake(background = true)) {
                bgWaiters.removeFirst()
                take(background = true)
                bg.granted = true
                bg.deferred.complete(true)
            }
        }
    }

    /** Drops queued waiters matching [group] (or all queued waiters when null). */
    suspend fun cancelQueued(group: String? = null): Int {
        val pending: List<Waiter> = mutex.withLock {
            if (group == null) {
                val snapshot = fgWaiters.toList() + bgWaiters.toList()
                fgWaiters.clear()
                bgWaiters.clear()
                snapshot
            } else {
                val dropped = ArrayList<Waiter>()
                fgWaiters.filterTo(dropped) { it.group == group }
                fgWaiters.removeAll { it.group == group }
                bgWaiters.filterTo(dropped) { it.group == group }
                bgWaiters.removeAll { it.group == group }
                dropped
            }
        }
        for (w in pending) w.deferred.complete(false)
        return pending.size
    }

    /** Runs [fn] under a slot; returns null when dropped from queue by [cancelQueued]. */
    suspend fun <T> run(background: Boolean = false, group: String? = null, fn: suspend () -> T): T? {
        if (!acquire(background, group)) return null
        try {
            return fn()
        } finally {
            withContext(NonCancellable) { release(background) }
        }
    }

    suspend fun resetForTest() {
        mutex.withLock {
            active = 0
            activeBg = 0
            peakCount = 0
            fgWaiters.clear()
            bgWaiters.clear()
        }
    }

    companion object {
        const val OUTBOUND_LIMIT = 12
        const val FOREGROUND_RESERVED = 4

        val outbound: ConcurrencyGate by lazy {
            ConcurrencyGate(OUTBOUND_LIMIT, FOREGROUND_RESERVED)
        }
    }
}
