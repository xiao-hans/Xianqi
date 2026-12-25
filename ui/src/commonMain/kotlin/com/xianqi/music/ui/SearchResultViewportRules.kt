package com.xianqi.music.ui

/** Viewport rules preventing progressive search updates from hijacking manual scroll. */
internal object SearchResultViewportRules {
    fun shouldFollowTopChange(topChanged: Boolean, userScrolledAway: Boolean): Boolean =
        topChanged && !userScrolledAway
}
