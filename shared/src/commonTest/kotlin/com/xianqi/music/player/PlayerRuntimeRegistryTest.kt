package com.xianqi.music.player

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlayerRuntimeRegistryTest {
    @Test
    fun enforcesSingleActiveOwnerAndIdempotentRegistration() {
        val ownerA = Any()
        val ownerB = Any()
        val existing = PlayerRuntimeRegistry.currentOwner()
        if (existing != null) {
            PlayerRuntimeRegistry.unregisterOwner(existing)
        }
        try {
            PlayerRuntimeRegistry.registerOwner(ownerA)
            PlayerRuntimeRegistry.registerOwner(ownerA)
            assertSame(ownerA, PlayerRuntimeRegistry.currentOwner())

            assertFailsWith<IllegalStateException> {
                PlayerRuntimeRegistry.registerOwner(ownerB)
            }
            assertSame(ownerA, PlayerRuntimeRegistry.currentOwner())
            assertFalse(PlayerRuntimeRegistry.unregisterOwner(ownerB))
            assertSame(ownerA, PlayerRuntimeRegistry.currentOwner())

            assertTrue(PlayerRuntimeRegistry.unregisterOwner(ownerA))
            assertNull(PlayerRuntimeRegistry.currentOwner())
        } finally {
            PlayerRuntimeRegistry.unregisterOwner(ownerA)
            PlayerRuntimeRegistry.unregisterOwner(ownerB)
            if (existing != null) {
                PlayerRuntimeRegistry.registerOwner(existing)
            }
        }
    }
}
