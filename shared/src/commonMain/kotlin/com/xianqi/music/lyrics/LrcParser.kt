package com.xianqi.music.lyrics

data class LyricLine(val timeMs: Long, val text: String)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val offsetMs: Long = 0,
    val isSynced: Boolean,
)

object LrcParser {
    private val tagRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val offsetRegex = Regex("^\\[offset:\\s*([+-]?\\d+)\\s*]$", RegexOption.IGNORE_CASE)
    private val metaRegex = Regex("^\\[(ti|ar|al|by|re|ve|length):.*]$", RegexOption.IGNORE_CASE)

    fun parse(raw: String): ParsedLyrics {
        val trimmedAll = raw.replace("\uFEFF", "").trim()
        if (trimmedAll.isEmpty()) return ParsedLyrics(emptyList(), 0L, isSynced = false)

        var offsetMs = 0L
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<String>()

        trimmedAll.lineSequence().forEach { originalLine ->
            val line = originalLine.trim()
            if (line.isEmpty()) return@forEach

            offsetRegex.matchEntire(line)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                return@forEach
            }

            val matches = tagRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val text = tagRegex.replace(line, "").trim()
                if (text.isNotEmpty()) {
                    matches.forEach { m ->
                        val min = m.groupValues[1].toLong()
                        val sec = m.groupValues[2].toLong()
                        val fracRaw = m.groupValues[3]
                        val ms = when (fracRaw.length) {
                            0 -> 0L
                            1 -> fracRaw.toLong() * 100L
                            2 -> fracRaw.toLong() * 10L
                            else -> fracRaw.take(3).toLong()
                        }
                        timed += LyricLine(min * 60_000L + sec * 1_000L + ms, text)
                    }
                }
            } else if (!metaRegex.matches(line)) {
                plain += line
            }
        }

        if (timed.isNotEmpty()) {
            return ParsedLyrics(timed.sortedBy { it.timeMs }, offsetMs, isSynced = true)
        }
        return ParsedLyrics(plain.map { LyricLine(0L, it) }, offsetMs, isSynced = false)
    }

    /** Returns the active lyric index for [positionMs], or -1 before the first line. */
    fun activeIndex(lyrics: ParsedLyrics, positionMs: Long, userOffsetMs: Long = 0L): Int {
        if (!lyrics.isSynced || lyrics.lines.isEmpty()) return -1
        val adjusted = positionMs + lyrics.offsetMs + userOffsetMs
        var lo = 0
        var hi = lyrics.lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lyrics.lines[mid].timeMs <= adjusted) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }
}
