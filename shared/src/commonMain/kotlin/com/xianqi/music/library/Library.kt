package com.xianqi.music.library

import com.xianqi.music.player.TrackSort

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val filename: String,
    val durationMs: Long = 0,
    val album: String = "",
    val lyrics: String = "",
    val lyricsOffsetMs: Long = 0,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0,
)

data class ArtistGroup(val name: String, val tracks: List<Track>)
data class AlbumGroup(val name: String, val artist: String, val tracks: List<Track>)

data class PlaylistItem(val id: Long, val trackId: Long)
data class Playlist(val id: Long, val name: String, val items: List<PlaylistItem>)

data class Library(
    val tracks: List<Track> = emptyList(),
    val favoriteIds: Set<Long> = emptySet(),
    val playlists: List<Playlist> = emptyList(),
) {
    private val byId = tracks.associateBy { it.id }
    val favorites = tracks.filter { it.id in favoriteIds }

    val artists: List<ArtistGroup>
        get() = tracks
            .groupBy { it.artist.trim().ifEmpty { "未知艺人" } }
            .entries
            .sortedWith(compareBy<Map.Entry<String, List<Track>>> { it.key == "未知艺人" }.thenBy { it.key.lowercase() })
            .map { ArtistGroup(it.key, it.value) }

    val albums: List<AlbumGroup>
        get() = tracks
            .groupBy { it.album.trim().ifEmpty { "未知专辑" } }
            .entries
            .sortedWith(compareBy<Map.Entry<String, List<Track>>> { it.key == "未知专辑" }.thenBy { it.key.lowercase() })
            .map { entry ->
                val leadArtist = entry.value.firstOrNull { it.artist.isNotBlank() }?.artist ?: "未知艺人"
                AlbumGroup(entry.key, leadArtist, entry.value)
            }

    val recentlyPlayed: List<Track>
        get() = tracks.filter { it.lastPlayedAt > 0L }.sortedByDescending { it.lastPlayedAt }

    val mostPlayed: List<Track>
        get() = tracks.filter { it.playCount > 0 }.sortedWith(compareByDescending<Track> { it.playCount }.thenByDescending { it.lastPlayedAt })

    val totalDurationMs: Long
        get() = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }

    val totalPlays: Int
        get() = tracks.sumOf { it.playCount.coerceAtLeast(0) }

    fun track(id: Long): Track? = byId[id]

    /** Reject a stale selection as a whole so its start index cannot silently shift. */
    fun resolve(ids: List<Long>): List<Track>? = ids.map { byId[it] ?: return null }

    fun search(query: String): List<Track> {
        val words = query.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (words.isEmpty()) return tracks
        return tracks.filter { track ->
            words.all {
                track.title.contains(it, ignoreCase = true) ||
                    track.artist.contains(it, ignoreCase = true) ||
                    track.album.contains(it, ignoreCase = true) ||
                    track.filename.contains(it, ignoreCase = true)
            }
        }
    }

    fun canName(input: String, exceptId: Long? = null): Boolean {
        val name = input.trim()
        return name.length in 1..60 && playlists.none { it.id != exceptId && it.name.equals(name, true) }
    }

    fun sort(items: List<Track>, order: TrackSort): List<Track> = when (order) {
        TrackSort.Added -> items
        TrackSort.Title -> items.sortedWith(compareBy<Track> { it.title.lowercase() }.thenBy { it.id })
        TrackSort.Artist -> items.sortedWith(
            compareBy<Track> { it.artist.isBlank() }
                .thenBy { it.artist.lowercase() }
                .thenBy { it.title.lowercase() }
                .thenBy { it.id },
        )
        TrackSort.Duration -> items.sortedWith(compareByDescending<Track> { it.durationMs }.thenBy { it.id })
    }
}

sealed interface LibraryEdit {
    data class ToggleFavorite(val trackId: Long) : LibraryEdit
    data class BatchFavorite(val trackIds: List<Long>, val favorite: Boolean) : LibraryEdit
    data class DeleteTrack(val trackId: Long) : LibraryEdit
    data class UpdateTrackMeta(val trackId: Long, val title: String, val artist: String, val album: String) : LibraryEdit
    data class UpdateLyrics(val trackId: Long, val lyrics: String, val offsetMs: Long = 0L) : LibraryEdit
    data class UpdateLyricsOffset(val trackId: Long, val offsetMs: Long) : LibraryEdit
    data class Create(val name: String, val trackId: Long? = null, val trackIds: List<Long> = emptyList()) : LibraryEdit
    data class Rename(val listId: Long, val name: String) : LibraryEdit
    data class Delete(val listId: Long) : LibraryEdit
    data class Append(val listId: Long, val trackId: Long) : LibraryEdit
    data class BatchAppend(val listId: Long, val trackIds: List<Long>) : LibraryEdit
    data class Move(val listId: Long, val itemId: Long, val delta: Int) : LibraryEdit
    data class Remove(val listId: Long, val itemId: Long) : LibraryEdit
}
