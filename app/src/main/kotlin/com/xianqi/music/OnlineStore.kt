package com.xianqi.music

import android.content.SharedPreferences
import androidx.core.content.edit
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.OnlineShelf
import com.xianqi.music.ui.OnlineSong
import org.json.JSONArray
import org.json.JSONObject

internal class OnlineStore(private val prefs: SharedPreferences) {
    fun read(): OnlineShelf {
        val root = runCatching { JSONObject(prefs.getString("lists", "{}") ?: "{}") }.getOrNull() ?: return OnlineShelf()
        return OnlineShelf(
            root.keys().asSequence().associateWith { name ->
                val rows = root.optJSONArray(name) ?: JSONArray()
                (0 until rows.length()).mapNotNull { index ->
                    val row = rows.optJSONObject(index) ?: return@mapNotNull null
                    val source = MusicSource.entries.firstOrNull { it.name == row.optString("source") }
                        ?: return@mapNotNull null
                    val mirrorsArr = row.optJSONArray("mirrors")
                    val mirrors = buildList {
                        if (mirrorsArr != null) {
                            for (m in 0 until minOf(mirrorsArr.length(), 4)) {
                                val link = mirrorsArr.optString(m).trim()
                                if (link.isNotEmpty()) add(link)
                            }
                        }
                    }
                    OnlineSong(
                        row.optString("id"),
                        row.optString("title"),
                        row.optString("artist"),
                        source,
                        row.optString("art"),
                        row.optString("alias"),
                        mirrors,
                    )
                }
            },
        )
    }

    fun write(shelf: OnlineShelf) {
        val root = JSONObject()
        shelf.lists.forEach { (name, songs) ->
            val rows = JSONArray()
            songs.forEach { song ->
                rows.put(
                    JSONObject()
                        .put("source", song.source.name)
                        .put("id", song.id)
                        .put("title", song.title)
                        .put("artist", song.artist)
                        .put("art", song.artwork)
                        .put("alias", song.alias)
                        .apply {
                            if (song.artworkMirrors.isNotEmpty()) {
                                val arr = JSONArray()
                                song.artworkMirrors.forEach { arr.put(it) }
                                put("mirrors", arr)
                            }
                        },
                )
            }
            root.put(name, rows)
        }
        prefs.edit { putString("lists", root.toString()) }
    }

    fun readRecentQueries(): List<String> {
        val array = runCatching { JSONArray(prefs.getString("recent_queries", "[]") ?: "[]") }.getOrNull()
            ?: return emptyList()
        return (0 until array.length())
            .mapNotNull { idx -> array.optString(idx).trim().takeIf { it.isNotEmpty() } }
            .distinct()
            .take(10)
    }

    fun writeRecentQueries(queries: List<String>) {
        val array = JSONArray()
        queries.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(10)
            .forEach { array.put(it) }
        prefs.edit { putString("recent_queries", array.toString()) }
    }
}
