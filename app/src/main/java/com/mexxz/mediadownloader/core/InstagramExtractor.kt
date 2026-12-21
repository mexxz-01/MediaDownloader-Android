package com.mexxz.mediadownloader.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale

object InstagramExtractor {
    private const val IG_APP_ID = "936619743392459"

    @Volatile
    private lateinit var appContext: Context

    @Volatile
    private lateinit var httpHelper: OkHttpNewPipeDownloader

    fun init(context: Context, helper: OkHttpNewPipeDownloader) {
        appContext = context.applicationContext
        httpHelper = helper
    }

    private fun client() = httpHelper.client
    private fun authCookies(): String = httpHelper.instagramCookiesProvider().trim()

    fun isInstagramUrl(input: String): Boolean {
        return Regex(
            """(?:https?://)?(?:www\.|m\.|dd)?(?:instagram\.com|instagr\.am)/""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(input)
    }

    fun extractShortcode(url: String): String? {
        val match = Regex("""/(?:reel|reels|p|tv)/([A-Za-z0-9_-]{5,})""", RegexOption.IGNORE_CASE)
            .find(url)
            ?.groupValues
            ?.getOrNull(1)
        return match?.takeIf { it.isNotBlank() }
    }

    suspend fun fetchVideoDetails(rawUrl: String): VideoDownloadDetails = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
            .replace("ddinstagram.com", "www.instagram.com", ignoreCase = true)
            .replace("instagr.am", "www.instagram.com", ignoreCase = true)
        val shortcode = extractShortcode(cleanUrl)
        val cookies = authCookies()

        // Strategy 1: Instagram ?__a=1&__d=dis JSON API (works well with cookies or public reels)
        if (!shortcode.isNullOrBlank()) {
            val apiResult = runCatching { fetchFromJsonApi(shortcode, cleanUrl, cookies) }
            val apiDetails = apiResult.getOrNull()
            if (apiDetails != null && apiDetails.options.isNotEmpty()) {
                return@withContext apiDetails
            }
        }

        // Strategy 2: Instagram /embed/captioned/ HTML (very reliable for public posts & reels)
        if (!shortcode.isNullOrBlank()) {
            val embedResult = runCatching { fetchFromEmbed(shortcode, cleanUrl, cookies) }
            val embedDetails = embedResult.getOrNull()
            if (embedDetails != null && embedDetails.options.isNotEmpty()) {
                return@withContext embedDetails
            }
        }

        // Strategy 3: Direct webpage scrape (OpenGraph + inline JSON video_url)
        val pageResult = runCatching { fetchFromWebPage(cleanUrl, shortcode, cookies) }
        val pageDetails = pageResult.getOrNull()
        if (pageDetails != null && pageDetails.options.isNotEmpty()) {
            return@withContext pageDetails
        }

        // Strategy 4: Headless WebView network sniffer fallback
        if (::appContext.isInitialized) {
            val sniffed = WebViewSniffer.sniff(appContext, cleanUrl, timeoutMs = 13_000L)
            if (sniffed.mediaUrls.isNotEmpty()) {
                val options = sniffed.mediaUrls.mapIndexed { idx, (mUrl, hdrs) ->
                    val isHls = mUrl.contains(".m3u8", ignoreCase = true)
                    val container = if (isHls) DownloadContainer.TS else DownloadContainer.MP4
                    VideoDownloadOption(
                        container = container,
                        qualityLabel = if (isHls) "HD • HLS Stream #${idx + 1}" else "HD • Instagram Video #${idx + 1}",
                        height = 1080,
                        fps = 30,
                        isMuxedAlready = true,
                        videoStream = StreamSource(
                            url = mUrl,
                            contentLength = -1L,
                            bitrate = 0,
                            resolutionLabel = "1080p",
                            height = 1080,
                            fps = 30,
                            codec = if (isHls) "HLS" else "H.264",
                            formatSuffix = if (isHls) "m3u8" else "mp4",
                            headers = hdrs
                        ),
                        audioStream = null,
                        estimatedBytes = 0L
                    )
                }
                val item = VideoItem(
                    id = shortcode ?: cleanUrl.hashCode().toUInt().toString(),
                    url = cleanUrl,
                    title = sniffed.title?.takeIf { it.isNotBlank() } ?: "Instagram Video",
                    author = "@instagram",
                    durationSeconds = 0L,
                    thumbnailUrl = sniffed.thumbnailUrl,
                    platform = MediaPlatform.INSTAGRAM
                )
                return@withContext VideoDownloadDetails(video = item, options = options, subtitles = emptyList())
            }
        }

        throw IllegalStateException(
            "Unable to extract Instagram media. For private or age-restricted Reels/Stories, sign in via Accounts → Instagram."
        )
    }

    private fun fetchFromJsonApi(shortcode: String, canonicalUrl: String, cookies: String): VideoDownloadDetails {
        val apiUrl = "https://www.instagram.com/p/$shortcode/?__a=1&__d=dis"
        val reqBuilder = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("X-IG-App-ID", IG_APP_ID)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", canonicalUrl)
        if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)

        client().newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("IG API returned HTTP ${resp.code}")
            val raw = resp.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("{")) error("IG API returned non-JSON")
            val root = JSONObject(raw)

            val media = root.optJSONArray("items")?.optJSONObject(0)
                ?: root.optJSONObject("graphql")?.optJSONObject("shortcode_media")
                ?: error("Missing IG media node")

            val headers = buildStreamHeaders(canonicalUrl, cookies)
            val options = mutableListOf<VideoDownloadOption>()
            val photoUrls = mutableListOf<String>()

            // New v1 items format
            val videoVersions = media.optJSONArray("video_versions")
            if (videoVersions != null && videoVersions.length() > 0) {
                val seen = HashSet<String>()
                for (i in 0 until videoVersions.length()) {
                    val v = videoVersions.optJSONObject(i) ?: continue
                    val u = v.optString("url")
                    if (u.startsWith("http") && seen.add(u)) {
                        val h = v.optInt("height", 1080)
                        val w = v.optInt("width", 720)
                        val tier = minOf(w, h).takeIf { it > 0 } ?: 720
                        options += VideoDownloadOption(
                            container = DownloadContainer.MP4,
                            qualityLabel = "${tier}p • Instagram HD",
                            height = tier,
                            fps = 30,
                            isMuxedAlready = true,
                            videoStream = StreamSource(
                                url = u,
                                contentLength = -1L,
                                bitrate = 0,
                                resolutionLabel = "${tier}p",
                                height = tier,
                                fps = 30,
                                codec = "H.264",
                                formatSuffix = "mp4",
                                headers = headers
                            ),
                            audioStream = null,
                            estimatedBytes = 0L
                        )
                    }
                }
            }

            // Old graphql shortcode_media format
            val directVideoUrl = media.optString("video_url")
            if (directVideoUrl.startsWith("http") && options.isEmpty()) {
                options += mp4Option(directVideoUrl, "HD • Instagram Video", 1080, headers)
            }

            // Carousel support (carousel_media or edge_sidecar_to_children)
            val carouselArr = media.optJSONArray("carousel_media")
            if (carouselArr != null) {
                for (i in 0 until carouselArr.length()) {
                    val c = carouselArr.optJSONObject(i) ?: continue
                    val cVid = c.optJSONArray("video_versions")?.optJSONObject(0)?.optString("url").orEmpty()
                    if (cVid.startsWith("http")) {
                        options += mp4Option(cVid, "Slide ${i + 1} • Video", 1080, headers)
                    } else {
                        val cImg = c.optJSONObject("image_versions2")?.optJSONArray("candidates")
                            ?.optJSONObject(0)?.optString("url").orEmpty()
                        if (cImg.startsWith("http")) photoUrls += cImg
                    }
                }
            }
            val sidecar = media.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")
            if (sidecar != null) {
                for (i in 0 until sidecar.length()) {
                    val node = sidecar.optJSONObject(i)?.optJSONObject("node") ?: continue
                    val nVid = node.optString("video_url")
                    if (nVid.startsWith("http")) {
                        options += mp4Option(nVid, "Slide ${i + 1} • Video", 1080, headers)
                    } else {
                        val nImg = node.optString("display_url")
                        if (nImg.startsWith("http")) photoUrls += nImg
                    }
                }
            }

            if (photoUrls.isNotEmpty()) {
                options += VideoDownloadOption(
                    container = DownloadContainer.MP4,
                    qualityLabel = "Photo Carousel (${photoUrls.size} Slides)",
                    height = 1080,
                    fps = 30,
                    isMuxedAlready = true,
                    videoStream = null,
                    audioStream = null,
                    estimatedBytes = 0L,
                    photoUrls = photoUrls
                )
            }

            val username = media.optJSONObject("user")?.optString("username")
                ?: media.optJSONObject("owner")?.optString("username")
                ?: "instagram"
            val caption = media.optJSONObject("caption")?.optString("text")
                ?: media.optJSONObject("edge_media_to_caption")
                    ?.optJSONArray("edges")?.optJSONObject(0)
                    ?.optJSONObject("node")?.optString("text")
                ?: "Instagram by @$username ($shortcode)"
            val thumb = media.optJSONObject("image_versions2")?.optJSONArray("candidates")
                ?.optJSONObject(0)?.optString("url")
                ?.ifBlank { media.optString("display_url") }
                ?: media.optString("display_url").takeIf { it.isNotBlank() }
            val dur = media.optDouble("video_duration", 0.0).toLong()

            val item = VideoItem(
                id = shortcode,
                url = canonicalUrl,
                title = caption.trim().take(110).ifBlank { "Instagram by @$username" },
                author = "@$username",
                durationSeconds = dur,
                thumbnailUrl = thumb,
                platform = MediaPlatform.INSTAGRAM,
                photoUrls = photoUrls
            )

            return VideoDownloadDetails(
                video = item,
                options = options.sortedByDescending { it.height },
                subtitles = emptyList()
            )
        }
    }

    private fun fetchFromEmbed(shortcode: String, canonicalUrl: String, cookies: String): VideoDownloadDetails {
        val embedUrl = "https://www.instagram.com/p/$shortcode/embed/captioned/"
        val reqBuilder = Request.Builder()
            .url(embedUrl)
            .header("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
        if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)

        client().newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("IG embed returned HTTP ${resp.code}")
            val html = resp.body?.string().orEmpty()
            val headers = buildStreamHeaders(canonicalUrl, cookies)
            return parseInstagramHtml(html, shortcode, canonicalUrl, headers)
        }
    }

    private fun fetchFromWebPage(url: String, shortcode: String?, cookies: String): VideoDownloadDetails {
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
        if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)

        client().newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("IG page returned HTTP ${resp.code}")
            val html = resp.body?.string().orEmpty()
            val headers = buildStreamHeaders(url, cookies)
            return parseInstagramHtml(html, shortcode ?: url.hashCode().toUInt().toString(), url, headers)
        }
    }

    private fun parseInstagramHtml(
        html: String,
        id: String,
        canonicalUrl: String,
        headers: Map<String, String>
    ): VideoDownloadDetails {
        val videoUrls = linkedSetOf<String>()

        // 1. JSON video_url matches (escaped and unescaped)
        val jsonPatterns = listOf(
            Regex(""""video_url"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url_quality_hd"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url"\s*:\s*"([^"]+)""""),
            Regex(""""contentUrl"\s*:\s*"([^"]+)""""),
            Regex("""<meta[^>]+property=["']og:video(?::secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<video[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        )
        for (p in jsonPatterns) {
            p.findAll(html).forEach { m ->
                val cleaned = unescapeUrl(m.groupValues[1])
                if (cleaned.startsWith("http") && (cleaned.contains(".mp4") || cleaned.contains("video"))) {
                    videoUrls.add(cleaned)
                }
            }
        }

        val options = videoUrls.mapIndexed { idx, u ->
            mp4Option(
                url = u,
                label = if (idx == 0) "HD • Instagram MP4" else "Instagram Video #${idx + 1}",
                height = 1080 - (idx * 100).coerceAtMost(360),
                headers = headers
            )
        }

        val thumb = Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { unescapeUrl(it) }
            ?: Regex(""""display_url"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)?.let { unescapeUrl(it) }

        val title = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }
            ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.getOrNull(1)?.let { unescapeHtml(it).trim() }
            ?: "Instagram Post ($id)"

        val username = Regex(""""username"\s*:\s*"([A-Za-z0-9._]+)"""").find(html)?.groupValues?.getOrNull(1)
            ?.let { "@$it" } ?: "@instagram"

        val item = VideoItem(
            id = id,
            url = canonicalUrl,
            title = title.take(120),
            author = username,
            durationSeconds = 0L,
            thumbnailUrl = thumb,
            platform = MediaPlatform.INSTAGRAM
        )

        return VideoDownloadDetails(video = item, options = options, subtitles = emptyList())
    }

    private fun mp4Option(
        url: String,
        label: String,
        height: Int,
        headers: Map<String, String>
    ): VideoDownloadOption {
        return VideoDownloadOption(
            container = DownloadContainer.MP4,
            qualityLabel = label,
            height = height,
            fps = 30,
            isMuxedAlready = true,
            videoStream = StreamSource(
                url = url,
                contentLength = -1L,
                bitrate = 0,
                resolutionLabel = "${height}p",
                height = height,
                fps = 30,
                codec = "H.264",
                formatSuffix = "mp4",
                headers = headers
            ),
            audioStream = null,
            estimatedBytes = 0L
        )
    }

    private fun buildStreamHeaders(referer: String, cookies: String): Map<String, String> = buildMap {
        put("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
        put("Referer", referer)
        if (cookies.isNotBlank()) put("Cookie", cookies)
    }

    private fun unescapeUrl(raw: String): String {
        return raw
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u002F", "/")
            .replace("\\u003D", "=")
            .replace("\\\\u0026", "&")
            .replace("&amp;", "&")
    }

    private fun unescapeHtml(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}
