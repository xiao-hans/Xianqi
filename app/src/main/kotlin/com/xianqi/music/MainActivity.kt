package com.xianqi.music

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.view.WindowCompat
import com.xianqi.music.library.LibraryEdit
import com.xianqi.music.player.EqPreset
import com.xianqi.music.player.RepeatMode
import com.xianqi.music.player.SleepTimerOption
import com.xianqi.music.player.ThemeMode
import com.xianqi.music.player.TrackSort
import com.xianqi.music.ui.LibraryActions
import com.xianqi.music.ui.OnlineActions
import com.xianqi.music.ui.OnlineSong
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.LibraryScreen
import com.xianqi.music.ui.LibraryState
import com.xianqi.music.ui.useLightSystemBarIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity(), LibraryActions, OnlineActions {
    private val openExternalUri: (Uri) -> Unit = { uri ->
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(this, "请安装浏览器或 YouTube Music", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    override fun configure(source: MusicSource, endpoint: String?) { controls?.configure(source, endpoint) }
    override fun loadDiscover(force: Boolean) { controls?.loadDiscover(force) }
    override fun loadChart(chart: com.xianqi.music.ui.Chart) { controls?.loadChart(chart) }
    override fun updateOnlineQuery(query: String) { controls?.updateOnlineQuery(query) }
    override fun searchOnline(queryOverride: String?) { controls?.searchOnline(queryOverride) }
    override fun clearRecentQueries() { controls?.clearRecentQueries() }
    override fun playOnlineQueue(songs: List<OnlineSong>, startIndex: Int) { controls?.playOnlineQueue(songs, startIndex, openExternalUri) }
    override fun shuffleOnlineQueue(songs: List<OnlineSong>) { controls?.shuffleOnlineQueue(songs, openExternalUri) }
    override fun replaceWithAlternative(song: OnlineSong) { controls?.replaceWithAlternative(song) }
    override fun cachedThumbnail(song: OnlineSong) = controls?.cachedThumbnail(song)
    override suspend fun thumbnail(song: OnlineSong) = controls?.thumbnail(song)
    override fun choosePlaylist(song: OnlineSong?) { controls?.choosePlaylist(song) }
    override fun createOnlinePlaylist(name: String) { controls?.createOnlinePlaylist(name) }
    override fun deleteOnlinePlaylist(name: String) { controls?.deleteOnlinePlaylist(name) }
    override fun saveSong(song: OnlineSong, name: String, remove: Boolean) { controls?.saveSong(song, name, remove) }
    override fun alternatives() { controls?.alternatives() }
    override fun dismissAlternatives() { controls?.dismissAlternatives() }

    private var controls by mutableStateOf<PlaybackService.Controls?>(null)
    private var pending = emptyList<Uri>()
    private var pendingLyricsTrackId: Long? = null
    private val bitmapCache = LruCache<String, ImageBitmap>(96)
    private val missingCovers = LruCache<String, Boolean>(64)
    private val coverVersions = mutableStateMapOf<String, Int>()
    private val coverInFlight = mutableSetOf<String>()
    private val coverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val backEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            backEvents.tryEmit(Unit)
        }
    }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        val target = controls
        if (target == null) pending = it else target.add(it)
    }

    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) controls?.importFolder(uri)
    }

    private val lyricsPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val trackId = pendingLyricsTrackId
        pendingLyricsTrackId = null
        if (uri != null && trackId != null) controls?.importLyrics(trackId, uri)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val target = binder as PlaybackService.Controls
            controls = target
            target.add(pending)
            pending = emptyList()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            controls = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, backCallback)
        bindService(
            Intent(this, PlaybackService::class.java).setAction(PlaybackService.LOCAL),
            connection,
            BIND_AUTO_CREATE,
        )
        setContent {
            val state = controls?.state?.collectAsState()?.value ?: LibraryState(notice = "正在连接播放服务…")
            var nowPlaying by remember { mutableStateOf(false) }
            val isDark = when (state.settings.themeMode) {
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                ThemeMode.System ->
                    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }
            val lightSystemBarIcons = useLightSystemBarIcons(isDark, nowPlaying)
            LaunchedEffect(lightSystemBarIcons) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = lightSystemBarIcons
                controller.isAppearanceLightNavigationBars = lightSystemBarIcons
            }
            val onCanPopChanged = remember { { canPop: Boolean -> backCallback.isEnabled = canPop } }
            val coverBitmap = remember { { trackId: Long -> loadCoverBitmap(trackId) } }
            val onNowPlayingChanged = remember { { visible: Boolean -> nowPlaying = visible } }
            LibraryScreen(
                state = state,
                actions = this,
                backEvents = backEvents,
                onCanPopChanged = onCanPopChanged,
                coverBitmap = coverBitmap,
                onNowPlayingChanged = onNowPlayingChanged,
                positionMsFlow = controls?.positionMs,
            )
        }
    }

    private fun loadCoverBitmap(trackId: Long): ImageBitmap? {
        val path = controls?.coverPathFor(trackId) ?: return null
        coverVersions[path]
        bitmapCache.get(path)?.let { return it }
        if (missingCovers.get(path) != null) return null
        val shouldLoad = synchronized(coverInFlight) { coverInFlight.add(path) }
        if (shouldLoad) {
            coverScope.launch {
                try {
                    val decoded = try {
                        decodeCoverSampled(path, maxSizePx = 512)
                    } catch (_: OutOfMemoryError) {
                        return@launch
                    } catch (_: RuntimeException) {
                        null
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (decoded != null) {
                            missingCovers.remove(path)
                            bitmapCache.put(path, decoded)
                            coverVersions[path] = (coverVersions[path] ?: 0) + 1
                            if (coverVersions.size > 96) {
                                val retained = bitmapCache.snapshot().keys
                                val stale = coverVersions.keys.filter { it !in retained }
                                stale.forEach { coverVersions.remove(it) }
                            }
                        } else {
                            missingCovers.put(path, true)
                        }
                    }
                } finally {
                    synchronized(coverInFlight) {
                        coverInFlight.remove(path)
                    }
                }
            }
        }
        return null
    }

    private fun decodeCoverSampled(path: String, maxSizePx: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > maxSizePx) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeFile(path, options)?.asImageBitmap()
    }

    override fun importAudio() = picker.launch(arrayOf("audio/*"))
    override fun importFolder() = folderPicker.launch(null)
    override fun importLyrics(trackId: Long) {
        pendingLyricsTrackId = trackId
        lyricsPicker.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
    }
    override fun search(query: String) { controls?.search(query) }
    override fun playTracks(trackIds: List<Long>, startIndex: Int) { controls?.playTracks(trackIds, startIndex) }
    override fun shufflePlayLibrary() { controls?.shufflePlayAll() }
    override fun playNext(trackId: Long) { controls?.playNext(trackId) }
    override fun enqueue(trackId: Long) { controls?.enqueue(trackId) }
    override fun removeFromQueue(index: Int) { controls?.removeFromQueue(index) }
    override fun clearQueue() { controls?.clearQueue() }
    override fun selectQueue(index: Int) { controls?.selectQueue(index) }
    override fun seek(positionMs: Long) { controls?.seek(positionMs) }
    override fun toggle() { controls?.toggle() }
    override fun cycleRepeatMode() { controls?.cycleRepeatMode() }
    override fun setRepeatMode(mode: RepeatMode) { controls?.setRepeatMode(mode) }
    override fun toggleShuffle() { controls?.toggleShuffle() }
    override fun setPlaybackSpeed(speed: Float) { controls?.setPlaybackSpeed(speed) }
    override fun toggleSkipSilence() { controls?.toggleSkipSilence() }
    override fun setEqPreset(preset: EqPreset) { controls?.setEqPreset(preset) }
    override fun setCustomEqBand(bandIndex: Int, db: Int) { controls?.setCustomEqBand(bandIndex, db) }
    override fun setBassBoost(strength: Int) { controls?.setBassBoost(strength) }
    override fun setThemeMode(mode: ThemeMode) { controls?.setThemeMode(mode) }
    override fun setThemeAccent(accent: String) { controls?.setThemeAccent(accent) }
    override fun setTrackSort(sort: TrackSort) { controls?.setTrackSort(sort) }
    override fun setSleepTimer(option: SleepTimerOption) { controls?.setSleepTimer(option) }
    override fun verifyLibraryFiles() { controls?.verifyLibraryFiles() }
    override fun clearNotice() { controls?.clearNotice() }
    override fun edit(edit: LibraryEdit) { controls?.edit(edit) }

    override fun onDestroy() {
        coverScope.cancel()
        unbindService(connection)
        super.onDestroy()
    }
}
