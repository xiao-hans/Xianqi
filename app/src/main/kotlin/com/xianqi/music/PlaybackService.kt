package com.xianqi.music

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.xianqi.music.library.LibraryEdit
import com.xianqi.music.player.EqPreset
import com.xianqi.music.player.RepeatMode
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.player.TrackSort
import com.xianqi.music.ui.Chart
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.OnlineSong
import kotlinx.coroutines.flow.StateFlow

/** Thin MediaSessionService host bound to the process-wide PlaybackEngine and PlayerSingleton. */
@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var engine: PlaybackEngine
    private lateinit var session: MediaSession
    private lateinit var localBinder: Controls

    class Controls internal constructor(private val engine: PlaybackEngine) : Binder() {
        val state = engine.state
        val positionMs: StateFlow<Long> get() = engine.positionMs

        fun coverPathFor(trackId: Long): String? = engine.coverPathFor(trackId)
        fun add(uris: List<Uri>) = engine.add(uris)
        fun importFolder(treeUri: Uri) = engine.importFolder(treeUri)
        fun importLyrics(trackId: Long, uri: Uri) = engine.importLyrics(trackId, uri)
        fun search(query: String) = engine.search(query)
        fun edit(edit: LibraryEdit) = engine.edit(edit)
        fun configure(source: MusicSource, endpoint: String?) = engine.configure(source, endpoint)
        fun loadDiscover(force: Boolean) = engine.loadDiscover(force)
        fun loadChart(chart: Chart) = engine.loadChart(chart)
        fun updateOnlineQuery(query: String) = engine.updateOnlineQuery(query)
        fun clearRecentQueries() = engine.clearRecentQueries()
        fun searchOnline(queryOverride: String?) = engine.searchOnline(queryOverride)
        fun cachedThumbnail(song: OnlineSong) = engine.cachedThumbnail(song)
        suspend fun thumbnail(song: OnlineSong) = engine.thumbnail(song)
        fun choosePlaylist(song: OnlineSong?) = engine.choosePlaylist(song)
        fun createOnlinePlaylist(name: String) = engine.createOnlinePlaylist(name)
        fun deleteOnlinePlaylist(name: String) = engine.deleteOnlinePlaylist(name)
        fun saveSong(song: OnlineSong, name: String, remove: Boolean) = engine.saveSong(song, name, remove)
        fun alternatives() = engine.alternatives()
        fun dismissAlternatives() = engine.dismissAlternatives()
        fun playOnlineQueue(songs: List<OnlineSong>, startIndex: Int, openExternal: (Uri) -> Unit) =
            engine.playOnlineQueue(songs, startIndex, openExternal)
        fun shuffleOnlineQueue(songs: List<OnlineSong>, openExternal: (Uri) -> Unit) =
            engine.shuffleOnlineQueue(songs, openExternal)
        fun replaceWithAlternative(song: OnlineSong) = engine.replaceWithAlternative(song)
        fun playTracks(trackIds: List<Long>, startIndex: Int) = engine.playTracks(trackIds, startIndex)
        fun shufflePlayAll() = engine.shufflePlayAll()
        fun playNext(trackId: Long) = engine.playNext(trackId)
        fun enqueue(trackId: Long) = engine.enqueue(trackId)
        fun removeFromQueue(index: Int) = engine.removeFromQueue(index)
        fun clearQueue() = engine.clearQueue()
        fun selectQueue(index: Int) = engine.selectQueue(index)
        fun toggle() = engine.toggle()
        fun seek(positionMs: Long) = engine.seek(positionMs)
        fun cycleRepeatMode() = engine.cycleRepeatMode()
        fun setRepeatMode(mode: RepeatMode) = engine.setRepeatMode(mode)
        fun toggleShuffle() = engine.toggleShuffle()
        fun setPlaybackSpeed(speed: Float) = engine.setPlaybackSpeed(speed)
        fun toggleSkipSilence() = engine.toggleSkipSilence()
        fun setEqPreset(preset: EqPreset) = engine.setEqPreset(preset)
        fun setCustomEqBand(bandIndex: Int, db: Int) = engine.setCustomEqBand(bandIndex, db)
        fun setBassBoost(strength: Int) = engine.setBassBoost(strength)
        fun setThemeMode(mode: ThemeMode) = engine.setThemeMode(mode)
        fun setThemeAccent(accent: String) = engine.setThemeAccent(accent)
        fun setTrackSort(sort: TrackSort) = engine.setTrackSort(sort)
        fun setSleepTimer(option: SleepTimerOption) = engine.setSleepTimer(option)
        fun verifyLibraryFiles() = engine.verifyLibraryFiles()
        fun clearNotice() = engine.clearNotice()
    }

    override fun onBind(intent: Intent?): IBinder? =
        if (intent?.action == LOCAL) localBinder else super.onBind(intent)

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onCreate() {
        super.onCreate()
        engine = PlaybackEngine.getInstance(applicationContext)
        localBinder = Controls(engine)
        activeSession?.let { old ->
            removeSession(old)
            old.release()
            activeSession = null
        }
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val launchPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, engine.player)
            .setId(SESSION_ID)
            .setSessionActivity(launchPendingIntent)
            .build()
        activeSession = session
        addSession(session)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!engine.isPlayingNow()) {
            engine.save()
            stopSelf()
        }
    }

    override fun onDestroy() {
        engine.save()
        removeSession(session)
        session.release()
        if (activeSession === session) {
            activeSession = null
        }
        super.onDestroy()
    }

    companion object {
        const val LOCAL = "com.xianqi.music.LOCAL"
        private const val SESSION_ID = "xianqi_playback_session"
        @Volatile private var activeSession: MediaSession? = null
    }
}
