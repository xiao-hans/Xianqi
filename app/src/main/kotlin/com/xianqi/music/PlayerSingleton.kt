package com.xianqi.music

import android.content.Context
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.xianqi.music.player.PlayerRuntimeRegistry
import java.util.concurrent.atomic.AtomicInteger

/** Process-wide strict singleton owning the sole ExoPlayer instance in the app. */
@androidx.annotation.OptIn(UnstableApi::class)
internal object PlayerSingleton {
    private val lock = Any()
    @Volatile private var instance: ExoPlayer? = null
    @Volatile private var streamResolver: ((DataSpec) -> DataSpec)? = null
    private val creationCount = AtomicInteger(0)

    fun currentStreamResolver(): ((DataSpec) -> DataSpec)? = streamResolver

    fun setStreamResolver(resolver: ((DataSpec) -> DataSpec)?) {
        streamResolver = resolver
    }

    fun currentOrNull(): ExoPlayer? = instance

    fun instanceCreationCount(): Int = creationCount.get()

    fun getOrCreate(context: Context): ExoPlayer {
        instance?.let { return it }
        return synchronized(lock) {
            instance?.let { return it }
            check(Looper.myLooper() == Looper.getMainLooper()) {
                "PlayerSingleton must be initialized on the main looper"
            }
            PlayerRuntimeRegistry.registerOwner(this)
            val appContext = context.applicationContext
            val httpFactory = DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(8_000)
                .setReadTimeoutMs(10_000)
                .setAllowCrossProtocolRedirects(false)
            val cachedHttpFactory = MediaAudioCache.wrap(appContext, httpFactory)
            val data = ResolvingDataSource.Factory(DefaultDataSource.Factory(appContext, cachedHttpFactory)) { spec ->
                streamResolver?.invoke(spec) ?: spec
            }
            val created = ExoPlayer.Builder(appContext)
                .setLooper(Looper.getMainLooper())
                .setMediaSourceFactory(DefaultMediaSourceFactory(data))
                .setAudioAttributes(AudioAttributes.DEFAULT, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
            creationCount.incrementAndGet()
            instance = created
            created
        }
    }
}
