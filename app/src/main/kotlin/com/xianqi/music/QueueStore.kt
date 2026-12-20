package com.xianqi.music

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import androidx.core.database.sqlite.transaction
import androidx.core.net.toUri
import com.xianqi.music.library.*
import com.xianqi.music.library.LibraryEdit.*
import com.xianqi.music.player.*

internal sealed interface PlaybackItem {
    val entry: QueueEntry
    val uri: Uri
    val trackId: Long?
}

internal data class LocalItem(
    override val entry: QueueEntry,
    override val uri: Uri,
    override val trackId: Long,
) : PlaybackItem {
    init { require(uri.scheme == "content") }
}

internal data class Snapshot(val items: List<LocalItem>, val index: Int, val positionMs: Long)
internal data class Catalog(val library: Library, val locations: Map<Long, Uri>)

/** Only the service's serial IO executor accesses this helper. */
internal class QueueStore(context: Context, name: String = "playback.db") :
    SQLiteOpenHelper(context, name, null, 4) {

    private var savedItems: List<LocalItem>? = null

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE playback_snapshot (id INTEGER PRIMARY KEY CHECK(id=1), " +
                "ordinal INTEGER NOT NULL, position_ms INTEGER NOT NULL CHECK(position_ms>=0))",
        )
        createLibrary(db)
        createSettings(db)
        createHistory(db)
    }

    private fun createLibrary(db: SQLiteDatabase) {
        // Local SAF is the only durable source. Its document URI identifies a recording, never a queue slot.
        db.execSQL(
            """CREATE TABLE track (
            id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE, filename TEXT NOT NULL,
            title TEXT NOT NULL, artist TEXT NOT NULL DEFAULT '', duration_ms INTEGER NOT NULL DEFAULT 0,
            album TEXT NOT NULL DEFAULT '', lyrics TEXT NOT NULL DEFAULT '',
            lyrics_offset_ms INTEGER NOT NULL DEFAULT 0, play_count INTEGER NOT NULL DEFAULT 0,
            last_played_at INTEGER NOT NULL DEFAULT 0)""",
        )
        db.execSQL(
            """CREATE TABLE queue_item (ordinal INTEGER PRIMARY KEY, id TEXT UNIQUE NOT NULL,
            track_id INTEGER NOT NULL REFERENCES track(id))""",
        )
        db.execSQL("CREATE TABLE favorite (track_id INTEGER PRIMARY KEY REFERENCES track(id))")
        db.execSQL(
            """CREATE TABLE playlist (id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK(length(trim(name)) BETWEEN 1 AND 60))""",
        )
        db.execSQL(
            """CREATE TABLE playlist_item (item_id INTEGER PRIMARY KEY AUTOINCREMENT,
            playlist_id INTEGER NOT NULL REFERENCES playlist(id) ON DELETE CASCADE,
            track_id INTEGER NOT NULL REFERENCES track(id), position INTEGER NOT NULL)""",
        )
        db.execSQL("CREATE INDEX playlist_order ON playlist_item(playlist_id,position,item_id)")
    }

    private fun createSettings(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS app_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
    }

    private fun createHistory(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS play_history (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            track_id INTEGER NOT NULL REFERENCES track(id) ON DELETE CASCADE,
            played_at INTEGER NOT NULL)""",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS play_history_recent ON play_history(played_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion in 1..3 && newVersion == 4)
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE queue_item RENAME TO old_queue")
            createLibrary(db)
            db.execSQL(
                """INSERT OR IGNORE INTO track(uri,filename,title)
                SELECT uri,title,title FROM old_queue ORDER BY ordinal""",
            )
            db.execSQL(
                """INSERT INTO queue_item SELECT q.ordinal,q.id,t.id
                FROM old_queue q JOIN track t ON q.uri=t.uri""",
            )
            db.execSQL("DROP TABLE old_queue")
        }
        if (oldVersion < 3) {
            createSettings(db)
        }
        if (oldVersion < 4) {
            val cols = db.rows("PRAGMA table_info(track)") { getString(1) }.toSet()
            if ("album" !in cols) db.execSQL("ALTER TABLE track ADD COLUMN album TEXT NOT NULL DEFAULT ''")
            if ("lyrics" !in cols) db.execSQL("ALTER TABLE track ADD COLUMN lyrics TEXT NOT NULL DEFAULT ''")
            if ("lyrics_offset_ms" !in cols) {
                db.execSQL("ALTER TABLE track ADD COLUMN lyrics_offset_ms INTEGER NOT NULL DEFAULT 0")
            }
            if ("play_count" !in cols) db.execSQL("ALTER TABLE track ADD COLUMN play_count INTEGER NOT NULL DEFAULT 0")
            if ("last_played_at" !in cols) {
                db.execSQL("ALTER TABLE track ADD COLUMN last_played_at INTEGER NOT NULL DEFAULT 0")
            }
            createHistory(db)
        }
    }

    fun importFiles(files: List<Document>) {
        writableDatabase.transaction {
            for (file in files) {
                val existing = rawQuery(
                    "SELECT id, title, artist, album, lyrics, duration_ms FROM track WHERE uri=?",
                    arrayOf(file.uri),
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        arrayOf(
                            cursor.getLong(0).toString(),
                            cursor.getString(1),
                            cursor.getString(2),
                            cursor.getString(3),
                            cursor.getString(4),
                            cursor.getLong(5).toString(),
                        )
                    } else null
                }
                if (existing == null) {
                    val values = ContentValues().apply {
                        put("uri", file.uri)
                        put("filename", file.filename)
                        put("title", file.title)
                        put("artist", file.artist)
                        put("album", file.album)
                        put("lyrics", file.lyrics)
                        put("duration_ms", file.durationMs)
                    }
                    insertOrThrow("track", null, values)
                } else {
                    val values = ContentValues().apply {
                        put("filename", file.filename)
                        put("title", existing[1].ifBlank { file.title })
                        put("artist", existing[2].ifBlank { file.artist })
                        put("album", existing[3].ifBlank { file.album })
                        put("lyrics", file.lyrics.ifBlank { existing[4] })
                        val oldDuration = existing[5].toLongOrNull() ?: 0L
                        put("duration_ms", if (file.durationMs > 0L) file.durationMs else oldDuration)
                    }
                    update("track", values, "uri=?", arrayOf(file.uri))
                }
            }
        }
    }

    fun catalog(): Catalog {
        val db = readableDatabase
        val locations = mutableMapOf<Long, Uri>()
        val tracks = db.rows(
            "SELECT id,title,artist,filename,duration_ms,album,lyrics,lyrics_offset_ms,play_count,last_played_at,uri " +
                "FROM track ORDER BY id",
        ) {
            locations[getLong(0)] = getString(10).toUri()
            Track(
                id = getLong(0),
                title = getString(1),
                artist = getString(2),
                filename = getString(3),
                durationMs = getLong(4),
                album = getString(5),
                lyrics = getString(6),
                lyricsOffsetMs = getLong(7),
                playCount = getInt(8),
                lastPlayedAt = getLong(9),
            )
        }
        val favorites = db.rows("SELECT track_id FROM favorite") { getLong(0) }.toSet()
        val items = db.rows("SELECT playlist_id,item_id,track_id FROM playlist_item ORDER BY playlist_id,position,item_id") {
            getLong(0) to PlaylistItem(getLong(1), getLong(2))
        }.groupBy({ it.first }, { it.second })
        val lists = db.rows("SELECT id,name FROM playlist ORDER BY id DESC") {
            Playlist(getLong(0), getString(1), items[getLong(0)].orEmpty())
        }
        return Catalog(Library(tracks, favorites, lists), locations)
    }

    fun edit(edit: LibraryEdit) {
        writableDatabase.transaction {
            when (edit) {
                is ToggleFavorite -> if (delete("favorite", "track_id=?", arrayOf(edit.trackId.toString())) == 0) {
                    execSQL("INSERT INTO favorite VALUES(?)", arrayOf(edit.trackId))
                }
                is BatchFavorite -> {
                    edit.trackIds.distinct().forEach { id ->
                        if (edit.favorite) {
                            execSQL("INSERT OR IGNORE INTO favorite VALUES(?)", arrayOf(id))
                        } else {
                            delete("favorite", "track_id=?", arrayOf(id.toString()))
                        }
                    }
                }
                is DeleteTrack -> deleteTrack(edit.trackId)
                is UpdateTrackMeta -> {
                    val values = ContentValues().apply {
                        put("title", edit.title.trim())
                        put("artist", edit.artist.trim())
                        put("album", edit.album.trim())
                    }
                    require(values.getAsString("title").isNotBlank())
                    update("track", values, "id=?", arrayOf(edit.trackId.toString()))
                }
                is UpdateLyrics -> {
                    val values = ContentValues().apply {
                        put("lyrics", edit.lyrics)
                        put("lyrics_offset_ms", edit.offsetMs)
                    }
                    update("track", values, "id=?", arrayOf(edit.trackId.toString()))
                }
                is UpdateLyricsOffset -> {
                    val values = ContentValues().apply { put("lyrics_offset_ms", edit.offsetMs) }
                    update("track", values, "id=?", arrayOf(edit.trackId.toString()))
                }
                is Create -> {
                    val listId = insertOrThrow("playlist", null, ContentValues().apply { put("name", edit.name.trim()) })
                    edit.trackId?.let { appendItem(listId, it) }
                    edit.trackIds.forEach { appendItem(listId, it) }
                }
                is Rename -> execSQL("UPDATE playlist SET name=? WHERE id=?", arrayOf<Any>(edit.name.trim(), edit.listId))
                is Delete -> execSQL("DELETE FROM playlist WHERE id=?", arrayOf(edit.listId))
                is Append -> appendItem(edit.listId, edit.trackId)
                is BatchAppend -> edit.trackIds.forEach { appendItem(edit.listId, it) }
                is Remove -> execSQL(
                    "DELETE FROM playlist_item WHERE playlist_id=? AND item_id=?",
                    arrayOf(edit.listId, edit.itemId),
                )
                is Move -> moveItem(edit)
            }
        }
    }

    fun recordPlay(trackId: Long, playedAtMs: Long) {
        writableDatabase.transaction {
            execSQL(
                "UPDATE track SET play_count = play_count + 1, last_played_at = ? WHERE id = ?",
                arrayOf<Any>(playedAtMs, trackId),
            )
            execSQL(
                "INSERT INTO play_history(track_id, played_at) VALUES(?, ?)",
                arrayOf<Any>(trackId, playedAtMs),
            )
            execSQL(
                """DELETE FROM play_history WHERE id NOT IN (
                SELECT id FROM play_history ORDER BY played_at DESC, id DESC LIMIT 200)""",
            )
        }
    }

    private fun SQLiteDatabase.deleteTrack(trackId: Long) {
        val args = arrayOf(trackId.toString())
        val existingQueue = rows("SELECT ordinal, id, track_id FROM queue_item ORDER BY ordinal") {
            Triple(getInt(0), getString(1), getLong(2))
        }
        val oldSnapshot = rawQuery("SELECT ordinal, position_ms FROM playback_snapshot WHERE id=1", null).use {
            if (it.moveToFirst()) it.getInt(0) to it.getLong(1) else null
        }

        delete("favorite", "track_id=?", args)
        delete("playlist_item", "track_id=?", args)
        delete("play_history", "track_id=?", args)
        val removedFromQueue = delete("queue_item", "track_id=?", args)
        delete("track", "id=?", args)

        if (removedFromQueue > 0) {
            val remaining = existingQueue.filter { it.third != trackId }
            delete("queue_item", null, null)
            remaining.forEachIndexed { newOrdinal, row ->
                execSQL("INSERT INTO queue_item VALUES(?,?,?)", arrayOf<Any>(newOrdinal, row.second, row.third))
            }
            if (remaining.isEmpty()) {
                delete("playback_snapshot", null, null)
            } else if (oldSnapshot != null) {
                val (oldOrdinal, oldPos) = oldSnapshot
                val oldEntryRemoved = existingQueue.getOrNull(oldOrdinal)?.third == trackId
                val removedBefore = existingQueue.count { it.first < oldOrdinal && it.third == trackId }
                val newOrdinal = (oldOrdinal - removedBefore).coerceIn(0, remaining.lastIndex)
                val newPos = if (oldEntryRemoved) 0L else oldPos
                execSQL("INSERT OR REPLACE INTO playback_snapshot VALUES(1,?,?)", arrayOf<Any>(newOrdinal, newPos))
            } else {
                execSQL("INSERT OR REPLACE INTO playback_snapshot VALUES(1,0,0)")
            }
            savedItems = null
        }
    }

    private fun SQLiteDatabase.appendItem(listId: Long, trackId: Long) {
        execSQL(
            """INSERT INTO playlist_item(playlist_id,track_id,position)
            SELECT ?,?,coalesce(max(position),-1)+1 FROM playlist_item WHERE playlist_id=?""",
            arrayOf(listId, trackId, listId),
        )
    }

    private fun SQLiteDatabase.moveItem(move: Move) {
        require(move.delta == 1 || move.delta == -1)
        val ordered = rows(
            "SELECT item_id,position FROM playlist_item WHERE playlist_id=? ORDER BY position,item_id",
            arrayOf(move.listId.toString()),
        ) { getLong(0) to getLong(1) }
        val index = ordered.indexOfFirst { it.first == move.itemId }
        if (index < 0) return
        val neighbor = ordered.getOrNull(index + move.delta) ?: return
        val sql = "UPDATE playlist_item SET position=? WHERE item_id=?"
        execSQL(sql, arrayOf(neighbor.second, move.itemId))
        execSQL(sql, arrayOf(ordered[index].second, neighbor.first))
    }

    fun readSettings(): AppSettings {
        val map = readableDatabase.rows("SELECT key, value FROM app_settings") {
            getString(0) to getString(1)
        }.toMap()
        val bands = map[KEY_EQ_BANDS]
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0, 0, 0, 0, 0)
        return AppSettings(
            repeatMode = enumOrDefault(map[KEY_REPEAT], RepeatMode.Off),
            shuffleEnabled = map[KEY_SHUFFLE]?.toBooleanStrictOrNull() ?: false,
            themeMode = enumOrDefault(map[KEY_THEME], ThemeMode.Light),
            themeAccent = map[KEY_ACCENT]?.takeIf { it.isNotBlank() } ?: "emerald",
            trackSort = enumOrDefault(map[KEY_SORT], TrackSort.Added),
            playbackSpeed = map[KEY_SPEED]?.toFloatOrNull()?.takeIf { it in SupportedPlaybackSpeeds } ?: 1.0f,
            skipSilence = map[KEY_SKIP_SILENCE]?.toBooleanStrictOrNull() ?: false,
            eqPreset = enumOrDefault(map[KEY_EQ_PRESET], EqPreset.Flat),
            customEqBands = bands,
            bassBoostStrength = map[KEY_BASS_BOOST]?.toIntOrNull()?.coerceIn(0, 1000) ?: 0,
        )
    }

    fun saveSettings(settings: AppSettings) {
        writableDatabase.transaction {
            putSetting(KEY_REPEAT, settings.repeatMode.name)
            putSetting(KEY_SHUFFLE, settings.shuffleEnabled.toString())
            putSetting(KEY_THEME, settings.themeMode.name)
            putSetting(KEY_ACCENT, settings.themeAccent)
            putSetting(KEY_SORT, settings.trackSort.name)
            putSetting(KEY_SPEED, settings.playbackSpeed.toString())
            putSetting(KEY_SKIP_SILENCE, settings.skipSilence.toString())
            putSetting(KEY_EQ_PRESET, settings.eqPreset.name)
            putSetting(KEY_EQ_BANDS, settings.customEqBands.joinToString(","))
            putSetting(KEY_BASS_BOOST, settings.bassBoostStrength.toString())
        }
    }

    private fun SQLiteDatabase.putSetting(key: String, value: String) {
        execSQL("INSERT OR REPLACE INTO app_settings(key, value) VALUES(?,?)", arrayOf(key, value))
    }

    fun read(): Snapshot {
        val db = readableDatabase
        val items = db.rows(
            """SELECT q.id,t.title,t.uri,t.id FROM queue_item q
            JOIN track t ON q.track_id=t.id ORDER BY q.ordinal""",
        ) {
            LocalItem(QueueEntry(getString(0), getString(1)), getString(2).toUri(), getLong(3))
        }
        savedItems = items
        if (items.isEmpty()) return Snapshot(emptyList(), 0, 0)
        return db.rawQuery("SELECT ordinal,position_ms FROM playback_snapshot WHERE id=1", null).use {
            if (!it.moveToFirst()) Snapshot(items, 0, 0)
            else Snapshot(
                items,
                clampRestoredQueueIndex(items.size, it.getInt(0)),
                it.getLong(1).coerceAtLeast(0L),
            )
        }
    }

    fun save(snapshot: Snapshot) {
        if (snapshot.items.isEmpty()) {
            clearQueue()
            return
        }
        require(snapshot.index in snapshot.items.indices)
        writableDatabase.transaction {
            // A queue replacement can retain its length. Progress ticks reuse the same immutable list.
            if (snapshot.items !== savedItems) {
                delete("queue_item", null, null)
                snapshot.items.forEachIndexed { index, item ->
                    execSQL("INSERT INTO queue_item VALUES(?,?,?)", arrayOf<Any>(index, item.entry.id, item.trackId))
                }
            }
            execSQL(
                "INSERT OR REPLACE INTO playback_snapshot VALUES(1,?,?)",
                arrayOf<Any>(snapshot.index, snapshot.positionMs),
            )
        }
        savedItems = snapshot.items
    }

    fun clearQueue() {
        writableDatabase.transaction {
            delete("queue_item", null, null)
            delete("playback_snapshot", null, null)
        }
        savedItems = emptyList()
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(raw: String?, fallback: E): E =
        raw?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: fallback

    private fun <T> SQLiteDatabase.rows(sql: String, args: Array<String>? = null, row: Cursor.() -> T): List<T> =
        rawQuery(sql, args).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.row()) } }

    companion object {
        private const val KEY_REPEAT = "repeat_mode"
        private const val KEY_SHUFFLE = "shuffle_enabled"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_ACCENT = "theme_accent"
        private const val KEY_SORT = "track_sort"
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_SKIP_SILENCE = "skip_silence"
        private const val KEY_EQ_PRESET = "eq_preset"
        private const val KEY_EQ_BANDS = "eq_bands"
        private const val KEY_BASS_BOOST = "bass_boost"
    }
}
