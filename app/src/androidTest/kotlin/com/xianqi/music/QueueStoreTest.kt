package com.xianqi.music

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.xianqi.music.library.LibraryEdit.*
import com.xianqi.music.player.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class QueueStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "library-test.db"

    @After fun cleanup() { context.deleteDatabase(name) }

    @Test fun migrateDuplicatesAndReplaceQueueWithSameLength() {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE queue_item (ordinal INTEGER PRIMARY KEY,id TEXT UNIQUE NOT NULL,title TEXT NOT NULL,uri TEXT NOT NULL)")
            db.execSQL("CREATE TABLE playback_snapshot (id INTEGER PRIMARY KEY CHECK(id=1),ordinal INTEGER NOT NULL,position_ms INTEGER NOT NULL CHECK(position_ms>=0))")
            db.execSQL("INSERT INTO queue_item VALUES (0,'one','A','content://local/a'),(1,'two','B','content://local/b'),(2,'three','A','content://local/a')")
            db.execSQL("INSERT INTO playback_snapshot VALUES(1,2,9969)")
            db.version = 1
        }
        QueueStore(context, name).use { store ->
            val snapshot = store.read()
            assertEquals(2, store.catalog().library.tracks.size)
            assertEquals(listOf("one", "two", "three"), snapshot.items.map { it.entry.id })
            assertEquals(2, snapshot.index)
            assertEquals(9969L, snapshot.positionMs)
            assertEquals(AppSettings(), store.readSettings())
            val reordered = listOf(snapshot.items[1], snapshot.items[0], snapshot.items[2])
            store.save(Snapshot(reordered, 0, 700))
            val duplicate = reordered[0].copy(entry = QueueEntry("one", "B"))
            assertTrue(runCatching { store.save(Snapshot(listOf(duplicate, reordered[1]), 1, 0)) }.isFailure)
        }
        QueueStore(context, name).use { store ->
            val saved = store.read()
            assertEquals(listOf("two", "one", "three"), saved.items.map { it.entry.id })
            assertEquals(700L, saved.positionMs)
        }
    }

    @Test fun editsSurviveReopenAndCascadeOnlyToOwnedItems() {
        QueueStore(context, name).use { store ->
            val file = Document("content://local/t", "a.mp3", "A", "歌手", 12000)
            store.importFiles(listOf(file, file))
            val id = store.catalog().library.tracks.single().id
            store.edit(ToggleFavorite(id))
            store.edit(Create(" New ", id))
            val list = store.catalog().library.playlists.single()
            store.edit(Append(list.id, id))
            store.edit(Rename(list.id, "测试"))
            val (first, second) = store.catalog().library.playlists.single().items
            store.edit(Move(list.id, second.id, -1))
            assertEquals(listOf(second, first), store.catalog().library.playlists.single().items)
            store.edit(Remove(list.id, first.id))
            assertEquals(second, store.catalog().library.playlists.single().items.single())
        }
        QueueStore(context, name).use { store ->
            val list = store.catalog().library.playlists.single()
            assertEquals("测试", list.name)
            store.edit(Delete(list.id))
            assertTrue(store.catalog().library.playlists.isEmpty())
            val track = store.catalog().library.favorites.single()
            store.edit(ToggleFavorite(track.id))
            assertTrue(store.catalog().library.favorites.isEmpty())
            assertEquals(track, store.catalog().library.tracks.single())
            store.readableDatabase.rawQuery("SELECT * FROM playlist_item", null).use { assertEquals(0, it.count) }
        }
    }

    @Test fun upgradeFromV2AndV3PreservesLibraryAndPersistsNewSettings() {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE playback_snapshot (id INTEGER PRIMARY KEY CHECK(id=1), ordinal INTEGER NOT NULL, position_ms INTEGER NOT NULL CHECK(position_ms>=0))")
            db.execSQL("CREATE TABLE track (id INTEGER PRIMARY KEY, uri TEXT NOT NULL UNIQUE, filename TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL DEFAULT '', duration_ms INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE queue_item (ordinal INTEGER PRIMARY KEY, id TEXT UNIQUE NOT NULL, track_id INTEGER NOT NULL REFERENCES track(id))")
            db.execSQL("CREATE TABLE favorite (track_id INTEGER PRIMARY KEY REFERENCES track(id))")
            db.execSQL("CREATE TABLE playlist (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK(length(trim(name)) BETWEEN 1 AND 60))")
            db.execSQL("CREATE TABLE playlist_item (item_id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER NOT NULL REFERENCES playlist(id) ON DELETE CASCADE, track_id INTEGER NOT NULL REFERENCES track(id), position INTEGER NOT NULL)")
            db.execSQL("INSERT INTO track VALUES (1, 'content://local/a', 'a.mp3', 'A', 'Artist', 12000)")
            db.execSQL("INSERT INTO favorite VALUES (1)")
            db.execSQL("INSERT INTO playlist VALUES (1, '精选')")
            db.execSQL("INSERT INTO playlist_item VALUES (1, 1, 1, 0)")
            db.execSQL("INSERT INTO queue_item VALUES (0, 'q1', 1)")
            db.execSQL("INSERT INTO playback_snapshot VALUES (1, 0, 4200)")
            db.version = 2
        }
        val expected = AppSettings(
            repeatMode = RepeatMode.One,
            shuffleEnabled = true,
            themeMode = ThemeMode.Dark,
            trackSort = TrackSort.Duration,
            playbackSpeed = 1.25f,
            skipSilence = true,
            eqPreset = EqPreset.Custom,
            customEqBands = listOf(4, 2, 0, -1, 3),
            bassBoostStrength = 600,
        )
        QueueStore(context, name).use { store ->
            assertEquals(1, store.catalog().library.tracks.size)
            assertEquals(1, store.catalog().library.favorites.size)
            assertEquals("精选", store.catalog().library.playlists.single().name)
            assertEquals(4200L, store.read().positionMs)
            store.saveSettings(expected)
            store.edit(UpdateTrackMeta(1, "月光", "林夏", "夜航"))
            store.edit(UpdateLyrics(1, "[00:01.00]第一句", 250L))
            store.recordPlay(1, 1000L)
            store.recordPlay(1, 2000L)
        }
        QueueStore(context, name).use { store ->
            assertEquals(expected, store.readSettings())
            val track = store.catalog().library.tracks.single()
            assertEquals("月光", track.title)
            assertEquals("林夏", track.artist)
            assertEquals("夜航", track.album)
            assertEquals("[00:01.00]第一句", track.lyrics)
            assertEquals(250L, track.lyricsOffsetMs)
            assertEquals(2, track.playCount)
            assertEquals(2000L, track.lastPlayedAt)
        }
    }

    @Test fun deleteTrackAndBatchOperationsStayConsistent() {
        QueueStore(context, name).use { store ->
            val a = Document("content://local/a", "a.mp3", "A", "", 12000)
            val b = Document("content://local/b", "b.mp3", "B", "", 19000)
            store.importFiles(listOf(a, b))
            val tracks = store.catalog().library.tracks
            val idA = tracks[0].id
            val idB = tracks[1].id
            store.edit(BatchFavorite(listOf(idA, idB), true))
            assertEquals(2, store.catalog().library.favorites.size)
            store.edit(Create("Mix"))
            val listId = store.catalog().library.playlists.single().id
            store.edit(BatchAppend(listId, listOf(idA, idB)))
            assertEquals(2, store.catalog().library.playlists.single().items.size)
            store.recordPlay(idA, 999L)
            val queue = listOf(
                LocalItem(QueueEntry("qa", "A"), android.net.Uri.parse("content://local/a"), idA),
                LocalItem(QueueEntry("qb", "B"), android.net.Uri.parse("content://local/b"), idB),
            )
            store.save(Snapshot(queue, 1, 5000))
            store.edit(DeleteTrack(idA))

            val catalog = store.catalog()
            assertEquals(listOf(idB), catalog.library.tracks.map { it.id })
            assertEquals(listOf(idB), catalog.library.favorites.map { it.id })
            assertEquals(listOf(idB), catalog.library.playlists.single().items.map { it.trackId })
            val snapshot = store.read()
            assertEquals(listOf("qb"), snapshot.items.map { it.entry.id })
            assertEquals(0, snapshot.index)
            assertEquals(5000L, snapshot.positionMs)

            store.readableDatabase.rawQuery("SELECT * FROM play_history", null).use { assertEquals(0, it.count) }
            store.clearQueue()
            assertTrue(store.read().items.isEmpty())
        }
    }
}
