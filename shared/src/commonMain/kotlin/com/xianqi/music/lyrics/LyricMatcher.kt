package com.xianqi.music.lyrics

import com.xianqi.music.search.MusicSource
import com.xianqi.music.search.OnlineSong

data class LyricQuery(
    val title: String,
    val artistHint: String,
    val searchQuery: String,
    val requireArtistMatch: Boolean,
)

data class LyricCandidate(
    val id: String,
    val title: String,
    val artist: String,
    val alias: String = "",
)

/**
 * Pure Kotlin title cleaner, candidate ranker, and synced-LRC validator
 * shared across Android, iOS, and HarmonyOS.
 */
object LyricMatcher {
    private val bracketTagRegex = Regex("[【\\[][^】\\]]*[】\\]]")
    private val bookTitleRegex = Regex("《([^》]+)》")
    private val quotedSnippetRegex = Regex("[‘’“”'\"][^‘’“”'\"]{2,}[‘’“”'\"]")
    private val trailingParenRegex = Regex("\\s*[（(][^（）()]*[）)]\\s*$")
    private val multiSpaceRegex = Regex("\\s+")
    private val separatorRegex = Regex("\\s*[-—|｜/]+\\s*")
    private val noiseWordRegex = Regex(
        "(?i)(hi[\\s-]?res|hires|无损音质|无损音乐|无损|4k|2160p|1080p|60fps|mv|修复版|修复|官方|纯享|完整版|高清|tv版|歌词|original\\s+instrumental|remastered|official\\s+video|official\\s+audio|audio|lyrics)",
    )
    private val instrumentalKeywords = listOf(
        "伴奏", "钢琴版", "纯音乐", "治愈版", "karaoke", "instrumental", "bgm", "ktv", "piano version", "cover",
    )
    private val unknownArtists = setOf("未知艺人", "未知歌手", "unknown artist", "<unknown>")
    private val splitArtistsRegex = Regex("\\s*[/,、&]\\s*")

    fun extractLookupQuery(song: OnlineSong): LyricQuery? {
        if (song.title.isBlank()) return null
        if (song.source == MusicSource.Bilibili) {
            return extractBilibiliQuery(song.title)
        }
        val stripped = stripQualifiers(song.title)
        val cleanTitle = stripped.ifBlank { song.title.trim() }
        val primaryArtist = primaryArtist(song.artist)
        val requireArtist = primaryArtist.isNotEmpty()
        val searchQuery = listOf(cleanTitle, primaryArtist)
            .filter(String::isNotEmpty)
            .joinToString(" ")
        return LyricQuery(
            title = cleanTitle,
            artistHint = primaryArtist,
            searchQuery = searchQuery,
            requireArtistMatch = requireArtist,
        )
    }

    private fun extractBilibiliQuery(rawTitle: String): LyricQuery? {
        val noBrackets = rawTitle
            .replace(bracketTagRegex, " ")
            .replace(quotedSnippetRegex, " ")
            .replace(noiseWordRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
        val bookMatch = bookTitleRegex.find(noBrackets)
        if (bookMatch != null) {
            val cleanTitle = stripQualifiers(bookMatch.groupValues[1])
                .ifBlank { bookMatch.groupValues[1].trim() }
            if (cleanTitle.isEmpty()) return null
            val outside = noBrackets.removeRange(bookMatch.range)
                .split(separatorRegex)
                .map { cleanArtistCandidate(it) }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
            val query = listOf(cleanTitle, outside).filter(String::isNotEmpty).joinToString(" ")
            return LyricQuery(cleanTitle, outside, query, requireArtistMatch = false)
        }
        val cleaned = noBrackets
            .replace('《', ' ')
            .replace('》', ' ')
            .replace(multiSpaceRegex, " ")
            .trim()
        val parts = cleaned.split(separatorRegex)
            .map { stripQualifiers(it).trim() }
            .filter { it.isNotEmpty() }
        val (title, artist) = when {
            parts.size >= 2 -> {
                val p0 = parts[0]
                val p1 = parts[1]
                // Common Bilibili pattern: "周杰伦 - 晴天" or "晴天 - 周杰伦"
                if (p0.length <= 8 && p1.length <= 24) p1 to p0 else p0 to p1
            }
            parts.size == 1 -> parts[0] to ""
            else -> stripQualifiers(cleaned) to ""
        }
        if (title.isBlank()) return null
        val artistHint = cleanArtistCandidate(artist)
        val searchQuery = listOf(title, artistHint).filter(String::isNotEmpty).joinToString(" ")
        return LyricQuery(title, artistHint, searchQuery, requireArtistMatch = false)
    }

    private fun cleanArtistCandidate(raw: String): String {
        val cleaned = raw
            .replace('《', ' ')
            .replace('》', ' ')
            .replace(noiseWordRegex, " ")
            .replace(Regex("^[·•~～,，.。!！?？:：\\s-]+"), "")
            .replace(Regex("[·•~～,，.。!！?？:：\\s-]+$"), "")
            .replace(multiSpaceRegex, " ")
            .trim()
        if (cleaned.isEmpty() || cleaned.length > 24) return ""
        if (cleaned.lowercase() in unknownArtists) return ""
        return cleaned
    }

    private fun stripQualifiers(raw: String): String {
        var current = raw.trim()
        repeat(3) {
            val next = current.replace(trailingParenRegex, "").trim()
            if (next.isEmpty() || next == current) return current
            current = next
        }
        return current
    }

    private fun primaryArtist(raw: String): String {
        val first = raw.split(splitArtistsRegex)
            .map(String::trim)
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        return if (first.lowercase() in unknownArtists) "" else first
    }

    private fun normalize(raw: String): String = raw
        .trim()
        .lowercase()
        .replace('（', '(')
        .replace('）', ')')
        .replace(multiSpaceRegex, " ")
        .replace(" (", "(")

    fun rankCandidates(query: LyricQuery, candidates: List<LyricCandidate>): List<LyricCandidate> {
        val qTitle = normalize(query.title)
        if (qTitle.isEmpty()) return emptyList()
        val qArtist = normalize(query.artistHint)

        return candidates.withIndex().mapNotNull { (index, candidate) ->
            val cTitle = normalize(candidate.title)
            val cCore = normalize(stripQualifiers(candidate.title))
            val cAlias = normalize(candidate.alias)
            val cArtist = normalize(candidate.artist)
            if (cTitle.isEmpty()) return@mapNotNull null

            val titleTier = when {
                cTitle == qTitle || cCore == qTitle -> 0
                cTitle.startsWith(qTitle) || cAlias == qTitle -> 1
                qTitle in cTitle || (cAlias.isNotEmpty() && qTitle in cAlias) -> 2
                cCore.length >= 2 && cCore in qTitle -> 3
                else -> return@mapNotNull null
            }

            val artistMatched = if (qArtist.isEmpty()) {
                false
            } else {
                qArtist in cArtist ||
                    qArtist in cTitle ||
                    (cAlias.isNotEmpty() && qArtist in cAlias) ||
                    candidate.artist.split(splitArtistsRegex)
                        .map(::normalize)
                        .any { it.length >= 2 && it in qArtist }
            }
            if (query.requireArtistMatch && qArtist.isNotEmpty() && !artistMatched) {
                return@mapNotNull null
            }

            val lowerTitle = cTitle
            val instrumentalPenalty = if (instrumentalKeywords.any { it in lowerTitle }) 1 else 0
            val artistBonus = if (artistMatched) 0 else 1

            CandidateScore(candidate, instrumentalPenalty, titleTier, artistBonus, index)
        }
            .sortedWith(
                compareBy<CandidateScore>(
                    { it.instrumentalPenalty },
                    { it.titleTier },
                    { it.artistBonus },
                    { it.index },
                ),
            )
            .take(4)
            .map { it.candidate }
    }

    private data class CandidateScore(
        val candidate: LyricCandidate,
        val instrumentalPenalty: Int,
        val titleTier: Int,
        val artistBonus: Int,
        val index: Int,
    )

    fun isUsableSyncedLyrics(raw: String): Boolean {
        val parsed = LrcParser.parse(raw)
        return parsed.isSynced && parsed.lines.size >= 3
    }
}
