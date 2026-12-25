package com.xianqi.music.search

import com.xianqi.music.library.Library
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/** No listening socket. Only a submitted query goes to the configured providers. */
class SearchService(private val search: suspend (MusicSource, String) -> List<OnlineSong>) {
    data class Result(val songs: List<OnlineSong>, val message: String)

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
    ): Result = withContext(Dispatchers.Default) {
        val providers = builtInProviders + listOfNotNull(extension?.takeUnless { it.builtIn })
        val requests = providers.map { source ->
            async {
                try {
                    search(source, query)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
        val imported = library.search(query).asSequence()
            .filterNot { it.id in missing }.take(30)
            .map { OnlineSong(it.id.toString(), it.title, it.artist, MusicSource.Library) }
            .toList()
        val responses = requests.awaitAll()
        val songs = mergeSearchResults(listOf(imported) + responses.filterNotNull(), query)
        val message = when {
            responses.all { it == null } -> "在线搜索暂时不可用，请稍后重试"
            responses.any { it == null } -> "部分结果暂时无法加载"
            songs.isEmpty() -> "没有匹配的歌曲，试试其他关键词"
            else -> ""
        }
        Result(songs, message)
    }
}
