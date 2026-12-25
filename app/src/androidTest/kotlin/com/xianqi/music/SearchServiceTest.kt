package com.xianqi.music

import com.xianqi.music.library.Library
import com.xianqi.music.library.Track
import com.xianqi.music.search.SearchService
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.OnlineSong
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchServiceTest {
    private val library = Library(listOf(
        Track(1, "测试", "甲", "one.mp3"),
        Track(2, "测试", "乙", "two.mp3"),
    ))

    @Test fun unavailableProviderDoesNotHideOtherResults() = runBlocking {
        val service = SearchService { source, title ->
            when (source) {
                MusicSource.Cloud -> throw IOException()
                MusicSource.Kuwo -> listOf(OnlineSong("7", title, "甲", source))
                MusicSource.Audius -> listOf(OnlineSong("7", title, "丙", source))
                MusicSource.Bilibili, MusicSource.JioSaavn, MusicSource.CcMixter -> emptyList()
                else -> error("unexpected provider")
            }
        }
        val result = service.query("测试", library, setOf(2L), null)
        assertEquals(listOf("Library:1", "Audius:7"), result.songs.map { it.key })
        assertEquals("部分结果暂时无法加载", result.message)
    }

    @Test fun importedDocumentsRemainSearchableOffline() = runBlocking {
        val result = SearchService { _, _ -> throw IOException() }.query("one.mp3", library, emptySet(), null)
        assertEquals(1L, result.songs.single().libraryId)
        assertTrue(result.message.contains("在线搜索暂时不可用"))
    }

    @Test fun configuredExtensionJoinsTheSameList() = runBlocking {
        val service = SearchService { source, title ->
            listOf(OnlineSong("1", title, source.name, source))
        }
        val result = service.query("测试", Library(), emptySet(), MusicSource.QQ)
        assertEquals(
            listOf("Cloud:1", "Kuwo:1", "Bilibili:1", "Audius:1", "JioSaavn:1", "CcMixter:1", "QQ:1"),
            result.songs.map { it.key },
        )
        assertEquals("", result.message)
    }
}
