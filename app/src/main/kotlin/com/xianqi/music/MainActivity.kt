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
import com.xianqi.music.ui.LibraryScreen
import com.xianqi.music.ui.LibraryState
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity(), LibraryActions {
    private var controls by mutableStateOf<PlaybackService.Controls?>(null)
    private var pending = emptyList<Uri>()
    private var pendingLyricsTrackId: Long? = null
    private val bitmapCache = LruCache<String, ImageBitmap>(32)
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
            val isDark = when (state.settings.themeMode) {
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                ThemeMode.System ->
                    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }
            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
            LibraryScreen(
                state = state,
                actions = this,
                backEvents = backEvents,
                onCanPopChanged = { backCallback.isEnabled = it },
                coverBitmap = { trackId -> loadCoverBitmap(trackId) },
            )
        }
    }

    private fun loadCoverBitmap(trackId: Long): ImageBitmap? {
        val path = controls?.coverPathFor(trackId) ?: return null
        bitmapCache.get(path)?.let { return it }
        return try {
            val decoded = BitmapFactory.decodeFile(path)?.asImageBitmap() ?: return null
            bitmapCache.put(path, decoded)
            decoded
        } catch (_: RuntimeException) {
            null
        }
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
        unbindService(connection)
        super.onDestroy()
    }
}
