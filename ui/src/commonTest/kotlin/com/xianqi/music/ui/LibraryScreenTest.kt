package com.xianqi.music.ui

import com.xianqi.music.library.Library
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.player.RepeatMode
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.SleepTimerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryScreenTest {
    @Test
    fun formatsUnknownAndLongDurations() {
        assertEquals("0:00", timestamp(-1))
        assertEquals("61:01", timestamp(3661999))
    }

    @Test
    fun formatsDisplayTitleAndCoverStyleDeterministically() {
        val rawFile = Track(1, "a.mp3", "", "a.mp3", 12_000)
        val tagged = Track(2, "夜航.wav", "林夏", "02.mp3", 19_000)
        assertEquals("a", displayTitle(rawFile))
        assertEquals("夜航.wav", displayTitle(tagged))
        assertEquals(coverStyleFor(1, "a"), coverStyleFor(1, "a"))
    }

    @Test
    fun formatsCountdownSpeedAndModeLabels() {
        assertEquals("1:00", formatCountdown(60_000))
        assertEquals("0:01", formatCountdown(1))
        assertEquals("1.25x", formatSpeed(1.25f))
        assertEquals("顺序", repeatModeLabel(RepeatMode.Off))
        assertEquals("循环", repeatModeLabel(RepeatMode.All))
        assertEquals("单曲", repeatModeLabel(RepeatMode.One))
        assertEquals("定时 15:00", sleepTimerBadge(SleepTimerState(SleepTimerOption.Minutes15, 900_000)))
    }

    @Test
    fun formatsTrackSubtitleWithArtistAlbumFilenameAndDuration() {
        val full = Track(1, "月光", "Alice", "a.mp3", 12_000, album = "夜色")
        val noArtist = Track(2, "Morning", "", "b.mp3", 0)
        assertEquals("Alice · 夜色 · 0:12", trackSubtitle(full))
        assertEquals("b.mp3", trackSubtitle(noArtist))
    }

    @Test
    fun reportsPlaylistNameValidationErrors() {
        val library = Library(playlists = listOf(Playlist(1, "精选", emptyList())))
        assertNotNull(playlistNameError(library, "   "))
        assertNotNull(playlistNameError(library, "精选"))
        assertNull(playlistNameError(library, "精选", exceptId = 1))
        assertNotNull(playlistNameError(library, "x".repeat(61)))
        assertNull(playlistNameError(library, "新歌单"))
    }

    @Test
    fun buildsLocalDiagnosticsSummary() {
        val state = LibraryState(
            library = Library(listOf(Track(1, "A", "", "a.mp3", 12_000, playCount = 3)), setOf(1)),
            missingTrackIds = setOf(1),
        )
        val summary = localDiagnosticsText(state)
        assertTrue(summary.contains("0.4.0"))
        assertTrue(summary.contains("累计 3 次"))
        assertTrue(summary.contains("在线目录已关闭"))
        assertTrue(summary.contains("异常文件：1 首"))
    }
}
