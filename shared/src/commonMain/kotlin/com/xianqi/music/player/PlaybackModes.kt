package com.xianqi.music.player

enum class RepeatMode {
    Off,
    All,
    One;

    fun next(): RepeatMode = when (this) {
        Off -> All
        All -> One
        One -> Off
    }
}

enum class ThemeMode {
    System,
    Light,
    Dark,
}

enum class TrackSort {
    Added,
    Title,
    Artist,
    Duration,
}

enum class SleepTimerOption(val label: String, val durationMs: Long?) {
    Off("关闭", null),
    EndOfTrack("播完当前曲目", 0L),
    Minutes15("15 分钟", 900_000L),
    Minutes30("30 分钟", 1_800_000L),
    Minutes60("60 分钟", 3_600_000L),
}

/** Five-band EQ presets in decibels (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz). */
enum class EqPreset(val label: String, val bandsDb: List<Int>) {
    Flat("原声", listOf(0, 0, 0, 0, 0)),
    Pop("流行", listOf(2, 3, 1, 2, 3)),
    Vocal("纯净人声", listOf(-2, 1, 4, 3, 0)),
    Bass("重低音", listOf(6, 4, 0, -1, 1)),
    Rock("摇滚", listOf(4, 2, -1, 3, 5)),
    Classical("古典", listOf(3, 1, 0, 2, 4)),
    Custom("自定义", listOf(0, 0, 0, 0, 0)),
}

val SupportedPlaybackSpeeds: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
val EqBandLabels: List<String> = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k")

data class AppSettings(
    val repeatMode: RepeatMode = RepeatMode.Off,
    val shuffleEnabled: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.Light,
    val themeAccent: String = "emerald",
    val trackSort: TrackSort = TrackSort.Added,
    val playbackSpeed: Float = 1.0f,
    val skipSilence: Boolean = false,
    val eqPreset: EqPreset = EqPreset.Flat,
    val customEqBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
) {
    fun effectiveEqBands(): List<Int> =
        if (eqPreset == EqPreset.Custom && customEqBands.size == 5) {
            customEqBands.map { it.coerceIn(-12, 12) }
        } else {
            eqPreset.bandsDb
        }
}

data class SleepTimerState(
    val option: SleepTimerOption = SleepTimerOption.Off,
    val remainingMs: Long? = null,
)
