package com.xianqi.music.player

data class QueueEntry(val id: String, val title: String) {
    init {
        require(id.isNotBlank() && title.isNotBlank())
    }
}

class PlaybackQueue(entries: List<QueueEntry>) {
    val entries = entries.toList()

    init {
        require(this.entries.distinctBy { it.id }.size == this.entries.size)
    }
}

data class PlaybackToken(val entryId: String, val generation: Long)

enum class Stage { Idle, Buffering, Playing, Paused, Ended, Failed }

fun clampRestoredQueueIndex(itemCount: Int, index: Int): Int =
    if (itemCount <= 0) 0 else index.coerceIn(0, itemCount - 1)

/** Only the session owner advances generation. Capture the token before dispatching work. */
data class PlaybackState(val token: PlaybackToken? = null, val stage: Stage = Stage.Idle) {
    fun select(entryId: String): PlaybackState {
        require(entryId.isNotBlank())
        return PlaybackState(PlaybackToken(entryId, (token?.generation ?: 0) + 1), Stage.Buffering)
    }

    fun report(origin: PlaybackToken, stage: Stage): PlaybackState =
        if (origin == token) copy(stage = stage) else this
}
