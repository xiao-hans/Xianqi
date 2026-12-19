package com.xianqi.music.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class PlaybackModesTest {
    @Test
    fun repeatModeCyclesInOrder() {
        assertEquals(RepeatMode.All, RepeatMode.Off.next())
        assertEquals(RepeatMode.One, RepeatMode.All.next())
        assertEquals(RepeatMode.Off, RepeatMode.One.next())
    }

    @Test
    fun defaultSettingsAndEqBandsMatchBaseline() {
        val defaults = AppSettings()
        assertEquals(RepeatMode.Off, defaults.repeatMode)
        assertFalse(defaults.shuffleEnabled)
        assertEquals(ThemeMode.Light, defaults.themeMode)
        assertEquals("emerald", defaults.themeAccent)
        assertEquals(TrackSort.Added, defaults.trackSort)
        assertEquals(1.0f, defaults.playbackSpeed)
        assertFalse(defaults.skipSilence)
        assertEquals(listOf(0, 0, 0, 0, 0), defaults.effectiveEqBands())

        val bass = defaults.copy(eqPreset = EqPreset.Bass)
        assertEquals(listOf(6, 4, 0, -1, 1), bass.effectiveEqBands())

        val custom = defaults.copy(eqPreset = EqPreset.Custom, customEqBands = listOf(15, -20, 3, 0, 2))
        assertEquals(listOf(12, -12, 3, 0, 2), custom.effectiveEqBands())
    }
}
