package com.xianqi.music.search

import com.xianqi.music.library.Library
import com.xianqi.music.net.ConcurrencyGate
import com.xianqi.music.net.SourceHealthRegistry
import com.xianqi.music.net.SourceHealthRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** No listening socket. Only a submitted query goes to the configured providers. */
class SearchService(
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val search: suspend (MusicSource, String) -> List<OnlineSong>,
) {
    data class Result(val songs: List<OnlineSong>, val message: String)

    data class Progress(
        val songs: List<OnlineSong>,
        val message: String,
        val isComplete: Boolean,
        val completedProviders: Int,
        val totalProviders: Int,
    )

    companion object {
        val builtInProviders = listOf(
            MusicSource.Cloud,
            MusicSource.Kuwo,
            MusicSource.Bilibili,
            MusicSource.Audius,
            MusicSource.JioSaavn,
            MusicSource.CcMixter,
        )
    }

    suspend fun query(
        query: String,
        library: Library,
        missing: Set<Long>,
        extension: MusicSource?,
    ): Result = queryProgressive(
        query = query,
        library = library,
        missing = missing,
        extension = extension,
        perProviderTimeoutMs = 12_000L,
        onUpdate = {},
    )

    suspend fun queryProgressive(
        query: String,
        library: Library,
        missing: Set<Long>,
        extension: MusicSource?,
        health: SourceHealthRegistry? = null,
        gate: ConcurrencyGate? = null,
        requestGroup: String? = null,
        perProviderTimeoutMs: Long = 8_000L,
        onUpdate: suspend (Progress) -> Unit,
    ): Result = withContext(workDispatcher) {
        val baseProviders = builtInProviders + listOfNotNull(extension?.takeUnless { it.builtIn })
        val dispatchOrder = health?.sortSources(baseProviders) ?: baseProviders
        val imported = library.search(query).asSequence()
            .filterNot { it.id in missing }.take(30)
            .map { OnlineSong(it.id.toString(), it.title, it.artist, MusicSource.Library) }
            .toList()

        val emitMutex = Mutex()
        val completed = mutableMapOf<MusicSource, List<OnlineSong>>()
        val failed = mutableSetOf<MusicSource>()
        val gateCancelled = mutableSetOf<MusicSource>()
        var settledCount = 0
        var lastEmittedSongs: List<OnlineSong>? = null

        if (imported.isNotEmpty()) {
            val initialMerged = mergeSearchResults(listOf(imported), query)
            emitMutex.withLock {
                lastEmittedSongs = initialMerged
                onUpdate(
                    Progress(
                        songs = initialMerged,
                        message = "",
                        isComplete = false,
                        completedProviders = 0,
                        totalProviders = baseProviders.size,
                    ),
                )
            }
        }

        coroutineScope {
            dispatchOrder.forEach { source ->
                launch {
                    val outcome: Pair<List<OnlineSong>?, Boolean> = try {
                        val fetched: List<OnlineSong>? = if (gate != null) {
                            gate.run(background = false, group = requestGroup) {
                                withTimeout(perProviderTimeoutMs) {
                                    search(source, query)
                                }
                            }
                        } else {
                            withTimeout(perProviderTimeoutMs) {
                                search(source, query)
                            }
                        }
                        if (fetched == null) {
                            null to true
                        } else {
                            health?.record(
                                source,
                                if (fetched.isEmpty()) SourceHealthRules.Outcome.SuccessNoData
                                else SourceHealthRules.Outcome.Ok,
                            )
                            fetched to false
                        }
                    } catch (_: TimeoutCancellationException) {
                        health?.record(source, SourceHealthRules.Outcome.Failed)
                        null to false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        health?.record(source, SourceHealthRules.Outcome.Failed)
                        null to false
                    }

                    val (rows, wasGateCancelled) = outcome
                    emitMutex.withLock {
                        settledCount++
                        when {
                            wasGateCancelled -> gateCancelled.add(source)
                            rows == null -> failed.add(source)
                            else -> completed[source] = rows
                        }
                        if (!wasGateCancelled && settledCount < baseProviders.size) {
                            val merged = mergeSearchResults(
                                listOf(imported) + baseProviders.mapNotNull { completed[it] },
                                query,
                            )
                            if (merged != lastEmittedSongs && (merged.isNotEmpty() || lastEmittedSongs == null)) {
                                lastEmittedSongs = merged
                                onUpdate(
                                    Progress(
                                        songs = merged,
                                        message = "",
                                        isComplete = false,
                                        completedProviders = settledCount,
                                        totalProviders = baseProviders.size,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        val songs = mergeSearchResults(
            listOf(imported) + baseProviders.mapNotNull { completed[it] },
            query,
        )
        val effectiveCount = baseProviders.size - gateCancelled.size
        val message = when {
            effectiveCount > 0 && failed.size == effectiveCount -> "在线搜索暂时不可用，请稍后重试"
            failed.isNotEmpty() -> "部分结果暂时无法加载"
            songs.isEmpty() -> "没有匹配的歌曲，试试其他关键词"
            else -> ""
        }
        onUpdate(
            Progress(
                songs = songs,
                message = message,
                isComplete = true,
                completedProviders = settledCount,
                totalProviders = baseProviders.size,
            ),
        )
        Result(songs, message)
    }
}
