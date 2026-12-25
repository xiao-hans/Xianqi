package com.xianqi.music.ui

import com.xianqi.music.lyrics.LyricCandidate
import com.xianqi.music.search.JioSaavnCipher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

const val ONLINE_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
const val BILIBILI_REFERER = "https://www.bilibili.com/"
const val CCMIXTER_REFERER = "https://ccmixter.org/"
const val BILIBILI_SPI_URL = "https://api.bilibili.com/x/frontend/finger/spi"
const val KUWO_VIP_NOTICE_PATH = "/588957081.mp3"

private val DIGITS_REGEX = Regex("\\d+")
private val BVID_REGEX = Regex("^BV[0-9A-Za-z]+$")
private val SAAVN_ID_REGEX = Regex("^[A-Za-z0-9_-]+$")
private val HTML_TAG_REGEX = Regex("<[^>]+>")
private val KWCDN_REGEX = Regex("^https?://img\\d*\\.kwcdn\\.kuwo\\.cn/", RegexOption.IGNORE_CASE)
private val PRIVATE_172_REGEX = Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\..*")
private val CCMIXTER_PATH_REGEX = Regex("^[A-Za-z0-9._-]+/[A-Za-z0-9._()%-]+\\.mp3$", RegexOption.IGNORE_CASE)
private const val CCMIXTER_CONTENT_PREFIX = "https://ccmixter.org/content/"

internal data class HttpFetchSpec(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val mode: String = "body",
)

internal data class NativeStreamSpec(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
)

internal fun encodeFetchSpec(spec: HttpFetchSpec): String = buildJsonObject {
    put("url", spec.url)
    put("mode", spec.mode)
    put(
        "headers",
        buildJsonObject {
            for ((k, v) in spec.headers) put(k, v)
        },
    )
}.toString()

internal fun encodePlayUrlSpec(spec: NativeStreamSpec): String = buildJsonObject {
    put("url", spec.url)
    put(
        "headers",
        buildJsonObject {
            for ((k, v) in spec.headers) put(k, v)
        },
    )
}.toString()

internal fun percentEncode(value: String): String = buildString {
    val digits = "0123456789ABCDEF"
    for (byte in value.encodeToByteArray()) {
        val n = byte.toInt() and 255
        if (n.toChar() in "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~") {
            append(n.toChar())
        } else {
            append('%').append(digits[n shr 4]).append(digits[n and 15])
        }
    }
}

fun decodeHtmlEntities(raw: String): String = raw
    .replace("&nbsp;", " ")
    .replace("&apos;", "'")
    .replace("&#39;", "'")
    .replace("&#039;", "'")
    .replace("&quot;", "\"")
    .replace("&amp;", "&")

fun cleanAlias(raw: String, title: String): String {
    val cleaned = decodeHtmlEntities(raw).trim()
    if (cleaned.isEmpty()) return ""
    if (cleaned.equals(title.trim(), ignoreCase = true)) return ""
    return cleaned
}

private fun parseDurationSeconds(raw: String): Int? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split(':').map { it.toIntOrNull() ?: return null }
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> null
    }
}

private fun extractHost(url: String): String? {
    if (!url.startsWith("https://")) return null
    val authority = url.removePrefix("https://")
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
    if (authority.isEmpty() || '@' in authority) return null
    return if (authority.startsWith('[')) {
        val end = authority.indexOf(']')
        if (end < 0) return null
        authority.substring(0, end + 1).lowercase()
    } else {
        authority.substringBefore(':').lowercase()
    }
}

private fun extractPath(url: String): String {
    val withoutScheme = url.substringAfter("://", "")
    val slash = withoutScheme.indexOf('/')
    if (slash < 0) return ""
    return withoutScheme.substring(slash).substringBefore('?').substringBefore('#')
}

fun neteaseLyricSearchUrl(query: String): String =
    "https://music.163.com/api/search/get?s=${percentEncode(query)}&type=1&limit=8&offset=0"

fun neteaseLyricUrl(id: String): String =
    "https://music.163.com/api/song/lyric?id=${percentEncode(id)}&lv=1&kv=1&tv=-1"

fun parseNeteaseLyricCandidates(body: String): List<LyricCandidate> {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return emptyList()
    val root = runCatching { Json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return emptyList()
    val songs = (root["result"] as? JsonObject)?.get("songs") as? JsonArray ?: return emptyList()
    return songs.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val id = row.field("id")
        val title = row.field("name")
        if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
        val artists = (row["artists"] ?: row["ar"]) as? JsonArray
        val artist = artists.orEmpty().mapNotNull {
            (it as? JsonObject)?.field("name")?.takeIf(String::isNotEmpty)
        }.joinToString(" / ")
        val aliases = (row["alias"] ?: row["alia"]) as? JsonArray
        val alias = aliases.orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let { raw -> cleanAlias(raw, title) } }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        LyricCandidate(id, title, artist, alias)
    }.distinctBy { it.id }
}

fun parseNeteaseLyrics(body: String): String {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return ""
    val root = runCatching { Json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return ""
    return (root["lrc"] as? JsonObject)?.field("lyric").orEmpty()
}

fun isSafePublicHttpsUrl(url: String): Boolean {
    val host = extractHost(url) ?: return false
    if (host.isEmpty()) return false
    if (host == "localhost" || host.endsWith(".localhost")) return false
    if (host == "0.0.0.0" || host == "[::1]" || host == "[::]") return false
    if (host.startsWith("127.") || host.startsWith("10.") ||
        host.startsWith("192.168.") || host.startsWith("169.254.") ||
        PRIVATE_172_REGEX.matches(host)
    ) {
        return false
    }
    return true
}

internal fun directoryRequest(source: MusicSource, query: String): String {
    val encoded = percentEncode(query)
    return when (source) {
        MusicSource.Cloud -> "https://music.163.com/api/search/get?s=$encoded&type=1&limit=20&offset=0"
        MusicSource.Kuwo -> "https://search.kuwo.cn/r.s?all=$encoded&ft=music&client=kt&cluster=0&strategy=2012" +
            "&encoding=utf8&rformat=json&mobi=1&issubtitle=1&show_copyright_off=1&pn=0&rn=30"
        MusicSource.Bilibili ->
            "https://api.bilibili.com/x/web-interface/search/type?search_type=video&tids=3&keyword=$encoded&page=1&page_size=20"
        MusicSource.Audius -> "https://api.audius.co/v1/tracks/search?query=$encoded&limit=20&app_name=Xianqi"
        MusicSource.JioSaavn ->
            "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&cc=in&includeMetaTags=1&q=$encoded&p=1&n=15"
        MusicSource.CcMixter ->
            "https://ccmixter.org/api/query?search=$encoded&search_type=all&format=json&dataview=links_dl&limit=8"
        else -> error("Unsupported directory")
    }
}

private fun JsonObject.field(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty().trim()

private fun normalizeKuwoArtwork(albumPic: String, artistPic: String): String {
    val raw = when {
        albumPic.isNotEmpty() -> "https://img1.kuwo.cn/star/albumcover/$albumPic"
        artistPic.isNotEmpty() -> "https://img1.kuwo.cn/star/starheads/$artistPic"
        else -> return ""
    }
    val fixed = raw.replaceFirst(KWCDN_REGEX, "https://img1.kuwo.cn/").replaceFirst("http://", "https://")
    val host = extractHost(fixed) ?: return ""
    return if (host.endsWith(".kuwo.cn")) fixed else ""
}

private fun normalizeBilibiliArtwork(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val fixed = when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
        trimmed.startsWith("https://") -> trimmed
        else -> return ""
    }
    return if (isSafePublicHttpsUrl(fixed)) fixed else ""
}

fun ccMixterContentPath(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    val normalized = if (trimmed.startsWith("http://")) "https://" + trimmed.removePrefix("http://") else trimmed
    if (!normalized.startsWith(CCMIXTER_CONTENT_PREFIX)) return null
    val withoutQuery = normalized.substringBefore('?').substringBefore('#')
    val relative = withoutQuery.removePrefix(CCMIXTER_CONTENT_PREFIX)
    if (relative.contains("..") || !CCMIXTER_PATH_REGEX.matches(relative)) return null
    return relative.takeIf { isSafePublicHttpsUrl(CCMIXTER_CONTENT_PREFIX + it) }
}

fun ccMixterStreamUrl(id: String): String? {
    val trimmed = id.trim()
    if (trimmed.contains("..") || !CCMIXTER_PATH_REGEX.matches(trimmed)) return null
    return (CCMIXTER_CONTENT_PREFIX + trimmed).takeIf(::isSafePublicHttpsUrl)
}

private fun firstCcMixterMp3Path(row: JsonObject): String? {
    ccMixterContentPath(row.field("download_url"))?.let { return it }
    val files = row["files"] as? JsonArray ?: return null
    for (entry in files) {
        val fileObj = entry as? JsonObject ?: continue
        ccMixterContentPath(fileObj.field("download_url"))?.let { return it }
    }
    return null
}

internal fun directoryRows(source: MusicSource, body: String): List<OnlineSong> {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return emptyList()
    val element = Json.parseToJsonElement(trimmed)
    val rows: JsonArray = when (source) {
        MusicSource.Cloud ->
            (element.jsonObject["result"] as? JsonObject)?.get("songs") as? JsonArray ?: return emptyList()
        MusicSource.Kuwo -> element.jsonObject["abslist"] as? JsonArray ?: return emptyList()
        MusicSource.Bilibili ->
            (element.jsonObject["data"] as? JsonObject)?.get("result") as? JsonArray ?: return emptyList()
        MusicSource.Audius -> element.jsonObject["data"] as? JsonArray ?: return emptyList()
        MusicSource.JioSaavn -> element.jsonObject["results"] as? JsonArray ?: return emptyList()
        MusicSource.CcMixter -> element as? JsonArray ?: return emptyList()
        else -> error("Unsupported directory")
    }
    return rows.take(30).mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        val song = when (source) {
            MusicSource.Cloud -> {
                val feeElem = row["fee"] as? JsonPrimitive
                if (feeElem != null) {
                    val fee = feeElem.contentOrNull?.toIntOrNull()
                    if (fee != null && fee !in setOf(0, 8)) return@mapNotNull null
                }
                val artists = (row["artists"] ?: row["ar"]) as? JsonArray
                val artwork = (row["album"] as? JsonObject)?.field("picUrl").orEmpty()
                    .replaceFirst("http://", "https://")
                val title = row.field("name")
                val aliases = (row["alias"] ?: row["alia"]) as? JsonArray
                val alias = aliases.orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let { raw -> cleanAlias(raw, title) } }
                    .firstOrNull { it.isNotEmpty() }
                    .orEmpty()
                OnlineSong(
                    row.field("id"),
                    title,
                    artists.orEmpty().mapNotNull {
                        (it as? JsonObject)?.field("name")?.takeIf(String::isNotEmpty)
                    }.joinToString(" / "),
                    source,
                    artwork,
                    alias,
                )
            }
            MusicSource.Kuwo -> {
                val payInfo = row["payInfo"] as? JsonObject
                if (payInfo != null) {
                    if (payInfo.field("cannotOnlinePlay") == "1") return@mapNotNull null
                    val payType = payInfo.field("paytype").toIntOrNull() ?: 0
                    if (payType != 0) return@mapNotNull null
                    val fee = payInfo["feeType"] as? JsonObject
                    if (fee != null && listOf("vip", "song", "album").any { key ->
                            val value = fee.field(key)
                            value.isNotEmpty() && value != "0"
                        }
                    ) return@mapNotNull null
                }
                val id = row.field("MUSICRID").removePrefix("MUSIC_").trim()
                if (!id.matches(DIGITS_REGEX)) return@mapNotNull null
                val title = decodeHtmlEntities(row.field("SONGNAME").ifBlank { row.field("NAME") }).trim()
                val artist = decodeHtmlEntities(row.field("ARTIST"))
                    .split('&')
                    .map(String::trim)
                    .filter(String::isNotEmpty)
                    .joinToString(" / ")
                val artwork = normalizeKuwoArtwork(row.field("web_albumpic_short"), row.field("web_artistpic_short"))
                val alias = cleanAlias(row.field("ALIAS").ifBlank { row.field("SUBTITLE") }, title)
                OnlineSong(id, title, artist, source, artwork, alias)
            }
            MusicSource.Bilibili -> {
                val bvid = row.field("bvid")
                if (!BVID_REGEX.matches(bvid)) return@mapNotNull null
                val durSec = parseDurationSeconds(row.field("duration"))
                if (durSec != null && durSec !in 15..900) return@mapNotNull null
                val title = decodeHtmlEntities(row.field("title").replace(HTML_TAG_REGEX, "")).trim()
                val artist = decodeHtmlEntities(row.field("author")).trim()
                OnlineSong(bvid, title, artist, source, normalizeBilibiliArtwork(row.field("pic")))
            }
            MusicSource.Audius -> {
                if (row.field("is_streamable").equals("false", ignoreCase = true)) return@mapNotNull null
                if (row.field("is_stream_gated").equals("true", ignoreCase = true)) return@mapNotNull null
                val access = row["access"] as? JsonObject
                if (access?.field("stream").equals("false", ignoreCase = true)) return@mapNotNull null
                val id = row.field("id")
                if (!SAAVN_ID_REGEX.matches(id)) return@mapNotNull null
                val artwork = (row["artwork"] as? JsonObject)?.field("480x480").orEmpty()
                OnlineSong(id, row.field("title"), (row["user"] as? JsonObject)?.field("name").orEmpty(), source, artwork)
            }
            MusicSource.JioSaavn -> {
                val more = row["more_info"] as? JsonObject
                val enc = row.field("encrypted_media_url").ifBlank { more?.field("encrypted_media_url").orEmpty() }
                if (enc.isBlank()) return@mapNotNull null
                val id = row.field("id")
                if (!SAAVN_ID_REGEX.matches(id)) return@mapNotNull null
                val title = decodeHtmlEntities(row.field("song").ifBlank { row.field("title") }).trim()
                val artist = decodeHtmlEntities(
                    row.field("primary_artists").ifBlank { row.field("singers") },
                ).trim()
                val artwork = row.field("image").replaceFirst("http://", "https://")
                    .takeIf { isSafePublicHttpsUrl(it) }.orEmpty()
                OnlineSong(id, title, artist, source, artwork)
            }
            MusicSource.CcMixter -> {
                val contentPath = firstCcMixterMp3Path(row) ?: return@mapNotNull null
                val title = decodeHtmlEntities(row.field("upload_name")).trim()
                val artist = decodeHtmlEntities(
                    row.field("user_real_name").ifBlank { row.field("user_name") },
                ).trim()
                OnlineSong(contentPath, title, artist, source)
            }
            else -> return@mapNotNull null
        }
        song.takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
    }.distinctBy { it.id }
}

internal fun parseBilibiliBuvid3(body: String): String {
    val trimmed = body.trim()
    if (trimmed.isEmpty()) return ""
    val root = runCatching { Json.parseToJsonElement(trimmed).jsonObject }.getOrNull() ?: return ""
    return (root["data"] as? JsonObject)?.field("b_3").orEmpty()
}

internal fun bilibiliPagelistUrl(bvid: String): String {
    require(BVID_REGEX.matches(bvid))
    return "https://api.bilibili.com/x/player/pagelist?bvid=${percentEncode(bvid)}"
}

internal fun parseBilibiliCid(body: String): Long? {
    val root = runCatching { Json.parseToJsonElement(body.trim()).jsonObject }.getOrNull() ?: return null
    val data = root["data"] as? JsonArray ?: return null
    val first = data.firstOrNull() as? JsonObject ?: return null
    return first.field("cid").toLongOrNull()?.takeIf { it > 0L }
}

internal fun bilibiliPlayUrl(bvid: String, cid: Long, progressiveOnly: Boolean): String {
    require(BVID_REGEX.matches(bvid) && cid > 0L)
    return if (progressiveOnly) {
        "https://api.bilibili.com/x/player/playurl?bvid=${percentEncode(bvid)}&cid=$cid&qn=16&platform=html5&high_quality=0"
    } else {
        "https://api.bilibili.com/x/player/playurl?bvid=${percentEncode(bvid)}&cid=$cid&qn=64&fnval=16&fourk=0"
    }
}

private fun upgradeBiliStreamUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("https://")) {
        return trimmed.takeIf(::isSafePublicHttpsUrl)
    }
    if (trimmed.startsWith("http://")) {
        val candidate = "https://" + trimmed.removePrefix("http://")
        val host = extractHost(candidate) ?: return null
        if (host.endsWith(".bilivideo.com") || host.endsWith(".bilivideo.cn")) {
            return candidate.takeIf(::isSafePublicHttpsUrl)
        }
    }
    return null
}

internal fun parseBilibiliStreamUrl(body: String, progressiveOnly: Boolean): String? {
    val root = runCatching { Json.parseToJsonElement(body.trim()).jsonObject }.getOrNull() ?: return null
    if (root.field("code") != "0") return null
    val data = root["data"] as? JsonObject ?: return null
    if (progressiveOnly) {
        val durl = data["durl"] as? JsonArray ?: return null
        val first = durl.firstOrNull() as? JsonObject ?: return null
        return upgradeBiliStreamUrl(first.field("url"))
    }
    val dash = data["dash"] as? JsonObject
    val audio = dash?.get("audio") as? JsonArray
    if (audio != null && audio.isNotEmpty()) {
        val sorted = audio.mapNotNull { it as? JsonObject }
            .sortedByDescending { it.field("bandwidth").toLongOrNull() ?: 0L }
        val candidates = buildList {
            for (track in sorted) {
                val base = track.field("baseUrl").ifBlank { track.field("base_url") }
                if (base.isNotEmpty()) add(base)
                val backups = (track["backupUrl"] ?: track["backup_url"]) as? JsonArray
                backups?.forEach { entry ->
                    val b = (entry as? JsonPrimitive)?.contentOrNull.orEmpty()
                    if (b.isNotEmpty()) add(b)
                }
            }
        }.mapNotNull(::upgradeBiliStreamUrl)
        val official = candidates.firstOrNull { url ->
            val host = extractHost(url).orEmpty()
            host.endsWith(".bilivideo.com") || host.endsWith(".bilivideo.cn")
        }
        return official ?: candidates.firstOrNull()
    }
    val durl = data["durl"] as? JsonArray ?: return null
    val first = durl.firstOrNull() as? JsonObject ?: return null
    return upgradeBiliStreamUrl(first.field("url"))
}

internal fun kuwoResolveUrl(id: String): String {
    require(DIGITS_REGEX.matches(id))
    return "https://antiserver.kuwo.cn/anti.s?type=convert_url3&rid=${percentEncode(id)}&format=mp3"
}

internal fun parseKuwoStreamUrl(body: String): String? {
    val root = runCatching { Json.parseToJsonElement(body.trim()).jsonObject }.getOrNull() ?: return null
    if (root.field("code").toIntOrNull() != 200) return null
    val raw = root.field("url")
    val upgraded = when {
        raw.startsWith("https://") -> raw
        raw.startsWith("http://") -> "https://" + raw.removePrefix("http://")
        else -> return null
    }
    val host = extractHost(upgraded) ?: return null
    if (!host.endsWith(".kuwo.cn")) return null
    if (extractPath(upgraded).endsWith(KUWO_VIP_NOTICE_PATH)) return null
    return upgraded.takeIf(::isSafePublicHttpsUrl)
}

internal fun jioSaavnDetailUrl(id: String): String {
    require(SAAVN_ID_REGEX.matches(id))
    return "https://www.jiosaavn.com/api.php?__call=song.getDetails&_format=json&_marker=0&cc=in&pids=${percentEncode(id)}"
}

internal fun parseJioSaavnStreamUrl(id: String, body: String): String? {
    val root = runCatching { Json.parseToJsonElement(body.trim()).jsonObject }.getOrNull() ?: return null
    val item = (root[id] as? JsonObject)
        ?: ((root["songs"] as? JsonArray)?.firstOrNull() as? JsonObject)
        ?: return null
    val more = item["more_info"] as? JsonObject
    val enc = item.field("encrypted_media_url").ifBlank { more?.field("encrypted_media_url").orEmpty() }
    if (enc.isBlank()) return null
    val prefer320 = item.field("320kbps").ifBlank { more?.field("320kbps").orEmpty() }
        .equals("true", ignoreCase = true)
    return JioSaavnCipher.decryptUrl(enc, prefer320 = prefer320)
}
