package com.mexxz.mediadownloader.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mexxz.mediadownloader.core.AdBlockEngine
import com.mexxz.mediadownloader.core.DownloadContainer
import com.mexxz.mediadownloader.core.MediaPlatform
import com.mexxz.mediadownloader.core.OkHttpNewPipeDownloader
import com.mexxz.mediadownloader.core.StreamSource
import com.mexxz.mediadownloader.core.UniversalWebExtractor
import com.mexxz.mediadownloader.core.VideoDownloadDetails
import com.mexxz.mediadownloader.core.VideoDownloadOption
import com.mexxz.mediadownloader.core.VideoItem
import com.mexxz.mediadownloader.ui.theme.CrimsonAccent
import com.mexxz.mediadownloader.ui.theme.SkyCyan
import com.mexxz.mediadownloader.ui.theme.SuccessGreen
import org.json.JSONArray
import org.json.JSONTokener
import java.net.URLEncoder
import java.util.Locale

data class SniffedBrowserMedia(
    val url: String,
    val title: String,
    val headers: Map<String, String>,
    val isHls: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserScreen(
    initialUrl: String = "https://duckduckgo.com",
    onClose: () -> Unit,
    onDownloadDetected: (VideoDownloadDetails) -> Unit,
    onExtractPageUrl: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var urlInput by remember { mutableStateOf(initialUrl) }
    var pageTitle by remember { mutableStateOf("Private Ad-Free Browser") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var shieldsEnabled by remember { mutableStateOf(true) }
    var blockedCount by remember { mutableIntStateOf(0) }
    var showMediaSheet by remember { mutableStateOf(false) }

    val detectedMedia = remember { mutableStateListOf<SniffedBrowserMedia>() }
    val seenUrls = remember { HashSet<String>() }

    fun registerMediaCandidate(rawUrl: String, headers: Map<String, String>) {
        val clean = rawUrl.trim()
        if (!clean.startsWith("http", ignoreCase = true)) return
        val lower = clean.lowercase(Locale.US)
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
            lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".css") ||
            lower.endsWith(".js") || lower.endsWith(".ts") || lower.contains(".ts?")
        ) {
            return
        }
        val isMedia = lower.contains(".mp4") ||
            lower.contains(".m3u8") ||
            lower.contains(".webm") ||
            lower.contains(".m4v") ||
            lower.contains("mime_type=video") ||
            lower.contains("videoplayback")
        if (isMedia && synchronized(seenUrls) { seenUrls.add(clean) }) {
            val isHls = lower.contains(".m3u8")
            detectedMedia.add(
                0,
                SniffedBrowserMedia(
                    url = clean,
                    title = pageTitle.ifBlank { "Browser Video" },
                    headers = headers,
                    isHls = isHls
                )
            )
        }
    }

    fun scanDomForVideos(view: WebView?, pageUrl: String) {
        val js = """
            (function() {
                var urls = [];
                document.querySelectorAll('video, source').forEach(function(el) {
                    if (el.src) urls.push(el.src);
                    if (el.currentSrc) urls.push(el.currentSrc);
                });
                return JSON.stringify({ title: document.title || '', urls: urls });
            })();
        """.trimIndent()
        view?.evaluateJavascript(js) { raw ->
            runCatching {
                val unquoted = if (raw != null && raw.startsWith("\"") && raw.endsWith("\"")) {
                    JSONTokener(raw).nextValue().toString()
                } else raw.orEmpty()
                val obj = org.json.JSONObject(unquoted)
                val t = obj.optString("title")
                if (t.isNotBlank()) pageTitle = t
                val arr = obj.optJSONArray("urls") ?: JSONArray()
                val ck = runCatching { CookieManager.getInstance().getCookie(pageUrl) }.getOrNull().orEmpty()
                val hdrs = buildMap {
                    put("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                    put("Referer", pageUrl)
                    if (ck.isNotBlank()) put("Cookie", ck)
                }
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i)
                    if (u.startsWith("http")) registerMediaCandidate(u, hdrs)
                }
            }
        }
    }

    fun navigateTo(rawInput: String) {
        focusManager.clearFocus()
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val dest = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            Regex("""^[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}(/.*)?$""").matches(trimmed) && !trimmed.contains(" ") ->
                "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        webView?.loadUrl(dest)
    }

    BackHandler {
        val wv = webView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A101D))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Brave-style Address & Shield Bar
            Surface(
                color = Color(0xFF131D31),
                tonalElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .displayCutoutPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Browser", tint = Color.White)
                        }

                        // Address Bar Pill
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(0xFF1E2B45),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(14.dp)
                                )
                                BasicTextField(
                                    value = urlInput,
                                    onValueChange = { urlInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(SkyCyan),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { navigateTo(urlInput) }),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Brave-style AdBlock Shield Pill
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (shieldsEnabled) CrimsonAccent.copy(alpha = 0.22f) else Color(0xFF23304A),
                            border = BorderStroke(
                                1.dp,
                                if (shieldsEnabled) CrimsonAccent else Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { shieldsEnabled = !shieldsEnabled }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "AdBlock Shield",
                                    tint = if (shieldsEnabled) CrimsonAccent else Color.Gray,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (shieldsEnabled) "$blockedCount" else "OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Quick Bookmarks + Nav Controls Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { webView?.goBack() },
                            enabled = canGoBack,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = if (canGoBack) Color.White else Color.Gray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { webView?.goForward() },
                            enabled = canGoForward,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (canGoForward) Color.White else Color.Gray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { if (isLoading) webView?.stopLoading() else webView?.reload() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                contentDescription = "Reload",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { navigateTo("https://duckduckgo.com") },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = "Home", tint = SkyCyan, modifier = Modifier.size(18.dp))
                        }

                        listOf(
                            "YouTube" to "https://m.youtube.com",
                            "TikTok" to "https://www.tiktok.com",
                            "Facebook" to "https://m.facebook.com",
                            "Search" to "https://duckduckgo.com"
                        ).forEach { (label, url) ->
                            FilterChip(
                                selected = currentUrl.contains(Uri.parse(url).host.orEmpty(), true),
                                onClick = { navigateTo(url) },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            if (isLoading && loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = CrimsonAccent,
                    trackColor = Color(0xFF1E2B45)
                )
            }

            // Ad-Free WebView
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            userAgentString = OkHttpNewPipeDownloader.MOBILE_USER_AGENT
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                                isLoading = newProgress < 100
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                if (!title.isNullOrBlank()) pageTitle = title
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val target = request?.url?.toString() ?: return false
                                if (!target.startsWith("http://", true) && !target.startsWith("https://", true)) {
                                    // Block intent:// or external ad app-launch hijacks when shields are ON
                                    if (shieldsEnabled) {
                                        blockedCount++
                                        return true
                                    }
                                }
                                if (shieldsEnabled) {
                                    val pageHost = runCatching { Uri.parse(currentUrl).host }.getOrNull()
                                    if (AdBlockEngine.isAdRequest(target, pageHost)) {
                                        blockedCount++
                                        return true
                                    }
                                }
                                return false
                            }

                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString() ?: return null
                                val pageHost = runCatching { Uri.parse(currentUrl).host }.getOrNull()

                                if (shieldsEnabled && AdBlockEngine.isAdRequest(reqUrl, pageHost)) {
                                    blockedCount++
                                    return AdBlockEngine.emptyResponse()
                                }

                                val hdrs = buildMap {
                                    put("User-Agent", OkHttpNewPipeDownloader.MOBILE_USER_AGENT)
                                    put("Referer", currentUrl)
                                    request.requestHeaders?.forEach { (k, v) ->
                                        if (!k.equals("User-Agent", true)) put(k, v)
                                    }
                                    val ck = runCatching { CookieManager.getInstance().getCookie(reqUrl) }.getOrNull()
                                    if (!ck.isNullOrBlank()) put("Cookie", ck)
                                }
                                registerMediaCandidate(reqUrl, hdrs)
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (!url.isNullOrBlank() && url != currentUrl) {
                                    currentUrl = url
                                    urlInput = url
                                    detectedMedia.clear()
                                    synchronized(seenUrls) { seenUrls.clear() }
                                }
                                canGoBack = view?.canGoBack() == true
                                canGoForward = view?.canGoForward() == true
                                if (shieldsEnabled) {
                                    view?.evaluateJavascript(AdBlockEngine.cosmeticShieldJs, null)
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                canGoBack = view?.canGoBack() == true
                                canGoForward = view?.canGoForward() == true
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    urlInput = url
                                }
                                if (shieldsEnabled) {
                                    view?.evaluateJavascript(AdBlockEngine.cosmeticShieldJs, null)
                                }
                                scanDomForVideos(view, currentUrl)
                            }
                        }

                        loadUrl(initialUrl)
                        webView = this
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        }

        // Floating "Download Media" Button
        FloatingActionButton(
            onClick = {
                scanDomForVideos(webView, currentUrl)
                showMediaSheet = true
            },
            containerColor = if (detectedMedia.isNotEmpty()) CrimsonAccent else Color(0xFF1E2B45),
            contentColor = Color.White,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = "Download Media")
                AnimatedVisibility(visible = detectedMedia.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                    Text(
                        text = "Media (${detectedMedia.size})",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    if (showMediaSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false },
            containerColor = Color(0xFF162033),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Detected Media on Page",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = pageTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = SkyCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Always allow full-page extraction (great for YouTube / TikTok / Facebook!)
                OutlinedButton(
                    onClick = {
                        showMediaSheet = false
                        onExtractPageUrl(currentUrl)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Extract Current Page (YT / TikTok / FB / Web)")
                }

                if (detectedMedia.isEmpty()) {
                    Text(
                        text = "No direct video stream intercepted yet. Tap Play on the video in the browser for 1 second, then tap this button again!",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1),
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(detectedMedia) { idx, item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF21304C),
                                border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (item.isHls) "HLS Stream (.m3u8) #${idx + 1}" else "Direct Video (.mp4) #${idx + 1}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White
                                        )
                                        Text(
                                            text = item.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Button(
                                        onClick = {
                                            showMediaSheet = false
                                            val details = buildDetailsFromSniffed(item, currentUrl, pageTitle)
                                            onDownloadDetected(details)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Save")
                                    }
                                }
                            }
                            if (idx < detectedMedia.lastIndex) {
                                HorizontalDivider(color = Color.Transparent, modifier = Modifier.height(2.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

private fun buildDetailsFromSniffed(
    media: SniffedBrowserMedia,
    pageUrl: String,
    pageTitle: String
): VideoDownloadDetails {
    val host = runCatching { Uri.parse(pageUrl).host.orEmpty().removePrefix("www.") }.getOrDefault("Web")
    val platform = if (UniversalWebExtractor.isFacebookUrl(pageUrl)) MediaPlatform.FACEBOOK else MediaPlatform.WEB
    val container = if (media.isHls) DownloadContainer.TS else DownloadContainer.MP4
    val cleanTitle = pageTitle.trim().ifBlank { "$host Video" }

    val videoItem = VideoItem(
        id = media.url.hashCode().toUInt().toString(),
        url = pageUrl,
        title = cleanTitle,
        author = host,
        durationSeconds = 0L,
        thumbnailUrl = null,
        platform = platform
    )
    val stream = StreamSource(
        url = media.url,
        contentLength = -1L,
        bitrate = 0,
        resolutionLabel = if (media.isHls) "HLS" else "HD",
        height = 720,
        fps = 30,
        codec = if (media.isHls) "HLS" else "H.264",
        formatSuffix = if (media.isHls) "m3u8" else "mp4",
        headers = media.headers
    )
    val option = VideoDownloadOption(
        container = container,
        qualityLabel = if (media.isHls) "HD • HLS Stream" else "HD • Direct MP4",
        height = 720,
        fps = 30,
        isMuxedAlready = true,
        videoStream = stream,
        audioStream = null,
        estimatedBytes = -1L
    )
    return VideoDownloadDetails(
        video = videoItem,
        options = listOf(option),
        subtitles = emptyList()
    )
}
