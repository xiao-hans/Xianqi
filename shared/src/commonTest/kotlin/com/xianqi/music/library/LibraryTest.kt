package com.xianqi.music.library

import com.xianqi.music.player.TrackSort
import kotlin.test.*

class LibraryTest {
    private val a = Track(1, "月光", "Alice", "demo.MP3", 12_000, album = "夜色", playCount = 3, lastPlayedAt = 200L)
    private val b = Track(2, "Morning", "李明", "01.m4a", 19_000, album = "晨光", playCount = 8, lastPlayedAt = 500L)
    private val list = Playlist(4, "精选", listOf(PlaylistItem(10, 1), PlaylistItem(11, 2), PlaylistItem(12, 1)))
    private val library = Library(listOf(a, b), setOf(2), listOf(list))

    @Test fun searchMatchesAllWordsAcrossFieldsAndTreatsWildcardsLiterally() {
        assertEquals(listOf(a), library.search("  月   aLiCe demo  "))
        assertEquals(listOf(b), library.search("李明 MOR"))
        assertEquals(listOf(a), library.search("夜色"))
        assertEquals(emptyList(), library.search("%"))
        assertEquals(library.tracks, library.search("   "))
    }

    @Test fun filteredPlaybackUsesTrackIdentityAndPreservesDuplicatePositions() {
        assertEquals(listOf(b), library.favorites)
        assertEquals(a, library.track(1))
        assertNull(library.track(99))
        assertEquals(listOf(a, b, a), library.resolve(list.items.map { it.trackId }))
        assertNull(library.resolve(listOf(1, 99)))
        assertEquals(3, list.items.map { it.id }.distinct().size)
    }

    @Test fun aggregatesArtistsAlbumsHistoryAndTotals() {
        assertEquals(listOf("Alice", "李明"), library.artists.map { it.name })
        assertEquals(listOf("夜色", "晨光"), library.albums.map { it.name })
        assertEquals(listOf(b, a), library.recentlyPlayed)
        assertEquals(listOf(b, a), library.mostPlayed)
        assertEquals(31_000L, library.totalDurationMs)
        assertEquals(11, library.totalPlays)
    }

    @Test fun validateTrimmedNamesAndAllowOwnNameOnRename() {
        assertFalse(library.canName("  "))
        assertFalse(library.canName(" 精选 "))
        assertTrue(library.canName(" 精选 ", 4))
        assertFalse(library.canName("x".repeat(61)))
    }

    @Test fun sortOrdersTracksBySelectedMode() {
        val t1 = Track(1, "Bravo", "", "b.mp3", 19_000)
        val t2 = Track(2, "alpha", "Zed", "a.mp3", 31_000)
        val t3 = Track(3, "Charlie", "amy", "c.mp3", 12_000)
        val input = listOf(t1, t2, t3)
        assertEquals(input, library.sort(input, TrackSort.Added))
        assertEquals(listOf(t2, t1, t3), library.sort(input, TrackSort.Title))
        assertEquals(listOf(t3, t2, t1), library.sort(input, TrackSort.Artist))
        assertEquals(listOf(t2, t1, t3), library.sort(input, TrackSort.Duration))
    }
}
