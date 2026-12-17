package com.mexxz.mediadownloader.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.util.Locale

object UniversalWebExtractor {

    @Volatile
    private lateinit var appContext: Context

    @Volatile
    private lateinit var httpHelper: OkHttpNewPipeDownloader

    fun init(context: Context, helper: OkHttpNewPipeDownloader) {
        appContext = context.applicationContext
        httpHelper = helper
    }

    private fun client() = httpHelper.client

    fun isFacebookUrl(url: String): Boolean {
        return Regex(
            """(?:https?://)?(?:www\.|m\.|mbasic\.|web\.|l\.)?(?:facebook\.com|fb\.watch|fb\.com)/""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(url)
    }

    fun detectPlatform(url: String): MediaPlatform {
        return if (isFacebookUrl(url)) MediaPlatform.FACEBOOK else MediaPlatform.WEB
    }

    suspend fun fetchVideoDetails(rawUrl: String): VideoDownloadDetails = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        val platform = detectPlatform(url)
        val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("Web")

        val reqCookies = if (platform == MediaPlatform.FACEBOOK) {
            httpHelper.facebookCookiesProvider().trim()
        } else ""

        // Layer 1: Fast HTTP HTML + Facebook JSON + Meta/OpenGraph + HTML5/HLS pattern scrape
        var pageTitle: String? = null
        var thumbUrl: String? = null
        var finalUrl = url
        var streamHeaders = mapOf(
            "User-Agent" to OkHttpNewPipeDownloader.USER_AGENT,
            "Referer" to url
        )
        val foundStreams = linkedMapOf<String, StreamSource>()

        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
            if (reqCookies.isNotBlank()) reqBuilder.header("Cookie", reqCookies)

            client().newCall(reqBuilder.build()).execute().use { resp ->
                finalUrl = resp.request.url.toString()
                val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.US)
                val setCookies = resp.headers("Set-Cookie").mapNotNull {
                    it.substringBefore(';').trim().takeIf { p -> p.contains('=') }
                }.joinToString("; ")
                val mergedCookie = listOf(reqCookies, setCookies).filter { it.isNotBlank() }.joinToString("; ")

                streamHeaders = buildMap {
                    put("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                    put("Referer", finalUrl)
                    if (mergedCookie.isNotBlank()) put("Cookie", mergedCookie)
                }

                // Direct video link pasted directly!
                if (contentType.startsWith("video/") || finalUrl.substringBefore('?').endsWith(".mp4", true) ||
                    finalUrl.substringBefore('?').endsWith(".webm", true)
                ) {
                    val ext = if (finalUrl.contains(".webm", true)) "webm" else "mp4"
                    foundStreams[finalUrl] = StreamSource(
                        url = finalUrl,
                        contentLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L,
                        bitrate = 0,
                        resolutionLabel = "Direct",
                        height = 1080,
                        fps = 30,
                        codec = ext.uppercase(Locale.US),
                        formatSuffix = ext,
                        headers = streamHeaders
                    )
                    return@use
                }

                val html = resp.body?.string().orEmpty()
                if (html.isNotBlank()) {
                    pageTitle = extractTitle(html)
                    thumbUrl = extractThumbnail(html, finalUrl)

                    if (platform == MediaPlatform.FACEBOOK) {
                        extractFacebookStreams(html, streamHeaders, foundStreams)
                    }
                    extractGenericHtmlStreams(html, finalUrl, streamHeaders, foundStreams)
                }
            }
        }

        // Layer 2: If static HTML found nothing (JS-rendered / adult / streaming players), run WebView sniffer
        if (foundStreams.isEmpty() && ::appContext.isInitialized) {
            val sniffed = WebViewSniffer.sniff(appContext, finalUrl)
            if (pageTitle.isNullOrBlank()) pageTitle = sniffed.title
            if (thumbUrl.isNullOrBlank()) thumbUrl = sniffed.thumbnailUrl
            for ((mediaUrl, hdrs) in sniffed.mediaUrls) {
                addDiscoveredUrl(mediaUrl, hdrs, foundStreams, labelHint = null, heightHint = 720)
            }
        }

        if (foundStreams.isEmpty()) {
            error("No downloadable video streams found on this page. If it requires login, sign in via Accounts Auth.")
        }

        // Expand any HLS master .m3u8 playlists into resolution options
        val options = mutableListOf<VideoDownloadOption>()
        val seenOptKeys = HashSet<String>()

        for (src in foundStreams.values) {
            if (src.formatSuffix == "m3u8") {
                val variants = parseHlsMasterIfApplicable(src)
                if (variants.isNotEmpty()) {
                    variants.forEach { v ->
                        val key = "HLS:${v.height}:${v.url}"
                        if (seenOptKeys.add(key)) {
                            options += VideoDownloadOption(
                                container = DownloadContainer.TS,
                                qualityLabel = if (v.height > 0) "${v.height}p • HLS Stream" else "HD • HLS Stream",
                                height = v.height.coerceAtLeast(720),
                                fps = 30,
                                isMuxedAlready = true,
                                videoStream = v,
                                audioStream = null,
                                estimatedBytes = -1L
                            )
                        }
                    }
                } else {
                    if (seenOptKeys.add("HLS:${src.url}")) {
                        options += VideoDownloadOption(
                            container = DownloadContainer.TS,
                            qualityLabel = src.resolutionLabel ?: "HD • HLS Stream",
                            height = src.height,
                            fps = 30,
                            isMuxedAlready = true,
                            videoStream = src,
                            audioStream = null,
                            estimatedBytes = -1L
                        )
                    }
                }
            } else {
                val container = if (src.formatSuffix == "webm") DownloadContainer.WEBM else DownloadContainer.MP4
                val key = "${container.name}:${src.url}"
                if (seenOptKeys.add(key)) {
                    val label = src.resolutionLabel?.takeIf { it.isNotBlank() }
                        ?: if (src.height >= 1080) "1080p HD" else if (src.height >= 720) "720p HD" else "SD"
                    options += VideoDownloadOption(
                        container = container,
                        qualityLabel = "$label • ${container.extension.uppercase(Locale.US)}",
                        height = src.height,
                        fps = 30,
                        isMuxedAlready = true,
                        videoStream = src,
                        audioStream = null,
                        estimatedBytes = src.contentLength.coerceAtLeast(0L)
                    )
                }
            }
        }

        val sortedOptions = options.sortedByDescending { it.height }
        val cleanTitle = pageTitle?.trim()?.takeIf { it.isNotBlank() } ?: "$host Video"
        val videoId = finalUrl.hashCode().toUInt().toString()

        val videoItem = VideoItem(
            id = videoId,
            url = finalUrl,
            title = cleanTitle,
            author = host,
            durationSeconds = 0L,
            thumbnailUrl = thumbUrl,
            platform = platform
        )

        VideoDownloadDetails(
            video = videoItem,
            options = sortedOptions,
            subtitles = emptyList()
        )
    }

    private fun extractFacebookStreams(
        html: String,
        headers: Map<String, String>,
        out: MutableMap<String, StreamSource>
    ) {
        val hdPatterns = listOf(
            Regex(""""playable_url_quality_hd"\s*:\s*"([^"]+)""""),
            Regex(""""browser_native_hd_url"\s*:\s*"([^"]+)""""),
            Regex("""hd_src\s*:\s*"([^"]+)"""")
        )
        val sdPatterns = listOf(
            Regex(""""playable_url"\s*:\s*"([^"]+)""""),
            Regex(""""browser_native_sd_url"\s*:\s*"([^"]+)""""),
            Regex("""sd_src\s*:\s*"([^"]+)"""")
        )
        for (p in hdPatterns) {
            p.findAll(html).forEach { m ->
                val raw = unescapeJsonUrl(m.groupValues[1])
                addDiscoveredUrl(raw, headers, out, "1080p HD (Facebook)", 1080)
            }
        }
        for (p in sdPatterns) {
            p.findAll(html).forEach { m ->
                val raw = unescapeJsonUrl(m.groupValues[1])
                addDiscoveredUrl(raw, headers, out, "720p SD (Facebook)", 720)
            }
        }
    }

    private fun extractGenericHtmlStreams(
        html: String,
        baseUrl: String,
        headers: Map<String, String>,
        out: MutableMap<String, StreamSource>
    ) {
        // 1. OpenGraph & Twitter meta tags
        val metaPatterns = listOf(
            Regex("""<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:video(?::secure_url|:url)?["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+name=["']twitter:player:stream["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        )
        for (p in metaPatterns) {
            p.findAll(html).forEach { m ->
                val resolved = resolveRelativeUrl(baseUrl, unescapeHtml(m.groupValues[1]))
                addDiscoveredUrl(resolved, headers, out, "HD Video", 720)
            }
        }

        // 2. HTML5 <video src="..."> & <source src="...">
        val tagPattern = Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        tagPattern.findAll(html).forEach { m ->
            val resolved = resolveRelativeUrl(baseUrl, unescapeHtml(m.groupValues[1]))
            addDiscoveredUrl(resolved, headers, out, null, 720)
        }

        // 3. JSON-LD contentUrl
        val jsonLdUrl = Regex(""""contentUrl"\s*:\s*"([^"]+)"""").findAll(html)
        jsonLdUrl.forEach { m ->
            val resolved = resolveRelativeUrl(baseUrl, unescapeJsonUrl(m.groupValues[1]))
            addDiscoveredUrl(resolved, headers, out, null, 720)
        }

        // 4. Direct .mp4 / .m3u8 / .webm URLs inside inline scripts/JSON
        val mediaRegex = Regex("""https?:\\?/\\?/[^\s"'<>\\]+?\.(?:mp4|m3u8|webm)(?:\?[^\s"'<>\\]*)?""", RegexOption.IGNORE_CASE)
        mediaRegex.findAll(html).take(20).forEach { m ->
            val clean = unescapeJsonUrl(m.value)
            val heightGuess = when {
                clean.contains("2160") || clean.contains("4k", true) -> 2160
                clean.contains("1080") -> 1080
                clean.contains("720") -> 720
                clean.contains("480") -> 480
                clean.contains("360") -> 360
                else -> 720
            }
            addDiscoveredUrl(clean, headers, out, "${heightGuess}p", heightGuess)
        }
    }

    private fun parseHlsMasterIfApplicable(master: StreamSource): List<StreamSource> {
        return runCatching {
            val reqBuilder = Request.Builder().url(master.url)
            master.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            client().newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val text = resp.body?.string().orEmpty()
                if (!text.contains("#EXT-X-STREAM-INF")) return emptyList()

                val lines = text.lines()
                val variants = mutableListOf<StreamSource>()
                var i = 0
                while (i < lines.size) {
                    val line = lines[i].trim()
                    if (line.startsWith("#EXT-X-STREAM-INF")) {
                        val resMatch = Regex("""RESOLUTION=\d+x(\d+)""").find(line)
                        val height = resMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 720
                        val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                        val nextUrlLine = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                        if (!nextUrlLine.isNullOrBlank()) {
                            val absUrl = resolveRelativeUrl(master.url, nextUrlLine)
                            variants += StreamSource(
                                url = absUrl,
                                contentLength = -1L,
                                bitrate = bw,
                                resolutionLabel = "${height}p",
                                height = height,
                                fps = 30,
                                codec = "HLS",
                                formatSuffix = "m3u8",
                                headers = master.headers
                            )
                        }
                    }
                    i++
                }
                variants.sortedByDescending { it.height }
            }
        }.getOrDefault(emptyList())
    }

    private fun addDiscoveredUrl(
        url: String,
        headers: Map<String, String>,
        out: MutableMap<String, StreamSource>,
        labelHint: String?,
        heightHint: Int
    ) {
        if (!url.startsWith("http", ignoreCase = true)) return
        val lower = url.substringBefore('?').lowercase(Locale.US)
        val suffix = when {
            lower.endsWith(".m3u8") || url.contains(".m3u8", true) -> "m3u8"
            lower.endsWith(".webm") -> "webm"
            else -> "mp4"
        }
        if (!out.containsKey(url)) {
            out[url] = StreamSource(
                url = url,
                contentLength = -1L,
                bitrate = 0,
                resolutionLabel = labelHint,
                height = heightHint,
                fps = 30,
                codec = suffix.uppercase(Locale.US),
                formatSuffix = suffix,
                headers = headers
            )
        }
    }

    private fun extractTitle(html: String): String? {
        Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { return unescapeHtml(it) }
        Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let { return unescapeHtml(it).trim() }
        return null
    }

    private fun extractThumbnail(html: String, baseUrl: String): String? {
        Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { return resolveRelativeUrl(baseUrl, unescapeHtml(it)) }
        Regex("""<video[^>]+poster=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { return resolveRelativeUrl(baseUrl, unescapeHtml(it)) }
        return null
    }

    private fun resolveRelativeUrl(base: String, target: String): String {
        if (target.startsWith("http://", true) || target.startsWith("https://", true)) return target
        return runCatching { URI(base).resolve(target).toString() }.getOrDefault(target)
    }

    private fun unescapeJsonUrl(raw: String): String {
        return raw
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\u003D", "=")
            .replace("&amp;", "&")
    }

    private fun unescapeHtml(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}
