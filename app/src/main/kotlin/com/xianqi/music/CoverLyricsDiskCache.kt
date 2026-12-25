package com.xianqi.music

import java.io.File
import java.security.MessageDigest

/**
 * Lightweight atomic file-backed LRU cache for cover bytes and lyrics text.
 * - Covers: encoded image bytes (64 MB max, 14-day TTL)
 * - Lyrics: UTF-8 LRC text with positive (14-day) and negative (6-hour) entries (12 MB max)
 *
 * Uses atomic `.tmp` write + rename and prunes oldest mtime entries when over budget.
 * Never swallows disk errors to the UI; returns null on read/write failure.
 */
internal class CoverLyricsDiskCache(
    baseDir: File,
    private val maxCoverBytes: Long = DEFAULT_MAX_COVER_BYTES,
    private val maxLyricsBytes: Long = DEFAULT_MAX_LYRICS_BYTES,
    private val coverTtlMs: Long = DEFAULT_COVER_TTL_MS,
    private val lyricsHitTtlMs: Long = DEFAULT_LYRICS_HIT_TTL_MS,
    private val lyricsMissTtlMs: Long = DEFAULT_LYRICS_MISS_TTL_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val coverDir = File(baseDir, "cover_cache")
    private val lyricsDir = File(baseDir, "lyrics_cache")
    private val pruneLock = Any()

    sealed interface LyricsCacheEntry {
        data class Hit(val text: String) : LyricsCacheEntry
        data object AuthoritativeEmpty : LyricsCacheEntry
    }

    fun getCoverBytes(url: String): ByteArray? {
        if (url.isBlank()) return null
        val file = coverFile(url)
        return runCatching {
            if (!file.isFile) return null
            val age = nowMs() - file.lastModified()
            if (age < 0L || age > coverTtlMs) {
                file.delete()
                return null
            }
            val bytes = file.readBytes()
            if (bytes.isEmpty()) {
                file.delete()
                return null
            }
            touch(file)
            bytes
        }.getOrNull()
    }

    fun putCoverBytes(url: String, bytes: ByteArray) {
        if (url.isBlank() || bytes.isEmpty() || bytes.size > MAX_SINGLE_COVER_BYTES) return
        writeAtomic(coverFile(url), bytes)
        pruneIfNeeded(coverDir, maxCoverBytes)
    }

    fun getLyrics(songKey: String): LyricsCacheEntry? {
        if (songKey.isBlank()) return null
        val file = lyricsFile(songKey)
        return runCatching {
            if (!file.isFile) return null
            val raw = file.readText(Charsets.UTF_8)
            val nl = raw.indexOf('\n')
            val tag = if (nl >= 0) raw.substring(0, nl) else raw
            val payload = if (nl >= 0) raw.substring(nl + 1) else ""
            val age = nowMs() - file.lastModified()
            when (tag) {
                TAG_HIT -> {
                    if (payload.isBlank() || age < 0L || age > lyricsHitTtlMs) {
                        file.delete()
                        null
                    } else {
                        touch(file)
                        LyricsCacheEntry.Hit(payload)
                    }
                }
                TAG_MISS -> {
                    if (age < 0L || age > lyricsMissTtlMs) {
                        file.delete()
                        null
                    } else {
                        touch(file)
                        LyricsCacheEntry.AuthoritativeEmpty
                    }
                }
                else -> {
                    file.delete()
                    null
                }
            }
        }.getOrNull()
    }

    fun putLyricsHit(songKey: String, text: String) {
        if (songKey.isBlank() || text.isBlank()) return
        val bytes = "$TAG_HIT\n$text".toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_SINGLE_LYRICS_BYTES) return
        writeAtomic(lyricsFile(songKey), bytes)
        pruneIfNeeded(lyricsDir, maxLyricsBytes)
    }

    fun putLyricsMiss(songKey: String) {
        if (songKey.isBlank()) return
        writeAtomic(lyricsFile(songKey), "$TAG_MISS\n".toByteArray(Charsets.UTF_8))
        pruneIfNeeded(lyricsDir, maxLyricsBytes)
    }

    fun removeLyrics(songKey: String) {
        if (songKey.isBlank()) return
        runCatching { lyricsFile(songKey).delete() }
    }

    fun clearNegativeLyrics() {
        runCatching {
            if (!lyricsDir.isDirectory) return
            lyricsDir.listFiles()?.forEach { file ->
                if (!file.isFile || file.extension != "lrc") return@forEach
                val head = runCatching {
                    file.inputStream().bufferedReader(Charsets.UTF_8).use { it.readLine().orEmpty() }
                }.getOrDefault("")
                if (head == TAG_MISS) file.delete()
            }
        }
    }

    fun totalCoverBytes(): Long = directoryBytes(coverDir)
    fun totalLyricsBytes(): Long = directoryBytes(lyricsDir)

    private fun coverFile(url: String): File = File(coverDir, "${sha256(url)}.img")
    private fun lyricsFile(songKey: String): File = File(lyricsDir, "${sha256("lyrics_v1:$songKey")}.lrc")

    private fun touch(file: File) {
        runCatching { file.setLastModified(nowMs()) }
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.${Thread.currentThread().id}.${System.nanoTime()}.tmp")
            try {
                tmp.writeBytes(bytes)
                tmp.setLastModified(nowMs())
                if (!tmp.renameTo(target)) {
                    target.delete()
                    if (!tmp.renameTo(target)) {
                        target.writeBytes(bytes)
                        target.setLastModified(nowMs())
                    }
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private fun directoryBytes(dir: File): Long {
        if (!dir.isDirectory) return 0L
        return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    private fun pruneIfNeeded(dir: File, maxBytes: Long) {
        synchronized(pruneLock) {
            runCatching {
                if (!dir.isDirectory) return
                val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
                var total = files.sumOf { it.length() }
                if (total <= maxBytes) return
                for (file in files.sortedBy { it.lastModified() }) {
                    val size = file.length()
                    if (file.delete()) {
                        total -= size
                        if (total <= maxBytes) break
                    }
                }
            }
        }
    }

    private fun sha256(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        val chars = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    companion object {
        const val DEFAULT_MAX_COVER_BYTES = 64L * 1024L * 1024L
        const val DEFAULT_MAX_LYRICS_BYTES = 12L * 1024L * 1024L
        const val DEFAULT_COVER_TTL_MS = 14L * 24L * 60L * 60L * 1000L
        const val DEFAULT_LYRICS_HIT_TTL_MS = 14L * 24L * 60L * 60L * 1000L
        const val DEFAULT_LYRICS_MISS_TTL_MS = 6L * 60L * 60L * 1000L
        private const val MAX_SINGLE_COVER_BYTES = 4 * 1024 * 1024
        private const val MAX_SINGLE_LYRICS_BYTES = 256 * 1024
        private const val TAG_HIT = "HIT"
        private const val TAG_MISS = "MISS"
    }
}
