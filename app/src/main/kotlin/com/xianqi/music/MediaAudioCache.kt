package com.xianqi.music

import android.content.Context
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/** Bounded 128 MB LRU disk cache for resolved HTTPS audio streams. */
@androidx.annotation.OptIn(UnstableApi::class)
internal object MediaAudioCache {
    private const val TAG = "XianqiMediaCache"
    private const val DIR_NAME = "media_audio_cache"
    const val LIMIT_BYTES: Long = 128L * 1024L * 1024L

    private val lock = Any()
    @Volatile private var instance: SimpleCache? = null
    @Volatile private var failed = false

    fun getOrCreate(context: Context): SimpleCache? {
        instance?.let { return it }
        if (failed) return null
        return synchronized(lock) {
            instance?.let { return it }
            if (failed) return null
            val appContext = context.applicationContext
            try {
                val dir = File(appContext.cacheDir, DIR_NAME)
                if (!dir.exists() && !dir.mkdirs()) {
                    failed = true
                    return null
                }
                val cache = SimpleCache(
                    dir,
                    LeastRecentlyUsedCacheEvictor(LIMIT_BYTES),
                    StandaloneDatabaseProvider(appContext),
                )
                instance = cache
                cache
            } catch (e: Exception) {
                failed = true
                Log.w(TAG, "media cache init failed, fallback to direct HTTP: ${e.message}")
                null
            }
        }
    }

    fun wrap(context: Context, upstream: DataSource.Factory): DataSource.Factory {
        val cache = getOrCreate(context) ?: return upstream
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(
                CacheDataSource.FLAG_BLOCK_ON_CACHE or
                    CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR,
            )
    }

    fun remove(cacheKey: String) {
        val cache = instance ?: return
        runCatching { cache.removeResource(cacheKey) }
    }

    fun isReady(): Boolean = instance != null

    fun sizeBytes(): Long = instance?.cacheSpace ?: 0L
}
