package com.xianqi.music.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchSessionTest {
    @Test
    fun tracksGenerationsCancellationAndAdoption() {
        val session = SearchSession()
        val t1 = session.begin("piano")
        assertTrue(session.isRunning())
        assertTrue(session.isCurrent(t1))
        assertTrue(session.shouldAdopt(t1, "piano"))
        assertFalse(session.shouldAdopt(t1, "other"))

        val t2 = session.begin("guitar")
        assertTrue(t2 > t1)
        assertFalse(session.isCurrent(t1))
        assertFalse(session.shouldAdopt(t1, "piano"))
        assertTrue(session.shouldAdopt(t2, "guitar"))

        val t3 = session.cancel()
        assertTrue(t3 > t2)
        assertFalse(session.isRunning())
        assertFalse(session.shouldAdopt(t2, "guitar"))

        val t4 = session.begin("jazz")
        assertEquals(t4, session.current())
        assertTrue(session.finish(t4))
        assertFalse(session.isRunning())
        assertFalse(session.finish(t2))
    }
}
