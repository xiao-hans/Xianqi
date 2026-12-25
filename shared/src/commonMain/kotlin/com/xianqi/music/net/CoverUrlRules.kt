package com.xianqi.music.net

import com.xianqi.music.search.MusicSource

data class CoverRequest(
    val url: String,
    val referer: String = "",
)

/**
 * Pure Kotlin cover URL normalization, sizing, and header rules shared across
 * Android, iOS, and HarmonyOS. No platform APIs or HTTP dependencies.
 */
object CoverUrlRules {
    const val BILIBILI_REFERER = "https://www.bilibili.com/"
    private val kwcdnRegex = Regex("^https?://img\\d*\\.kwcdn\\.kuwo\\.cn/", RegexOption.IGNORE_CASE)
    private val private172Regex = Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\..*")
    private val neteaseParamRegex = Regex("[?&]param=[^&]*")
    private val audiusContentPathRegex =
        Regex("^/content/[A-Za-z0-9_-]{16,128}/(150x150|480x480|1000x1000)\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE)

    fun extractHost(url: String): String? {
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

    fun isSafePublicHttpsUrl(url: String): Boolean {
        val host = extractHost(url) ?: return false
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".localhost")) return false
        if (host == "0.0.0.0" || host == "[::1]" || host == "[::]") return false
        if (host.startsWith("127.") || host.startsWith("10.") ||
            host.startsWith("192.168.") || host.startsWith("169.254.") ||
            private172Regex.matches(host)
        ) {
            return false
        }
        return true
    }

    fun normalizeHttpsUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val fixed = when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.startsWith("https://", ignoreCase = true) -> "https://" + trimmed.substring(8)
            else -> return ""
        }
        return fixed.takeIf(::isSafePublicHttpsUrl).orEmpty()
    }

    fun normalizeKuwoArtwork(albumPic: String, artistPic: String): String {
        val raw = when {
            albumPic.isNotEmpty() -> "https://img1.kuwo.cn/star/albumcover/$albumPic"
            artistPic.isNotEmpty() -> "https://img1.kuwo.cn/star/starheads/$artistPic"
            else -> return ""
        }
        val fixed = raw.replaceFirst(kwcdnRegex, "https://img1.kuwo.cn/")
            .replaceFirst("http://", "https://", ignoreCase = true)
        val host = extractHost(fixed) ?: return ""
        return if (host.endsWith(".kuwo.cn") && isSafePublicHttpsUrl(fixed)) fixed else ""
    }

    fun normalizeKuwoCoverUrl(raw: String, thumbnail: Boolean): String {
        val fixed = normalizeHttpsUrl(raw.replaceFirst(kwcdnRegex, "https://img1.kuwo.cn/"))
        if (fixed.isEmpty()) return ""
        val host = extractHost(fixed) ?: return ""
        if (!host.endsWith(".kuwo.cn")) return ""
        return if (thumbnail) {
            fixed
        } else {
            fixed
                .replace("/star/albumcover/120/", "/star/albumcover/500/")
                .replace("/star/starheads/120/", "/star/starheads/180/")
        }
    }

    fun normalizeBilibiliArtwork(raw: String): String = normalizeHttpsUrl(raw)

    fun resolveCoverRequest(
        source: MusicSource,
        artwork: String,
        thumbnail: Boolean,
    ): CoverRequest? {
        if (artwork.isBlank()) return null
        return when (source) {
            MusicSource.Cloud -> {
                val base = normalizeHttpsUrl(artwork).replace(neteaseParamRegex, "")
                if (base.isEmpty()) return null
                val sep = if ('?' in base) "&" else "?"
                val sized = if (thumbnail) "${base}${sep}param=144y144" else "${base}${sep}param=600y600"
                CoverRequest(sized)
            }
            MusicSource.Kuwo -> {
                val url = normalizeKuwoCoverUrl(artwork, thumbnail)
                if (url.isEmpty()) null else CoverRequest(url)
            }
            MusicSource.Bilibili -> {
                val base = normalizeBilibiliArtwork(artwork)
                if (base.isEmpty()) return null
                val host = extractHost(base).orEmpty()
                val sized = if (host.endsWith(".hdslb.com") && '@' !in base) {
                    base + if (thumbnail) "@180w_180h_1c.webp" else "@600w_600h_1c.webp"
                } else {
                    base
                }
                CoverRequest(sized, referer = BILIBILI_REFERER)
            }
            MusicSource.JioSaavn -> {
                val base = normalizeHttpsUrl(artwork)
                if (base.isEmpty()) return null
                val sized = if (thumbnail) base else base.replace("150x150", "500x500")
                CoverRequest(sized)
            }
            MusicSource.Audius -> {
                val base = normalizeHttpsUrl(artwork)
                if (base.isEmpty()) return null
                val sized = if (thumbnail) base.replace("/480x480", "/150x150") else base
                CoverRequest(sized)
            }
            else -> null
        }
    }

    /**
     * Exact host check for native bridge cover fetches (iOS/HarmonyOS).
     * Allows only known public image CDN domains for built-in sources.
     */
    fun isAllowedNativeCoverHost(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h.isEmpty()) return false
        return h.endsWith(".music.126.net") ||
            h.endsWith(".kuwo.cn") ||
            h.endsWith(".hdslb.com") ||
            h.endsWith(".saavncdn.com") ||
            h.endsWith(".audius.co") ||
            h.endsWith(".audius.rocks") ||
            h.endsWith(".creatornode.audius.co") ||
            h.endsWith(".audius-content.xyz") ||
            h.endsWith(".audiusindex.org") ||
            h.endsWith(".open-audio-validator.com") ||
            h.endsWith(".figment.io") ||
            h.endsWith(".monophonic.digital") ||
            h.endsWith(".theblueprint.xyz") ||
            h.endsWith(".staked.cloud") ||
            h.endsWith(".altego.net") ||
            h.endsWith(".soundmaxx.xyz") ||
            h == "audius-nodes.com" ||
            h.endsWith(".audius-nodes.com") ||
            h.endsWith(".stuffisup.com")
    }

    /** Matches decentralized Audius artwork content paths without query strings or fragments. */
    fun isAudiusArtworkContentUrl(url: String): Boolean {
        if (!isSafePublicHttpsUrl(url)) return false
        if ('?' in url || '#' in url) return false
        val withoutScheme = url.removePrefix("https://")
        val slashIdx = withoutScheme.indexOf('/')
        if (slashIdx < 0) return false
        return audiusContentPathRegex.matches(withoutScheme.substring(slashIdx))
    }

    private fun extractOrigin(url: String): String? {
        val normalized = normalizeHttpsUrl(url)
        if (normalized.isEmpty() || '?' in normalized || '#' in normalized) return null
        val withoutScheme = normalized.removePrefix("https://")
        val origin = "https://" + withoutScheme.substringBefore('/')
        return origin.takeIf(::isSafePublicHttpsUrl)
    }

    /** Returns primary cover URL followed by up to 3 distinct safe Audius mirror URLs. */
    fun resolveCoverCandidates(
        source: MusicSource,
        artwork: String,
        thumbnail: Boolean,
        mirrors: List<String> = emptyList(),
    ): List<CoverRequest> {
        val primary = resolveCoverRequest(source, artwork, thumbnail) ?: return emptyList()
        if (source != MusicSource.Audius || mirrors.isEmpty() || !isAudiusArtworkContentUrl(primary.url)) {
            return listOf(primary)
        }
        val path = "/" + primary.url.removePrefix("https://").substringAfter('/')
        val seen = mutableSetOf(primary.url)
        return buildList {
            add(primary)
            for (rawMirror in mirrors.take(3)) {
                val origin = extractOrigin(rawMirror) ?: continue
                val candidateUrl = origin + path
                if (isSafePublicHttpsUrl(candidateUrl) &&
                    isAudiusArtworkContentUrl(candidateUrl) &&
                    seen.add(candidateUrl)
                ) {
                    add(CoverRequest(candidateUrl, primary.referer))
                }
            }
        }
    }

    /** Full cover URL guard for native bridges: known CDN host OR strict Audius artwork content path. */
    fun isAllowedNativeCoverUrl(url: String): Boolean {
        if (!isSafePublicHttpsUrl(url)) return false
        val host = extractHost(url) ?: return false
        return isAllowedNativeCoverHost(host) || isAudiusArtworkContentUrl(url)
    }
}
