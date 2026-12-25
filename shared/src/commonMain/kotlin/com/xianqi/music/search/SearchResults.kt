package com.xianqi.music.search

enum class MusicSource(val label: String, val builtIn: Boolean = false) {
    All("综合", true),
    Library("已导入", true),
    Cloud("网易云", true),
    Kuwo("酷我", true),
    Bilibili("哔哩哔哩", true),
    Audius("Audius", true),
    JioSaavn("JioSaavn", true),
    CcMixter("ccMixter", true),
    Netease("网易云 API"),
    QQ("QQ 音乐"),
    Xinghai("星海 · 网易云"),
    Youtube("YouTube Music"),
}

fun String.hasLatinLetters(): Boolean = any { it in 'a'..'z' || it in 'A'..'Z' }

data class OnlineSong(
    val id: String,
    val title: String,
    val artist: String,
    val source: MusicSource,
    val artwork: String = "",
    val alias: String = "",
    val artworkMirrors: List<String> = emptyList(),
) {
    val libraryId: Long? get() = if (source == MusicSource.Library) id.toLongOrNull() else null
    val key get() = "${source.name}:$id"
}

private val spacing = Regex("\\s+")

private fun String.normalizedField() = trim().lowercase()
    .replace('（', '(').replace('）', ')')
    .replace(spacing, " ").replace(" (", "(")

// Keep version qualifiers. A title without an identifiable artist isn't enough to merge.
private fun OnlineSong.recording(): Pair<String, String>? {
    val name = title.normalizedField()
    val performer = artist.normalizedField()
    if (name.isEmpty() || performer.isEmpty() || performer == "未知艺人" ||
        performer == "未知歌手" || performer == "unknown artist" || performer == "<unknown>") return null
    return name to performer
}

/** Interleave by provider rank, keep original IDs, preserve non-blank aliases, and rank by query relevance. */
fun mergeSearchResults(lists: List<List<OnlineSong>>, query: String = ""): List<OnlineSong> {
    val merged = buildList {
        val seen = mutableSetOf<String>()
        val positions = mutableMapOf<Pair<String, String>, Int>()
        repeat(lists.maxOfOrNull { it.size } ?: 0) { rank ->
            for (list in lists) {
                val song = list.getOrNull(rank) ?: continue
                if (!seen.add(song.key)) continue
                val recording = song.recording()
                val position = recording?.let(positions::get)
                if (position == null) {
                    if (recording != null) positions[recording] = size
                    add(song)
                } else {
                    val current = this[position]
                    val shouldReplace = (song.source == MusicSource.Library && current.source != MusicSource.Library) ||
                        (current.source == MusicSource.Youtube && song.source != MusicSource.Youtube)
                    if (shouldReplace) {
                        this[position] = if (song.alias.isBlank() && current.alias.isNotBlank()) {
                            song.copy(alias = current.alias)
                        } else {
                            song
                        }
                    } else if (current.alias.isBlank() && song.alias.isNotBlank()) {
                        this[position] = current.copy(alias = song.alias)
                    }
                }
            }
        }
    }
    return if (query.isBlank()) merged else rankSearchResults(merged, query)
}

private fun rankSearchResults(songs: List<OnlineSong>, query: String): List<OnlineSong> {
    val q = query.normalizedField()
    if (q.isEmpty()) return songs
    val terms = q.split(' ').filter { it.isNotEmpty() }
    return songs.withIndex()
        .sortedWith(
            compareBy<IndexedValue<OnlineSong>>(
                { relevanceTier(it.value, q, terms) },
                { if (it.value.source == MusicSource.Library) 0 else 1 },
                { it.index },
            ),
        )
        .map { it.value }
}

private fun relevanceTier(song: OnlineSong, q: String, terms: List<String>): Int {
    val t = song.title.normalizedField()
    val a = song.artist.normalizedField()
    val al = song.alias.normalizedField()
    return when {
        t == q || (terms.size >= 2 && terms.all { it in t || it in a } && terms.any { it in t } && terms.any { it in a }) -> 0
        t.startsWith(q) -> 1
        q in t || (terms.size >= 2 && terms.all { it in t }) -> 2
        terms.all { it in t || it in a || it in al } -> 3
        terms.any { it in t || it in a || it in al } -> 4
        else -> 5
    }
}
