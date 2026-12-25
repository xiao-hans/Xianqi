package com.xianqi.music.ui

import androidx.compose.runtime.*
import com.xianqi.music.library.Library
import com.xianqi.music.library.LibraryEdit
import com.xianqi.music.library.Track
import com.xianqi.music.player.*
import kotlinx.coroutines.flow.StateFlow

val LocalPlaybackPositionMs = compositionLocalOf<StateFlow<Long>?> { null }

@Composable
internal fun rememberPlaybackPositionMs(fallbackMs: Long): State<Long> {
    val flow = LocalPlaybackPositionMs.current
    return if (flow != null) flow.collectAsState() else rememberUpdatedState(fallbackMs)
}

@Immutable
data class LibraryState(
    val online: OnlineState = OnlineState(),
    val library: Library = Library(),
    val query: String = "",
    val results: List<Track> = emptyList(),
    val entries: List<QueueEntry> = emptyList(),
    val index: Int = 0,
    val currentTrackId: Long? = null,
    val stage: Stage = Stage.Idle,
    val playRequested: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val settings: AppSettings = AppSettings(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val missingTrackIds: Set<Long> = emptySet(),
    val appVersion: String = "0.4.0",
    val notice: String? = null,
    val ready: Boolean = false,
)

fun useLightSystemBarIcons(isDarkTheme: Boolean, nowPlayingVisible: Boolean): Boolean =
    !isDarkTheme && !nowPlayingVisible

interface LibraryActions {
    fun importAudio()
    fun importFolder()
    fun importLyrics(trackId: Long)
    fun search(query: String)
    fun playTracks(trackIds: List<Long>, startIndex: Int)
    fun shufflePlayLibrary()
    fun playNext(trackId: Long)
    fun enqueue(trackId: Long)
    fun removeFromQueue(index: Int)
    fun clearQueue()
    fun selectQueue(index: Int)
    fun toggle()
    fun seek(positionMs: Long)
    fun cycleRepeatMode()
    fun setRepeatMode(mode: RepeatMode)
    fun toggleShuffle()
    fun setPlaybackSpeed(speed: Float)
    fun toggleSkipSilence()
    fun setEqPreset(preset: EqPreset)
    fun setCustomEqBand(bandIndex: Int, db: Int)
    fun setBassBoost(strength: Int)
    fun setThemeMode(mode: ThemeMode)
    fun setThemeAccent(accent: String)
    fun setTrackSort(sort: TrackSort)
    fun setSleepTimer(option: SleepTimerOption)
    fun verifyLibraryFiles()
    fun clearNotice()
    fun edit(edit: LibraryEdit)
}

internal fun timestamp(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

internal fun formatCountdown(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) + 999L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "${minutes}:${seconds.toString().padStart(2, '0')}"
}

internal fun formatTotalDuration(ms: Long): String {
    val totalMinutes = (ms.coerceAtLeast(0L) / 60_000L)
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return if (hours > 0) "${hours}h ${mins}m" else "${totalMinutes} 分钟"
}

internal fun formatSpeed(speed: Float): String = when (speed) {
    0.75f -> "0.75x"
    1.0f -> "1.0x"
    1.25f -> "1.25x"
    1.5f -> "1.5x"
    2.0f -> "2.0x"
    else -> "${speed}x"
}

internal fun trackSubtitle(track: Track): String {
    val parts = buildList {
        if (track.artist.isNotBlank()) add(track.artist)
        if (track.album.isNotBlank()) add(track.album)
        if (isEmpty()) add(track.filename)
        if (track.durationMs > 0) add(timestamp(track.durationMs))
    }
    return parts.joinToString(" · ")
}

internal fun playlistNameError(library: Library, input: String, exceptId: Long? = null): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return "请输入歌单名称"
    if (trimmed.length > 60) return "名称不能超过 60 个字符"
    if (!library.canName(input, exceptId)) return "已存在同名歌单"
    return null
}

internal fun repeatModeLabel(mode: RepeatMode): String = when (mode) {
    RepeatMode.Off -> "顺序"
    RepeatMode.All -> "循环"
    RepeatMode.One -> "单曲"
}

internal fun trackSortLabel(sort: TrackSort): String = when (sort) {
    TrackSort.Added -> "添加"
    TrackSort.Title -> "歌名"
    TrackSort.Artist -> "艺人"
    TrackSort.Duration -> "时长"
}

internal fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.Light -> "浅色"
    ThemeMode.Dark -> "深色"
    ThemeMode.System -> "跟随系统"
}

internal fun sleepTimerBadge(state: SleepTimerState): String = when (state.option) {
    SleepTimerOption.Off -> "定时关闭"
    SleepTimerOption.EndOfTrack -> "播完即停"
    else -> state.remainingMs?.let { "定时 ${formatCountdown(it)}" } ?: state.option.label
}

internal fun localDiagnosticsText(state: LibraryState): String = buildString {
    appendLine("版本：${state.appVersion}")
    appendLine("搜索范围：已导入曲库与在线歌曲")
    appendLine("在线收藏：${state.online.shelf.likedSongs.size} 首 · 在线歌单：${state.online.shelf.customPlaylistNames.size} 个")
    appendLine("本地曲库：${state.library.tracks.size} 首 · 总时长 ${formatTotalDuration(state.library.totalDurationMs)}")
    appendLine("本地收藏：${state.library.favorites.size} 首 · 本地歌单：${state.library.playlists.size} 个")
    appendLine("听歌：累计 ${state.library.totalPlays} 次")
    appendLine("队列：${state.entries.size} 项（当前索引 ${if (state.entries.isEmpty()) "-" else state.index}）")
    appendLine("播放状态：${state.stage.name} · 倍速 ${formatSpeed(state.settings.playbackSpeed)}")
    appendLine("音效：${state.settings.eqPreset.label} · 跳过静音 ${if (state.settings.skipSilence) "开" else "关"}")
    appendLine("循环/随机：${repeatModeLabel(state.settings.repeatMode)} / ${if (state.settings.shuffleEnabled) "开" else "关"}")
    append("异常文件：${state.missingTrackIds.size} 首")
}
