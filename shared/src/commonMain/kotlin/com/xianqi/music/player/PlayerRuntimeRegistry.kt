package com.xianqi.music.player

import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Process-wide single-owner guard shared by Android, iOS, and HarmonyOS hosts.
 * Ensures at most one active platform player owner exists in the application process.
 */
@OptIn(ExperimentalAtomicApi::class)
object PlayerRuntimeRegistry {
    private val activeOwner = AtomicReference<Any?>(null)

    fun registerOwner(owner: Any) {
        while (true) {
            val current = activeOwner.load()
            if (current === owner) return
            if (current != null) {
                error("A player owner is already active in this process; multiple players are prohibited")
            }
            if (activeOwner.compareAndSet(null, owner)) return
        }
    }

    fun currentOwner(): Any? = activeOwner.load()

    fun unregisterOwner(owner: Any): Boolean = activeOwner.compareAndSet(owner, null)
}
