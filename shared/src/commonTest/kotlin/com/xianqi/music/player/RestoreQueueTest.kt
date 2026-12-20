package com.xianqi.music.player

import kotlin.test.Test
import kotlin.test.assertEquals

class RestoreQueueTest {
    @Test
    fun clampsStaleRestoredQueueIndex() {
        assertEquals(0, clampRestoredQueueIndex(0, 5))
        assertEquals(0, clampRestoredQueueIndex(3, -1))
        assertEquals(2, clampRestoredQueueIndex(3, 9))
        assertEquals(1, clampRestoredQueueIndex(3, 1))
    }
}
