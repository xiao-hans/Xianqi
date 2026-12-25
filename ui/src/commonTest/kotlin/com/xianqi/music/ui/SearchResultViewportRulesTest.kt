package com.xianqi.music.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchResultViewportRulesTest {
    @Test
    fun followsTopChangeOnlyWhenUserStaysNearTop() {
        assertTrue(SearchResultViewportRules.shouldFollowTopChange(topChanged = true, userScrolledAway = false))
        assertFalse(SearchResultViewportRules.shouldFollowTopChange(topChanged = true, userScrolledAway = true))
        assertFalse(SearchResultViewportRules.shouldFollowTopChange(topChanged = false, userScrolledAway = false))
        assertFalse(SearchResultViewportRules.shouldFollowTopChange(topChanged = false, userScrolledAway = true))
    }
}
