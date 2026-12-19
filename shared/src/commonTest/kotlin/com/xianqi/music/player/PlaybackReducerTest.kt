package com.xianqi.music.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class PlaybackReducerTest {
    private val a = QueueEntry("1", "A")
    private val duplicate = QueueEntry("2", "A")

    @Test
    fun repeatedTrackHasDistinctQueuePositions() {
        val queue = PlaybackQueue(listOf(a, duplicate))
        assertNotEquals(queue.entries[0].id, queue.entries[1].id)
        assertFailsWith<IllegalArgumentException> { PlaybackQueue(listOf(a, a)) }
        assertFailsWith<IllegalArgumentException> { QueueEntry("", "A") }
    }

    @Test
    fun staleEventsCannotReplaceTheCurrentSelection() {
        val first = PlaybackState().select(a.id)
        val next = first.select(duplicate.id)
        val replay = next.select(a.id)
        assertEquals(replay, replay.report(first.token!!, Stage.Failed))
        assertEquals(replay, replay.report(next.token!!.copy(generation = replay.token!!.generation), Stage.Playing))
        assertEquals(Stage.Paused, replay.report(replay.token!!, Stage.Paused).stage)
    }

    @Test
    fun rapidSwitchRejectsEveryLateCallback() {
        var state = PlaybackState()
        val pending = List(20) {
            state = state.select(if (it % 2 == 0) a.id else duplicate.id)
            state.token!!
        }
        state = state.report(pending.last(), Stage.Playing)
        pending.dropLast(1).reversed().forEach { assertEquals(state, state.report(it, Stage.Ended)) }
    }
}
