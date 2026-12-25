package com.xianqi.music.net

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Coroutine context element tagging outbound requests as foreground or background. */
class NetPriority private constructor(
    val isBackground: Boolean,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<NetPriority> {
        val Foreground: NetPriority = NetPriority(isBackground = false)
        val Background: NetPriority = NetPriority(isBackground = true)
    }
}

/** Coroutine context element grouping queued outbound requests for targeted cancellation. */
class NetRequestGroup(
    val group: String,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<NetRequestGroup>
}
