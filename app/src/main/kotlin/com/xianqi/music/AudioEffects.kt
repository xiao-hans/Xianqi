package com.xianqi.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import com.xianqi.music.player.AppSettings

/** Optional device audio effects attached to the player's audio session. Degrades safely on emulators. */
internal class AudioEffectsController {
    private var sessionId: Int = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    fun attach(audioSessionId: Int, settings: AppSettings) {
        if (audioSessionId <= 0) return
        if (audioSessionId != sessionId) {
            release()
            sessionId = audioSessionId
            try {
                equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
            } catch (_: RuntimeException) {
                equalizer = null
            }
            try {
                bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
            } catch (_: RuntimeException) {
                bassBoost = null
            }
        }
        apply(settings)
    }

    fun apply(settings: AppSettings) {
        val targetBands = settings.effectiveEqBands()
        equalizer?.let { eq ->
            try {
                val range = eq.bandLevelRange
                val minMb = range[0].toInt()
                val maxMb = range[1].toInt()
                val count = eq.numberOfBands.toInt()
                for (i in 0 until count) {
                    val mappedIndex = if (count <= 1) 0 else (i * (targetBands.size - 1)) / (count - 1)
                    val targetMb = (targetBands[mappedIndex] * 100).coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(i.toShort(), targetMb)
                }
            } catch (_: RuntimeException) {
                // Ignore unsupported band changes on virtual audio sinks.
            }
        }
        bassBoost?.let { boost ->
            try {
                if (boost.strengthSupported) {
                    boost.setStrength(settings.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            } catch (_: RuntimeException) {
                // Ignore unsupported bass boost on virtual audio sinks.
            }
        }
    }

    fun release() {
        try {
            equalizer?.release()
        } catch (_: RuntimeException) {
            // Ignored during teardown.
        }
        try {
            bassBoost?.release()
        } catch (_: RuntimeException) {
            // Ignored during teardown.
        }
        equalizer = null
        bassBoost = null
        sessionId = 0
    }
}
