package com.xianqi.music.ui

import com.xianqi.music.library.Library
import com.xianqi.music.library.Playlist
import com.xianqi.music.library.Track
import com.xianqi.music.search.mergeSearchResults
import com.xianqi.music.player.RepeatMode
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.SleepTimerState
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryScreenTest {
    @Test
    fun mergedResultsPreferImportedCopiesAndKeepDistinctUnknownArtists() {
        val first = OnlineSong("1", "回家 (Live)", "A", MusicSource.Cloud)
        val unknown = first.copy(id = "2", artist = "未知艺人")
        val other = unknown.copy(source = MusicSource.Kuwo)
        val imported = first.copy(source = MusicSource.Library, title = "回家（Live）")
        assertEquals(listOf(imported, other, unknown), mergeSearchResults(
            listOf(listOf(first, unknown, first), listOf(other, imported))
        ))
    }

    @Test
    fun unifiedSearchCombinesMatchingTitlesAndArtistsWithoutLosingVersions() {
        val song = OnlineSong("1", "Hello", "Adele", MusicSource.Cloud)
        val same = OnlineSong("2", " HELLO ", "adele", MusicSource.Kuwo)
        val live = same.copy(id = "3", title = "Hello (Live)")
        val cover = song.copy(id = "4", artist = "Lionel Richie")
        assertEquals(listOf(song, cover, live), mergeSearchResults(listOf(listOf(song, cover), listOf(same, live))))
    }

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
            online = OnlineState(
                shelf = OnlineShelf(
                    mapOf(
                        LIKED to listOf(OnlineSong("1", "Song", "Artist", MusicSource.Cloud)),
                        "MyList" to emptyList(),
                    ),
                ),
            ),
            missingTrackIds = setOf(1),
        )
        val summary = localDiagnosticsText(state)
        assertTrue(summary.contains("0.4.0"))
        assertTrue(summary.contains("累计 3 次"))
        assertTrue(summary.contains("搜索范围：已导入曲库与在线歌曲"))
        assertTrue(
            listOf(
                MusicSource.Cloud,
                MusicSource.Kuwo,
                MusicSource.Bilibili,
                MusicSource.Audius,
                MusicSource.JioSaavn,
                MusicSource.CcMixter,
            ).none { it.label in summary },
        )
        assertTrue(summary.contains("在线收藏：1 首 · 在线歌单：1 个"))
        assertTrue(summary.contains("异常文件：1 首"))
        assertTrue(MusicSource.Kuwo.builtIn)
        assertEquals("Kuwo:1", OnlineSong("1", "晴天", "吴雨霏", MusicSource.Kuwo).key)
    }

    @Test
    fun validatesOnlineShelfAndPlaylistNames() {
        val s1 = OnlineSong("1", "A", "B", MusicSource.Cloud)
        val shelf = OnlineShelf(mapOf(LIKED to listOf(s1), "夜听" to emptyList()))
        assertTrue(shelf.contains(s1))
        assertEquals(1, shelf.likedSongs.size)
        assertEquals(listOf("夜听"), shelf.customPlaylistNames)
        assertNotNull(onlinePlaylistNameError(shelf, ""))
        assertNotNull(onlinePlaylistNameError(shelf, LIKED))
        assertNotNull(onlinePlaylistNameError(shelf, "夜听"))
        assertNull(onlinePlaylistNameError(shelf, "通勤"))
    }

    @Test
    fun autoLoadsDiscoverOnlyWhenReadyAndNotFailed() {
        assertEquals(false, shouldAutoLoadDiscover(LibraryState(ready = false)))
        assertEquals(true, shouldAutoLoadDiscover(LibraryState(ready = true)))
        assertEquals(
            false,
            shouldAutoLoadDiscover(LibraryState(ready = true, online = OnlineState(mixBusy = true))),
        )
        assertEquals(
            false,
            shouldAutoLoadDiscover(
                LibraryState(
                    ready = true,
                    online = OnlineState(mixFailed = true, mixMessage = "失败"),
                ),
            ),
        )
        assertEquals(
            false,
            shouldAutoLoadDiscover(
                LibraryState(
                    ready = true,
                    online = OnlineState(
                        mixSongs = listOf(OnlineSong("1", "A", "B", MusicSource.Cloud)),
                    ),
                ),
            ),
        )
    }

    @Test
    fun typingOnlineQueryInvalidatesResultsAndShowsPendingState() {
        val typed = OnlineState(
            query = "old",
            searchedQuery = "old",
            searchSongs = listOf(OnlineSong("1", "A", "B", MusicSource.Cloud)),
            searchMessage = "旧消息",
            searchBusy = true,
        ).withQueryDraft("zzzzqqq")
        assertEquals(emptyList(), typed.searchSongs)
        assertEquals("", typed.searchMessage)
        assertEquals("", typed.searchedQuery)
        assertEquals(false, typed.searchBusy)
        assertEquals(true, isOnlineSearchPending(typed))
        assertEquals(false, isOnlineSearchPending(typed.copy(searchedQuery = "zzzzqqq")))
        assertEquals(false, isOnlineSearchPending(typed.withQueryDraft("")))
    }

    @Test
    fun rejectedOnlineSearchClearsStaleResultsAndIsNotPending() {
        val stale = OnlineState(
            query = "old",
            searchedQuery = "old",
            searchSongs = listOf(OnlineSong("1", "A", "B", MusicSource.Cloud)),
            searchBusy = true,
            searchMessage = "旧消息",
        )
        val emptyRejected = stale.withSearchRejected("", "", "请输入歌曲或歌手")
        assertEquals(emptyList(), emptyRejected.searchSongs)
        assertEquals(false, emptyRejected.searchBusy)
        assertEquals("", emptyRejected.searchedQuery)
        assertEquals("请输入歌曲或歌手", emptyRejected.searchMessage)
        assertEquals(false, isOnlineSearchPending(emptyRejected))

        val invalidRejected = stale.withSearchRejected("q", "q", "请先填写合法地址")
        assertEquals(emptyList(), invalidRejected.searchSongs)
        assertEquals(false, invalidRejected.searchBusy)
        assertEquals("q", invalidRejected.searchedQuery)
        assertEquals("请先填写合法地址", invalidRejected.searchMessage)
        assertEquals(false, isOnlineSearchPending(invalidRejected))
    }

    @Test
    fun localSearchSyncsForeignQueryWithoutClobberingDraft() {
        assertEquals("abc", syncLocalSearchInput("abc", "ab", "ab"))
        assertEquals("", syncLocalSearchInput("abc", "ab", ""))
        assertEquals("晚风", syncLocalSearchInput("", "", "晚风"))
    }

    @Test
    fun lightThemeUsesDarkSystemBarIconsOnlyOnNonPlayerScreens() {
        assertEquals(true, useLightSystemBarIcons(false, false))
        assertEquals(false, useLightSystemBarIcons(false, true))
        assertEquals(false, useLightSystemBarIcons(true, false))
        assertEquals(false, useLightSystemBarIcons(true, true))
    }

    @Test
    fun emptyDiscoverReservesBottomDockClearance() {
        assertEquals(92.dp, bottomContentClearance(false, 0.dp))
        assertEquals(148.dp, bottomContentClearance(false, 56.dp))
        assertEquals(212.dp, bottomContentClearance(true, 56.dp))
    }

    @Test
    fun likedPlaylistDisplayNameIsReserved() {
        assertEquals("我喜欢", LIKED)
        assertNotNull(onlinePlaylistNameError(OnlineShelf(), LIKED_DISPLAY_NAME))
        assertNotNull(onlinePlaylistNameError(OnlineShelf(), LIKED))
    }
}
