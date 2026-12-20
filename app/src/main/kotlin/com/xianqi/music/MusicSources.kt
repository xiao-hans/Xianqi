package com.xianqi.music

import android.net.Uri
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import com.xianqi.music.ui.Chart
import androidx.core.net.toUri
import com.xianqi.music.ui.MusicSource
import com.xianqi.music.ui.OnlineSong
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

internal class MusicSources(private val endpoint: (MusicSource) -> String) {
    fun search(source: MusicSource, query: String): List<OnlineSong> {
        val rows = when (source) {
            MusicSource.All -> error("Select a provider")
            MusicSource.Cloud -> request(source, "api/search/get", "s" to query, "type" to "1",
                "limit" to "20", "offset" to "0").getJSONObject("result").optJSONArray("songs") ?: JSONArray()
            MusicSource.Audius -> request(source, "tracks/search", "query" to query, "limit" to "20",
                "app_name" to "Xianqi").getJSONArray("data")
            MusicSource.Netease, MusicSource.Xinghai -> {
                val result = request(MusicSource.Netease, "cloudsearch", "keywords" to query, "limit" to "30")
                    .getJSONObject("result")
                if (result.optInt("songCount", -1) == 0) return emptyList()
                result.getJSONArray("songs")
            }
            MusicSource.QQ -> qq("searchSong", JSONObject().put("keyword", query)).getJSONArray("songs")
            MusicSource.Youtube -> request(source, "search", "q" to query).getJSONArray("songs")
        }
        return parse(source, rows)
    }

    fun chart(chart: Chart): List<OnlineSong> {
        if (chart == Chart.Trending) {
            return parse(MusicSource.Audius, request(MusicSource.Audius, "tracks/trending",
                "limit" to "25", "app_name" to "Xianqi").getJSONArray("data"))
        }
        val id = if (chart == Chart.New) "3779629" else "3778678"
        return parse(MusicSource.Cloud, request(MusicSource.Cloud, "api/playlist/detail", "id" to id)
            .getJSONObject("result").getJSONArray("tracks"))
    }

    private fun parse(source: MusicSource, rows: JSONArray): List<OnlineSong> {
        return (0 until minOf(rows.length(), 30)).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = row.optString("id")
            if (source == MusicSource.Audius) {
                if (!row.optBoolean("is_streamable") || row.optBoolean("is_stream_gated") ||
                    row.optJSONObject("access")?.optBoolean("stream") == false
                ) return@mapNotNull null
                val title = row.optString("title")
                if (title.isBlank() || !id.matches(Regex("[a-zA-Z0-9_-]+"))) return@mapNotNull null
                return@mapNotNull OnlineSong(id, title, row.optJSONObject("user")?.optString("name").orEmpty(),
                    source, row.optJSONObject("artwork")?.optString("480x480").orEmpty())
            }
            val title = row.optString("name")
            if (id.isBlank() || id == "null" || title.isBlank()) return@mapNotNull null
            val artists = row.optJSONArray("ar") ?: row.optJSONArray("artists") ?: JSONArray()
            val artist = (0 until artists.length()).mapNotNull { artists.optJSONObject(it)?.optString("name") }
                .joinToString(" / ")
            OnlineSong(id, title, artist, source, row.optJSONObject("album")?.optString("picUrl").orEmpty())
        }.distinctBy { it.id }
    }

    fun lyrics(song: OnlineSong): String {
        if (song.source != MusicSource.Cloud) return ""
        return request(song.source, "api/song/lyric", "id" to song.id, "lv" to "1", "kv" to "1", "tv" to "-1")
            .optJSONObject("lrc")?.optString("lyric").orEmpty()
    }

    fun cover(song: OnlineSong, thumbnail: Boolean = false): androidx.compose.ui.graphics.ImageBitmap? {
        val link = when (song.source) {
            MusicSource.Cloud -> song.artwork.ifBlank {
                request(song.source, "api/song/detail/", "ids" to "[${song.id}]")
                    .getJSONArray("songs").getJSONObject(0).getJSONObject("album").getString("picUrl")
            }.replaceFirst("http://", "https://") + if (thumbnail) "?param=144y144" else "?param=600y600"
            MusicSource.Audius -> if (thumbnail) song.artwork.replace("/480x480", "/150x150") else song.artwork
            else -> return null
        }
        if (link.isBlank()) return null
        val connection = URL(checkedUrl(link).toString()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 7000
            val options = BitmapFactory.Options().apply { inSampleSize = 1 }
            val bytes = connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                val output = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    require(output.size() + read <= 4_000_000)
                    output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
            options.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            val maxSize = if (thumbnail) 180 else 1024
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > maxSize) {
                options.inSampleSize *= 2
            }
            options.inJustDecodeBounds = false
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        } finally {
            connection.disconnect()
        }
    }

    fun resolve(source: MusicSource, song: OnlineSong): Uri {
        val link = when (source) {
            MusicSource.All -> error("Missing provider")
            MusicSource.Cloud -> return cloudStream(song.id.toLong())
            MusicSource.Audius -> "https://api.audius.co/v1/tracks/${song.id}/stream?app_name=Xianqi"
            MusicSource.Netease -> request(source, "song/url", "id" to song.id)
                .getJSONArray("data").getJSONObject(0).getString("url")
            MusicSource.QQ -> qq("getSongUrl", song.id).getString("url")
            MusicSource.Xinghai -> request(source, "", "source" to "wy", "songmid" to song.id,
                "name" to song.title, "singer" to song.artist, "quality" to "128k")
                .also { require(it.getInt("code") == 200) }.getString("url")
            MusicSource.Youtube -> "https://music.youtube.com/watch".toUri().buildUpon()
                .appendQueryParameter("v", song.id).build().toString()
        }
        return checkedUrl(link)
    }

    private fun cloudStream(id: Long): Uri {
        var url = URL("https://music.163.com/song/media/outer/url?id=$id.mp3")
        repeat(5) {
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 6000
                connection.readTimeout = 8000
                connection.setRequestProperty("Range", "bytes=0-255")
                when (connection.responseCode) {
                    200, 206 -> {
                        val type = connection.contentType.orEmpty().substringBefore(';')
                        require(type.startsWith("audio/") || type == "application/octet-stream")
                        require(connection.inputStream.use { it.read() } >= 0)
                        return checkedUrl(url.toString())
                    }
                    301, 302, 303, 307, 308 -> {
                        val target = URL(url, requireNotNull(connection.getHeaderField("Location")))
                        require(target.protocol in listOf("http", "https"))
                        require(target.host.endsWith(".music.126.net") || target.host.endsWith(".music.163.com"))
                        url = URL("https", target.host, target.file)
                    }
                    else -> error("Stream unavailable")
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    private fun qq(method: String, param: Any): JSONObject =
        request(MusicSource.QQ, "", "vendor" to "qq", "method" to method,
            "params" to JSONArray().put(param).toString()).getJSONObject("data")

    private fun request(source: MusicSource, path: String, vararg params: Pair<String, String>): JSONObject {
        val root = when (source) {
            MusicSource.Cloud -> "https://music.163.com".toUri()
            MusicSource.Audius -> "https://api.audius.co/v1".toUri()
            else -> checkedUrl(endpoint(source).trim().trimEnd('/'))
        }
        require(root.query == null && root.fragment == null)
        val builder = root.buildUpon()
        if (path.isNotEmpty()) builder.appendEncodedPath(path)
        params.forEach { (key, value) -> builder.appendQueryParameter(key, value) }
        val connection = URL(builder.build().toString()).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 6000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            require(connection.responseCode == 200)
            val body = connection.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        require(length + count <= 2_000_000)
                        append(buffer, 0, count)
                    }
                }
            }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun checkedUrl(value: String): Uri {
        val uri = value.toUri()
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null)
        return uri
    }
}
