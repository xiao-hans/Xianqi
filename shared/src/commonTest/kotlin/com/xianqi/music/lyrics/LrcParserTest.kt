package com.xianqi.music.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LrcParserTest {
    @Test
    fun parsesSyncedMultiTimestampAndOffset() {
        val raw = """
            [ti:测试曲]
            [ar:弦栖]
            [offset:500]
            [00:02.00][00:10.50]重复副歌
            [00:05.250]第一句歌词
        """.trimIndent()
        val parsed = LrcParser.parse(raw)
        assertTrue(parsed.isSynced)
        assertEquals(500L, parsed.offsetMs)
        assertEquals(
            listOf(
                LyricLine(2_000L, "重复副歌"),
                LyricLine(5_250L, "第一句歌词"),
                LyricLine(10_500L, "重复副歌"),
            ),
            parsed.lines,
        )
        assertEquals(-1, LrcParser.activeIndex(parsed, 1_000L))
        assertEquals(0, LrcParser.activeIndex(parsed, 1_600L))
        assertEquals(1, LrcParser.activeIndex(parsed, 5_000L))
        assertEquals(2, LrcParser.activeIndex(parsed, 12_000L))
        assertEquals(1, LrcParser.activeIndex(parsed, 4_500L, userOffsetMs = 300L))
    }

    @Test
    fun fallsBackToPlainTextWhenNoTimestampsExist() {
        val parsed = LrcParser.parse("第一行\n\n第二行")
        assertFalse(parsed.isSynced)
        assertEquals(listOf("第一行", "第二行"), parsed.lines.map { it.text })
        assertEquals(-1, LrcParser.activeIndex(parsed, 5_000L))
    }
}
