package com.mexxz.mediadownloader.ui.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mexxz.mediadownloader.core.AdBlockEngine
import com.mexxz.mediadownloader.core.BrowserBookmark
import com.mexxz.mediadownloader.core.BrowserHistoryItem
import com.mexxz.mediadownloader.core.DownloadContainer
import com.mexxz.mediadownloader.core.MediaPlatform
import com.mexxz.mediadownloader.core.MediaStorageHelper
import com.mexxz.mediadownloader.core.OkHttpNewPipeDownloader
import com.mexxz.mediadownloader.core.SearchEngine
import com.mexxz.mediadownloader.core.StreamSource
import com.mexxz.mediadownloader.core.UniversalWebExtractor
import com.mexxz.mediadownloader.core.VideoDownloadDetails
import com.mexxz.mediadownloader.core.VideoDownloadOption
import com.mexxz.mediadownloader.core.VideoItem
import com.mexxz.mediadownloader.core.formatBytes
import com.mexxz.mediadownloader.ui.theme.CrimsonAccent
import com.mexxz.mediadownloader.ui.theme.SkyCyan
import com.mexxz.mediadownloader.ui.theme.SuccessGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONTokener
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID

data class SniffedBrowserMedia(
    val url: String,
    val title: String,
    val headers: Map<String, String>,
    val isHls: Boolean,
    val qualityLabel: String = if (isHls) "HLS Stream" else "MP4 Video",
    val height: Int = 720,
    val bitrateBps: Int = 0,
    val contentLength: Long = -1L,
    val durationSeconds: Long = 0L,
    val formatExt: String = if (isHls) "m3u8" else "mp4",
    val isProbed: Boolean = false
)

data class BrowserContextTarget(
    val linkUrl: String? = null,
    val imageUrl: String? = null,
    val label: String = "",
    val kind: String = "Link"
)

class BrowserTabState(
    val id: String = UUID.randomUUID().toString(),
    initialUrl: String = "https://www.google.com"
) {
    var webView: WebView? by mutableStateOf(null)
    var currentUrl: String by mutableStateOf(initialUrl)
    var urlInput: String by mutableStateOf(initialUrl)
    var pageTitle: String by mutableStateOf("New Tab")
    var domVideoHeight: Int by mutableIntStateOf(0)
    var domVideoDuration: Int by mutableIntStateOf(0)
    var loadProgress: Int by mutableIntStateOf(0)
    var isLoading: Boolean by mutableStateOf(false)
    var canGoBack: Boolean by mutableStateOf(false)
    var canGoForward: Boolean by mutableStateOf(false)
    val detectedMedia: SnapshotStateList<SniffedBrowserMedia> = mutableStateListOf()
    val seenUrls: HashSet<String> = HashSet()
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserScreen(
    initialUrl: String = "https://www.google.com",
    httpClient: OkHttpClient,
    bookmarks: List<BrowserBookmark> = emptyList(),
    browserHistory: List<BrowserHistoryItem> = emptyList(),
    searchEngine: SearchEngine = SearchEngine.GOOGLE,
    desktopModeDefault: Boolean = false,
    onAddBookmark: (String, String, String) -> Boolean = { _, _, _ -> false },
    onRemoveBookmark: (String) -> Unit = {},
    onRecordVisit: (String, String) -> Unit = { _, _ -> },
    onRemoveHistoryItem: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onSearchEngineChange: (SearchEngine) -> Unit = {},
    adBlockWhitelist: Set<String> = emptySet(),
    onToggleAdBlockHost: (String) -> Unit = {},
    onClose: () -> Unit,
    onDownloadDetected: (VideoDownloadDetails) -> Unit,
    onExtractPageUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val tabs = remember { mutableStateListOf(BrowserTabState(initialUrl = initialUrl)) }
    var activeTabId by remember { mutableStateOf(tabs.first().id) }
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var shieldsEnabled by remember { mutableStateOf(true) }
    var blockedCount by remember { mutableIntStateOf(0) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showBrowserMenu by remember { mutableStateOf(false) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var contextTarget by remember { mutableStateOf<BrowserContextTarget?>(null) }
    var isDesktopMode by remember { mutableStateOf(desktopModeDefault) }
    var isIncognito by remember { mutableStateOf(false) }
    var isProbingMedia by remember { mutableStateOf(false) }
    val isCurrentBookmarked = bookmarks.any { it.url.equals(activeTab.currentUrl.trim(), ignoreCase = true) }
    val currentHost = runCatching { Uri.parse(activeTab.currentUrl).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
    val isSiteWhitelisted = currentHost.isNotBlank() && adBlockWhitelist.contains(currentHost)
    val effectiveShields = shieldsEnabled && !isSiteWhitelisted

    fun printCurrentPageToPdf() {
        val wv = activeTab.webView ?: return
        runCatching {
            val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
            val jobName = (activeTab.pageTitle.ifBlank { "WebPage" }).take(40)
            val adapter = wv.createPrintDocumentAdapter(jobName)
            pm.print(jobName, adapter, PrintAttributes.Builder().build())
        }.onFailure {
            Toast.makeText(context, "PDF export unavailable on this device", Toast.LENGTH_SHORT).show()
        }
    }

    fun activateReaderMode() {
        val js = """
            (function(){
                var el = document.querySelector('article') || document.querySelector('main') || document.body;
                var txt = el ? el.innerHTML : '';
                if (!txt) return;
                document.body.innerHTML = '<div style="max-width:720px;margin:0 auto;padding:24px 18px;background:#0f172a;color:#e2e8f0;font-family:sans-serif;line-height:1.7;font-size:17px;">' + txt + '</div>';
                document.body.style.background = '#0f172a';
                var imgs = document.querySelectorAll('img');
                for (var i = 0; i < imgs.length; i++) { imgs[i].style.maxWidth = '100%'; imgs[i].style.height = 'auto'; }
            })();
        """.trimIndent()
        activeTab.webView?.evaluateJavascript(js, null)
        Toast.makeText(context, "Reader Mode enabled (reload to exit)", Toast.LENGTH_SHORT).show()
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    fun shareText(text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun downloadImageFromBrowser(imageUrl: String) {
        Toast.makeText(context, "Saving image...", Toast.LENGTH_SHORT).show()
        scope.launch(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url(imageUrl)
                    .header("User-Agent", OkHttpNewPipeDownloader.MOBILE_USER_AGENT)
                    .header("Referer", activeTab.currentUrl)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val body = resp.body ?: error("Empty image response")
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    val ext = when {
                        contentType.contains("png") -> "png"
                        contentType.contains("webp") -> "webp"
                        contentType.contains("gif") -> "gif"
                        else -> "jpg"
                    }
                    val mime = when (ext) {
                        "png" -> "image/png"
                        "webp" -> "image/webp"
                        "gif" -> "image/gif"
                        else -> "image/jpeg"
                    }
                    val fileName = "browser_img_${System.currentTimeMillis()}.$ext"
                    val tmp = File(context.cacheDir, fileName)
                    body.byteStream().use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    try {
                        MediaStorageHelper.saveToDownloads(context, tmp, fileName, mime)
                    } finally {
                        tmp.delete()
                    }
                }
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Image saved to Downloads!", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Save failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun openBackgroundTab(url: String) {
        val newTab = BrowserTabState(initialUrl = url)
        tabs.add(newTab)
        Toast.makeText(context, "Opened in background tab (${tabs.size})", Toast.LENGTH_SHORT).show()
    }

    // Google live search suggestions state
    var isAddressFocused by remember { mutableStateOf(false) }
    val suggestions = remember { mutableStateListOf<String>() }

    DisposableEffect(Unit) {
        onDispose {
            tabs.forEach { tab ->
                runCatching {
                    tab.webView?.stopLoading()
                    tab.webView?.destroy()
                }
            }
        }
    }

    fun openNewTab(url: String = "https://www.google.com") {
        val newTab = BrowserTabState(initialUrl = url)
        tabs.add(newTab)
        activeTabId = newTab.id
        showTabsSheet = false
    }

    fun closeTab(tabId: String) {
        val idx = tabs.indexOfFirst { it.id == tabId }
        if (idx < 0) return
        val removing = tabs[idx]
        runCatching {
            removing.webView?.stopLoading()
            removing.webView?.destroy()
        }
        tabs.removeAt(idx)
        if (tabs.isEmpty()) {
            val fresh = BrowserTabState(initialUrl = "https://www.google.com")
            tabs.add(fresh)
            activeTabId = fresh.id
        } else if (activeTabId == tabId) {
            activeTabId = tabs[idx.coerceAtMost(tabs.lastIndex)].id
        }
    }

    fun inferQualityFromUrl(url: String): Pair<Int, String?> {
        val lower = url.lowercase(Locale.US)
        return when {
            lower.contains("2160") || lower.contains("4k") -> 2160 to "4K 2160p"
            lower.contains("1440") || lower.contains("2k") -> 1440 to "2K 1440p"
            lower.contains("1080") -> 1080 to "1080p Full HD"
            lower.contains("720") -> 720 to "720p HD"
            lower.contains("480") -> 480 to "480p SD"
            lower.contains("360") -> 360 to "360p"
            else -> 0 to null
        }
    }

    fun registerMediaCandidate(tab: BrowserTabState, rawUrl: String, headers: Map<String, String>) {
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
        if (isMedia && synchronized(tab.seenUrls) { tab.seenUrls.add(clean) }) {
            val isHls = lower.contains(".m3u8")
            val isWebm = lower.substringBefore('?').endsWith(".webm")
            val (urlH, urlLabel) = inferQualityFromUrl(clean)
            val bestH = if (urlH > 0) urlH else if (tab.domVideoHeight > 0) tab.domVideoHeight else 720
            val fmt = if (isHls) "HLS" else if (isWebm) "WEBM" else "MP4"
            val qLabel = urlLabel ?: if (bestH > 0) "${bestH}p • $fmt" else fmt

            val newItem = SniffedBrowserMedia(
                url = clean,
                title = tab.pageTitle.ifBlank { "Browser Video" },
                headers = headers,
                isHls = isHls,
                qualityLabel = qLabel,
                height = bestH,
                durationSeconds = tab.domVideoDuration.toLong(),
                formatExt = if (isHls) "m3u8" else if (isWebm) "webm" else "mp4"
            )
            mainHandler.post {
                if (tab.detectedMedia.none { it.url == clean }) {
                    tab.detectedMedia.add(0, newItem)
                }
            }
        }
    }

    fun scanDomForVideos(tab: BrowserTabState, view: WebView?, pageUrl: String) {
        val js = """
            (function() {
                var urls = [];
                var maxH = 0;
                var dur = 0;
                document.querySelectorAll('video, source').forEach(function(el) {
                    if (el.src) urls.push(el.src);
                    if (el.currentSrc) urls.push(el.currentSrc);
                    if (el.videoHeight && el.videoHeight > maxH) maxH = el.videoHeight;
                    if (el.duration && isFinite(el.duration) && el.duration > dur) dur = Math.floor(el.duration);
                });
                return JSON.stringify({ title: document.title || '', urls: urls, height: maxH, duration: dur });
            })();
        """.trimIndent()
        view?.evaluateJavascript(js) { raw ->
            runCatching {
                val unquoted = if (raw != null && raw.startsWith("\"") && raw.endsWith("\"")) {
                    JSONTokener(raw).nextValue().toString()
                } else raw.orEmpty()
                val obj = org.json.JSONObject(unquoted)
                val t = obj.optString("title")
                if (t.isNotBlank()) tab.pageTitle = t
                val h = obj.optInt("height", 0)
                if (h > 0) tab.domVideoHeight = h
                val d = obj.optInt("duration", 0)
                if (d > 0) tab.domVideoDuration = d

                val arr = obj.optJSONArray("urls") ?: JSONArray()
                val ck = runCatching { CookieManager.getInstance().getCookie(pageUrl) }.getOrNull().orEmpty()
                val hdrs = buildMap {
                    put("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                    put("Referer", pageUrl)
                    if (ck.isNotBlank()) put("Cookie", ck)
                }
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i)
                    if (u.startsWith("http")) registerMediaCandidate(tab, u, hdrs)
                }
            }
        }
    }

    // Live Google Search Suggestions while typing in address bar
    LaunchedEffect(activeTab.urlInput, isAddressFocused) {
        val text = activeTab.urlInput.trim()
        if (!isAddressFocused || text.length < 2 || text.startsWith("http://", true) || text.startsWith("https://", true)) {
            suggestions.clear()
            return@LaunchedEffect
        }
        delay(220L)
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(text, "UTF-8")
                val req = Request.Builder()
                    .url("https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded")
                    .header("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    val arr = JSONArray(body)
                    val items = arr.optJSONArray(1) ?: return@use emptyList()
                    buildList {
                        for (i in 0 until minOf(items.length(), 6)) {
                            val s = items.optString(i)
                            if (s.isNotBlank()) add(s)
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
        suggestions.clear()
        suggestions.addAll(fetched)
    }

    // Probe unprobed media entries when the bottom sheet opens
    LaunchedEffect(showMediaSheet, activeTab.id, activeTab.detectedMedia.size) {
        if (!showMediaSheet) return@LaunchedEffect
        val pending = activeTab.detectedMedia.filter { !it.isProbed }
        if (pending.isEmpty()) return@LaunchedEffect

        isProbingMedia = true
        withContext(Dispatchers.IO) {
            for (item in pending) {
                runCatching {
                    if (item.isHls) {
                        val req = Request.Builder().url(item.url).apply {
                            item.headers.forEach { (k, v) -> header(k, v) }
                        }.build()
                        httpClient.newCall(req).execute().use { resp ->
                            val text = resp.body?.string().orEmpty()
                            if (text.contains("#EXT-X-STREAM-INF")) {
                                val variants = parseHlsMasterVariants(item, text)
                                withContext(Dispatchers.Main) {
                                    val idx = activeTab.detectedMedia.indexOfFirst { it.url == item.url }
                                    if (idx >= 0) activeTab.detectedMedia.removeAt(idx)
                                    variants.forEach { v ->
                                        if (synchronized(activeTab.seenUrls) { activeTab.seenUrls.add(v.url) }) {
                                            activeTab.detectedMedia.add(v)
                                        }
                                    }
                                    activeTab.detectedMedia.sortByDescending { it.height }
                                }
                            } else {
                                val segCount = text.lines().count { it.isNotBlank() && !it.startsWith("#") }
                                withContext(Dispatchers.Main) {
                                    val idx = activeTab.detectedMedia.indexOfFirst { it.url == item.url }
                                    if (idx >= 0) {
                                        activeTab.detectedMedia[idx] = item.copy(
                                            qualityLabel = "${item.height}p • HLS ($segCount segments)",
                                            isProbed = true
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val probeReq = Request.Builder()
                            .url(item.url)
                            .apply { item.headers.forEach { (k, v) -> header(k, v) } }
                            .header("Range", "bytes=0-0")
                            .build()
                        httpClient.newCall(probeReq).execute().use { resp ->
                            val rangeLen = resp.header("Content-Range")
                                ?.substringAfter('/', "")
                                ?.trim()
                                ?.toLongOrNull()
                            val len = rangeLen ?: resp.header("Content-Length")?.toLongOrNull() ?: -1L
                            withContext(Dispatchers.Main) {
                                val idx = activeTab.detectedMedia.indexOfFirst { it.url == item.url }
                                if (idx >= 0) {
                                    activeTab.detectedMedia[idx] = item.copy(
                                        contentLength = len,
                                        isProbed = true
                                    )
                                }
                            }
                        }
                    }
                }.onFailure {
                    withContext(Dispatchers.Main) {
                        val idx = activeTab.detectedMedia.indexOfFirst { it.url == item.url }
                        if (idx >= 0) activeTab.detectedMedia[idx] = item.copy(isProbed = true)
                    }
                }
            }
        }
        isProbingMedia = false
    }

    fun navigateTo(rawInput: String) {
        focusManager.clearFocus()
        suggestions.clear()
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val dest = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            Regex("""^[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}(/.*)?$""").matches(trimmed) && !trimmed.contains(" ") ->
                "https://$trimmed"
            else -> searchEngine.buildSearchUrl(URLEncoder.encode(trimmed, "UTF-8"))
        }
        activeTab.webView?.loadUrl(dest)
    }

    BackHandler {
        val wv = activeTab.webView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else if (tabs.size > 1) {
            closeTab(activeTab.id)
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
                        IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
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
                                    value = activeTab.urlInput,
                                    onValueChange = { activeTab.urlInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(SkyCyan),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(onGo = { navigateTo(activeTab.urlInput) }),
                                    modifier = Modifier
                                        .weight(1f)
                                        .onFocusChanged { isAddressFocused = it.isFocused }
                                )
                                if (isAddressFocused && activeTab.urlInput.isNotEmpty()) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = "Clear",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { activeTab.urlInput = "" }
                                    )
                                }
                            }
                        }

                        // Tab Switcher Counter Pill (Brave/Chrome style)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1E2B45),
                            border = BorderStroke(1.5.dp, SkyCyan),
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showTabsSheet = true }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "${tabs.size}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = Color.White
                                )
                            }
                        }

                        // AdBlock Shield Pill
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
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = "AdBlock Shield",
                                    tint = if (shieldsEnabled) CrimsonAccent else Color.Gray,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (shieldsEnabled) "$blockedCount" else "OFF",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Live Google Search Suggestions Dropdown
                    if (isAddressFocused && suggestions.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF1A263D),
                            border = BorderStroke(1.dp, SkyCyan.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                suggestions.forEachIndexed { idx, s ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                activeTab.urlInput = s
                                                navigateTo(s)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            tint = SkyCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = s,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (idx < suggestions.lastIndex) {
                                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                                    }
                                }
                            }
                        }
                    }

                    // Nav Controls + Quick Bookmarks + New Tab (+)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { activeTab.webView?.goBack() },
                            enabled = activeTab.canGoBack,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = if (activeTab.canGoBack) Color.White else Color.Gray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { activeTab.webView?.goForward() },
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Forward",
                                tint = if (activeTab.canGoForward) Color.White else Color.Gray,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { if (activeTab.isLoading) activeTab.webView?.stopLoading() else activeTab.webView?.reload() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (activeTab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                contentDescription = "Reload",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { navigateTo(searchEngine.homeUrl) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Home, contentDescription = "Home", tint = SkyCyan, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                if (isCurrentBookmarked) {
                                    onRemoveBookmark(activeTab.currentUrl)
                                } else {
                                    onAddBookmark(activeTab.pageTitle, activeTab.currentUrl, "Saved")
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (isCurrentBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Bookmark",
                                tint = if (isCurrentBookmarked) CrimsonAccent else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { openNewTab(searchEngine.homeUrl) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "New Tab", tint = CrimsonAccent, modifier = Modifier.size(20.dp))
                        }
                        Box {
                            IconButton(
                                onClick = { showBrowserMenu = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.MoreVert,
                                    contentDescription = "Browser Tools",
                                    tint = if (isIncognito) CrimsonAccent else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = showBrowserMenu,
                                onDismissRequest = { showBrowserMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Bookmarks & Video Sites") },
                                    leadingIcon = { Icon(Icons.Rounded.Bookmark, null) },
                                    onClick = { showBrowserMenu = false; showBookmarksSheet = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("History (${browserHistory.size})") },
                                    leadingIcon = { Icon(Icons.Rounded.History, null) },
                                    onClick = { showBrowserMenu = false; showHistorySheet = true }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isDesktopMode) "Desktop Site: ON" else "Desktop Site: OFF") },
                                    leadingIcon = { Icon(Icons.Rounded.Computer, null, tint = if (isDesktopMode) SkyCyan else MaterialTheme.colorScheme.onSurface) },
                                    onClick = {
                                        showBrowserMenu = false
                                        isDesktopMode = !isDesktopMode
                                        val ua = if (isDesktopMode) {
                                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                                        } else {
                                            OkHttpNewPipeDownloader.MOBILE_USER_AGENT
                                        }
                                        activeTab.webView?.settings?.userAgentString = ua
                                        activeTab.webView?.reload()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isIncognito) "Incognito: ON" else "Incognito: OFF") },
                                    leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null, tint = if (isIncognito) CrimsonAccent else MaterialTheme.colorScheme.onSurface) },
                                    onClick = {
                                        showBrowserMenu = false
                                        isIncognito = !isIncognito
                                    }
                                )
                                HorizontalDivider()
                                SearchEngine.entries.forEach { engine ->
                                    DropdownMenuItem(
                                        text = { Text("Search: ${engine.label}${if (engine == searchEngine) " ✓" else ""}") },
                                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = if (engine == searchEngine) SkyCyan else MaterialTheme.colorScheme.onSurfaceVariant) },
                                        onClick = {
                                            showBrowserMenu = false
                                            onSearchEngineChange(engine)
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Find in Page") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = SkyCyan) },
                                    onClick = { showBrowserMenu = false; showFindBar = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Reader Mode") },
                                    leadingIcon = { Icon(Icons.Rounded.Movie, null) },
                                    onClick = { showBrowserMenu = false; activateReaderMode() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save Page as PDF") },
                                    leadingIcon = { Icon(Icons.Rounded.Download, null, tint = SuccessGreen) },
                                    onClick = { showBrowserMenu = false; printCurrentPageToPdf() }
                                )
                                if (currentHost.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (isSiteWhitelisted) "AdBlock for $currentHost: OFF"
                                                else "AdBlock for $currentHost: ON"
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Shield,
                                                null,
                                                tint = if (isSiteWhitelisted) Color.Gray else SuccessGreen
                                            )
                                        },
                                        onClick = {
                                            showBrowserMenu = false
                                            onToggleAdBlockHost(currentHost)
                                            activeTab.webView?.reload()
                                        }
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Clear Cache & Cookies") },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        showBrowserMenu = false
                                        activeTab.webView?.clearCache(true)
                                        runCatching { CookieManager.getInstance().removeAllCookies(null) }
                                        runCatching { CookieManager.getInstance().flush() }
                                    }
                                )
                            }
                        }

                        listOf(
                            "Google" to "https://www.google.com",
                            "YouTube" to "https://m.youtube.com",
                            "TikTok" to "https://www.tiktok.com",
                            "Instagram" to "https://www.instagram.com",
                            "Facebook" to "https://m.facebook.com"
                        ).forEach { (label, url) ->
                            FilterChip(
                                selected = activeTab.currentUrl.contains(Uri.parse(url).host.orEmpty(), true),
                                onClick = { navigateTo(url) },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            if (activeTab.isLoading && activeTab.loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { activeTab.loadProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = CrimsonAccent,
                    trackColor = Color(0xFF1E2B45)
                )
            }

            if (showFindBar) {
                Surface(
                    color = Color(0xFF162033),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BasicTextField(
                            value = findQuery,
                            onValueChange = {
                                findQuery = it
                                if (it.isBlank()) activeTab.webView?.clearMatches()
                                else activeTab.webView?.findAllAsync(it)
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            cursorBrush = SolidColor(SkyCyan),
                            decorationBox = { inner ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(Color(0xFF1E2B45), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    if (findQuery.isBlank()) {
                                        Text("Find in page...", color = Color(0xFF94A3B8), fontSize = 13.sp)
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { activeTab.webView?.findNext(false) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { activeTab.webView?.findNext(true) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                showFindBar = false
                                findQuery = ""
                                activeTab.webView?.clearMatches()
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Find", tint = CrimsonAccent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Multi-Tab WebView Host (renders all open tabs, keeping inactive tabs alive)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                tabs.forEach { tab ->
                    val isVisible = tab.id == activeTab.id
                    Box(
                        modifier = if (isVisible) Modifier.fillMaxSize() else Modifier.size(0.dp)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        mediaPlaybackRequiresUserGesture = false
                                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                        setSupportMultipleWindows(false)
                                        javaScriptCanOpenWindowsAutomatically = false
                                        userAgentString = OkHttpNewPipeDownloader.MOBILE_USER_AGENT
                                    }

                                    isLongClickable = true
                                    setOnLongClickListener { view ->
                                        val wv = view as? WebView ?: return@setOnLongClickListener false
                                        val hit = wv.hitTestResult
                                        val extra = hit.extra?.trim().orEmpty()
                                        when (hit.type) {
                                            WebView.HitTestResult.IMAGE_TYPE -> {
                                                if (extra.isNotBlank()) {
                                                    contextTarget = BrowserContextTarget(
                                                        imageUrl = extra,
                                                        label = extra,
                                                        kind = "Image"
                                                    )
                                                    true
                                                } else false
                                            }
                                            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                                                if (extra.isNotBlank()) {
                                                    contextTarget = BrowserContextTarget(
                                                        linkUrl = extra,
                                                        label = extra,
                                                        kind = "Link"
                                                    )
                                                    true
                                                } else false
                                            }
                                            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                                val msgHandler = Handler(Looper.getMainLooper()) { msg ->
                                                    val href = msg.data?.getString("url")?.trim().orEmpty()
                                                    val src = msg.data?.getString("src")?.trim().orEmpty().ifBlank { extra }
                                                    if (href.isNotBlank() || src.isNotBlank()) {
                                                        contextTarget = BrowserContextTarget(
                                                            linkUrl = href.ifBlank { null },
                                                            imageUrl = src.ifBlank { null },
                                                            label = href.ifBlank { src },
                                                            kind = "Image & Link"
                                                        )
                                                    }
                                                    true
                                                }
                                                wv.requestFocusNodeHref(Message.obtain(msgHandler))
                                                true
                                            }
                                            WebView.HitTestResult.EMAIL_TYPE -> {
                                                if (extra.isNotBlank()) {
                                                    contextTarget = BrowserContextTarget(label = extra, kind = "Email")
                                                    true
                                                } else false
                                            }
                                            WebView.HitTestResult.PHONE_TYPE -> {
                                                if (extra.isNotBlank()) {
                                                    contextTarget = BrowserContextTarget(label = extra, kind = "Phone")
                                                    true
                                                } else false
                                            }
                                            else -> false
                                        }
                                    }

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            tab.loadProgress = newProgress
                                            tab.isLoading = newProgress < 100
                                        }

                                        override fun onReceivedTitle(view: WebView?, title: String?) {
                                            if (!title.isNullOrBlank()) tab.pageTitle = title
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val target = request?.url?.toString() ?: return false
                                            if (!target.startsWith("http://", true) && !target.startsWith("https://", true)) {
                                                if (shieldsEnabled) {
                                                    blockedCount++
                                                    return true
                                                }
                                            }
                                            if (effectiveShields) {
                                                val pageHost = runCatching { Uri.parse(tab.currentUrl).host }.getOrNull()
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
                                            val pageHost = runCatching { Uri.parse(tab.currentUrl).host }.getOrNull()

                                            if (effectiveShields && AdBlockEngine.isAdRequest(reqUrl, pageHost)) {
                                                mainHandler.post { blockedCount++ }
                                                return AdBlockEngine.emptyResponse()
                                            }

                                            val hdrs = buildMap {
                                                put("User-Agent", OkHttpNewPipeDownloader.MOBILE_USER_AGENT)
                                                put("Referer", tab.currentUrl)
                                                request.requestHeaders?.forEach { (k, v) ->
                                                    if (!k.equals("User-Agent", true)) put(k, v)
                                                }
                                                val ck = runCatching { CookieManager.getInstance().getCookie(reqUrl) }.getOrNull()
                                                if (!ck.isNullOrBlank()) put("Cookie", ck)
                                            }
                                            registerMediaCandidate(tab, reqUrl, hdrs)
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            if (!url.isNullOrBlank() && url != tab.currentUrl) {
                                                tab.currentUrl = url
                                                tab.urlInput = url
                                                tab.domVideoHeight = 0
                                                tab.domVideoDuration = 0
                                                tab.detectedMedia.clear()
                                                synchronized(tab.seenUrls) { tab.seenUrls.clear() }
                                            }
                                            tab.canGoBack = view?.canGoBack() == true
                                            tab.canGoForward = view?.canGoForward() == true
                                            if (shieldsEnabled) {
                                                view?.evaluateJavascript(AdBlockEngine.cosmeticShieldJs, null)
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            tab.canGoBack = view?.canGoBack() == true
                                            tab.canGoForward = view?.canGoForward() == true
                                            if (!url.isNullOrBlank()) {
                                                tab.currentUrl = url
                                                tab.urlInput = url
                                                if (!isIncognito) {
                                                    onRecordVisit(tab.pageTitle.ifBlank { url }, url)
                                                }
                                            }
                                            if (shieldsEnabled) {
                                                view?.evaluateJavascript(AdBlockEngine.cosmeticShieldJs, null)
                                            }
                                            scanDomForVideos(tab, view, tab.currentUrl)
                                        }
                                    }

                                    loadUrl(tab.currentUrl)
                                    tab.webView = this
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                scanDomForVideos(activeTab, activeTab.webView, activeTab.currentUrl)
                showMediaSheet = true
            },
            containerColor = if (activeTab.detectedMedia.isNotEmpty()) CrimsonAccent else Color(0xFF1E2B45),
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
                AnimatedVisibility(visible = activeTab.detectedMedia.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                    val topH = activeTab.detectedMedia.maxOfOrNull { it.height } ?: 0
                    Text(
                        text = if (topH > 0) "${topH}p (${activeTab.detectedMedia.size})"
                        else "Media (${activeTab.detectedMedia.size})",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    // Real-Browser Long-Press Context Menu Sheet
    contextTarget?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { contextTarget = null },
            containerColor = Color(0xFF162033),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Icon(
                        imageVector = if (target.imageUrl != null) Icons.Rounded.Image else Icons.Rounded.Link,
                        contentDescription = null,
                        tint = SkyCyan
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(target.kind, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                        Text(
                            target.label,
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                if (target.linkUrl != null) {
                    ContextMenuActionRow(
                        icon = Icons.Rounded.OpenInNew,
                        label = "Open in new tab",
                        tint = SkyCyan
                    ) {
                        contextTarget = null
                        openNewTab(target.linkUrl)
                    }
                    ContextMenuActionRow(
                        icon = Icons.Rounded.Tab,
                        label = "Open in background tab",
                        tint = Color.White
                    ) {
                        contextTarget = null
                        openBackgroundTab(target.linkUrl)
                    }
                    ContextMenuActionRow(
                        icon = Icons.Rounded.Download,
                        label = "Download media from link",
                        tint = CrimsonAccent
                    ) {
                        val url = target.linkUrl
                        contextTarget = null
                        onExtractPageUrl(url)
                    }
                    ContextMenuActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy link address",
                        tint = Color.White
                    ) {
                        val url = target.linkUrl
                        contextTarget = null
                        copyToClipboard("Link", url)
                    }
                    ContextMenuActionRow(
                        icon = Icons.Rounded.Share,
                        label = "Share link",
                        tint = Color.White
                    ) {
                        val url = target.linkUrl
                        contextTarget = null
                        shareText(url)
                    }
                }

                if (target.imageUrl != null) {
                    ContextMenuActionRow(
                        icon = Icons.Rounded.Download,
                        label = "Download image",
                        tint = SuccessGreen
                    ) {
                        val img = target.imageUrl
                        contextTarget = null
                        downloadImageFromBrowser(img)
                    }
                    ContextMenuActionRow(
                        icon = Icons.Rounded.Image,
                        label = "Open image in new tab",
                        tint = SkyCyan
                    ) {
                        val img = target.imageUrl
                        contextTarget = null
                        openNewTab(img)
                    }
                    ContextMenuActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy image URL",
                        tint = Color.White
                    ) {
                        val img = target.imageUrl
                        contextTarget = null
                        copyToClipboard("Image URL", img)
                    }
                    if (target.linkUrl == null) {
                        ContextMenuActionRow(
                            icon = Icons.Rounded.Share,
                            label = "Share image link",
                            tint = Color.White
                        ) {
                            val img = target.imageUrl
                            contextTarget = null
                            shareText(img)
                        }
                    }
                }

                if (target.linkUrl == null && target.imageUrl == null && target.label.isNotBlank()) {
                    ContextMenuActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Copy ${target.kind.lowercase()}",
                        tint = SkyCyan
                    ) {
                        val value = target.label
                        contextTarget = null
                        copyToClipboard(target.kind, value)
                    }
                }
            }
        }
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBookmarksSheet = false },
            containerColor = Color(0xFF162033),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Bookmarks & Video Sites", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        onAddBookmark(activeTab.pageTitle, activeTab.currentUrl, "Saved")
                    }) {
                        Text("+ Save Current", color = SkyCyan)
                    }
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(bookmarks, key = { _, b -> b.id }) { _, b ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF1E2B45),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showBookmarksSheet = false
                                    navigateTo(b.url)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Bookmark, null, tint = SkyCyan, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(b.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                                    Text(b.url, color = Color.LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
                                }
                                Text(b.category, color = SkyCyan.copy(alpha = 0.85f), fontSize = 10.sp, modifier = Modifier.padding(end = 4.dp))
                                IconButton(onClick = { onRemoveBookmark(b.url) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            containerColor = Color(0xFF162033),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Browser History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (browserHistory.isNotEmpty()) {
                        TextButton(onClick = onClearHistory) {
                            Text("Clear All", color = CrimsonAccent)
                        }
                    }
                }
                if (browserHistory.isEmpty()) {
                    Text("No browsing history yet.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 24.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(browserHistory, key = { _, h -> h.id }) { _, h ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF1E2B45),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showHistorySheet = false
                                        navigateTo(h.url)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.History, null, tint = Color.LightGray, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(h.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                                        Text("${h.formattedDate} • ${h.url}", color = Color.LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { onRemoveHistoryItem(h.id) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Delete", tint = Color.LightGray, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Multi-Tab Switcher Bottom Sheet
    if (showTabsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTabsSheet = false },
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Open Tabs (${tabs.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            tabs.forEach { tab ->
                                runCatching {
                                    tab.webView?.stopLoading()
                                    tab.webView?.destroy()
                                }
                            }
                            tabs.clear()
                            val fresh = BrowserTabState(initialUrl = "https://www.google.com")
                            tabs.add(fresh)
                            activeTabId = fresh.id
                            showTabsSheet = false
                        }) {
                            Text("Close All", color = CrimsonAccent)
                        }
                        Button(
                            onClick = { openNewTab() },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Tab")
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(tabs, key = { _, t -> t.id }) { _, tab ->
                        val isSelected = tab.id == activeTab.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) Color(0xFF243656) else Color(0xFF1D2940),
                            border = BorderStroke(
                                1.2.dp,
                                if (isSelected) SkyCyan else Color.White.copy(alpha = 0.14f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeTabId = tab.id
                                    showTabsSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tab.pageTitle.ifBlank { "New Tab" },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tab.currentUrl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (tab.detectedMedia.isNotEmpty()) {
                                        Text(
                                            text = "${tab.detectedMedia.size} media stream(s) ready",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = SkyCyan
                                        )
                                    }
                                }
                                IconButton(onClick = { closeTab(tab.id) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Close Tab", tint = Color(0xFF94A3B8))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Media Sniffer Bottom Sheet
    if (showMediaSheet) {
        var mediaFilter by remember { mutableStateOf("All") }
        val sortedMedia = remember(activeTab.detectedMedia.size, activeTab.detectedMedia.toList(), mediaFilter) {
            val base = activeTab.detectedMedia
                .sortedWith(compareByDescending<SniffedBrowserMedia> { it.height }.thenByDescending { it.contentLength })
            when (mediaFilter) {
                "HD" -> base.filter { it.height >= 720 }
                "HLS" -> base.filter { it.isHls }
                "MP4" -> base.filter { !it.isHls }
                else -> base
            }
        }
        val bestStream = remember(activeTab.detectedMedia.size, activeTab.detectedMedia.toList()) {
            activeTab.detectedMedia.maxWithOrNull(
                compareBy<SniffedBrowserMedia> { it.height }.thenBy { it.contentLength }
            )
        }

        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false },
            containerColor = Color(0xFF10192B),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activeTab.detectedMedia.isEmpty()) "Download Media"
                            else "Ready to Download (${activeTab.detectedMedia.size})",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
                        )
                        Text(
                            text = if (isProbingMedia) "Checking file sizes & qualities..."
                            else activeTab.pageTitle.ifBlank { activeTab.currentUrl },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isProbingMedia) SuccessGreen else SkyCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isProbingMedia) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = SkyCyan
                            )
                        }
                        if (activeTab.detectedMedia.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    activeTab.detectedMedia.clear()
                                    synchronized(activeTab.seenUrls) { activeTab.seenUrls.clear() }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Clear list", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(
                            onClick = { scanDomForVideos(activeTab, activeTab.webView, activeTab.currentUrl) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Re-scan page", tint = SkyCyan, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (bestStream != null) {
                    val bestSize = if (bestStream.contentLength > 0L) " • ${formatBytes(bestStream.contentLength)}" else ""
                    Button(
                        onClick = {
                            showMediaSheet = false
                            val details = buildDetailsFromSniffed(bestStream, activeTab.currentUrl, activeTab.pageTitle)
                            onDownloadDetected(details)
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAccent, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Download Best (${if (bestStream.height > 0) "${bestStream.height}p" else bestStream.formatExt.uppercase()}$bestSize)",
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        showMediaSheet = false
                        onExtractPageUrl(activeTab.currentUrl)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp), tint = SkyCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Smart Extract Page (YT / TikTok / IG / FB / Web)", color = Color.White, fontSize = 12.sp)
                }

                if (activeTab.detectedMedia.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF1A263D),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Movie, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(30.dp))
                            Text("No streams intercepted yet", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                            Text(
                                text = "Press Play on the video for 1 second, or tap Smart Extract Page above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All", "HD", "HLS", "MP4").forEach { f ->
                            FilterChip(
                                selected = mediaFilter == f,
                                onClick = { mediaFilter = f },
                                label = { Text(f, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }

                    if (sortedMedia.isEmpty()) {
                        Text(
                            "No $mediaFilter streams found. Switch filter to All.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.padding(vertical = 14.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 330.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(sortedMedia) { idx, item ->
                                val isBest = bestStream?.url == item.url
                                val resLabel = when {
                                    item.height >= 2160 -> "4K"
                                    item.height >= 1440 -> "2K"
                                    item.height > 0 -> "${item.height}p"
                                    item.isHls -> "HLS"
                                    else -> "MP4"
                                }
                                val resColor = when {
                                    item.height >= 1080 -> SuccessGreen
                                    item.height >= 720 -> SkyCyan
                                    else -> Color(0xFF94A3B8)
                                }
                                val sizeLabel = if (item.contentLength > 0L) formatBytes(item.contentLength) else "Stream"
                                val bwLabel = if (item.bitrateBps > 0) "${item.bitrateBps / 1000} kbps" else null
                                val durLabel = if (item.durationSeconds > 0L) {
                                    String.format(Locale.US, "%d:%02d", item.durationSeconds / 60, item.durationSeconds % 60)
                                } else null

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isBest) Color(0xFF1D3148) else Color(0xFF18243A),
                                    border = BorderStroke(
                                        width = if (isBest) 1.4.dp else 1.dp,
                                        color = if (isBest) SuccessGreen.copy(alpha = 0.7f) else SkyCyan.copy(alpha = 0.25f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showMediaSheet = false
                                            val details = buildDetailsFromSniffed(item, activeTab.currentUrl, activeTab.pageTitle)
                                            onDownloadDetected(details)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = resColor.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, resColor.copy(alpha = 0.5f)),
                                            modifier = Modifier.width(56.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(vertical = 8.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(resLabel, color = resColor, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                                                Text(
                                                    item.formatExt.uppercase(Locale.US),
                                                    color = Color(0xFFCBD5E1),
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = item.title.ifBlank { "Video #${idx + 1}" },
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (isBest) {
                                                    Surface(shape = RoundedCornerShape(4.dp), color = SuccessGreen.copy(alpha = 0.22f)) {
                                                        Text(
                                                            "BEST",
                                                            color = SuccessGreen,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = listOfNotNull(sizeLabel, bwLabel, durLabel).joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = SkyCyan,
                                                maxLines = 1
                                            )
                                        }

                                        IconButton(
                                            onClick = { copyToClipboard("Stream URL", item.url) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                                        }

                                        Surface(
                                            shape = CircleShape,
                                            color = CrimsonAccent,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.Download, contentDescription = "Download", tint = Color.White, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

private fun parseHlsMasterVariants(parent: SniffedBrowserMedia, playlistText: String): List<SniffedBrowserMedia> {
    val lines = playlistText.lines()
    val variants = mutableListOf<SniffedBrowserMedia>()
    for (i in lines.indices) {
        val line = lines[i].trim()
        if (line.startsWith("#EXT-X-STREAM-INF")) {
            val h = Regex("""RESOLUTION=\d+x(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 720
            val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val nextUrl = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
            if (!nextUrl.isNullOrBlank()) {
                val absUrl = runCatching { URI(parent.url).resolve(nextUrl).toString() }.getOrDefault(nextUrl)
                val tier = when {
                    h >= 2160 -> "4K 2160p"
                    h >= 1440 -> "2K 1440p"
                    h >= 1080 -> "1080p Full HD"
                    h >= 720 -> "720p HD"
                    else -> "${h}p"
                }
                variants += parent.copy(
                    url = absUrl,
                    qualityLabel = "$tier • HLS",
                    height = h,
                    bitrateBps = bw,
                    isProbed = true
                )
            }
        }
    }
    return variants.ifEmpty { listOf(parent.copy(isProbed = true)) }
}

private fun buildDetailsFromSniffed(
    media: SniffedBrowserMedia,
    pageUrl: String,
    pageTitle: String
): VideoDownloadDetails {
    val host = runCatching { Uri.parse(pageUrl).host.orEmpty().removePrefix("www.") }.getOrDefault("Web")
    val platform = if (UniversalWebExtractor.isFacebookUrl(pageUrl)) MediaPlatform.FACEBOOK else MediaPlatform.WEB
    val container = when {
        media.isHls -> DownloadContainer.TS
        media.formatExt == "webm" -> DownloadContainer.WEBM
        else -> DownloadContainer.MP4
    }
    val cleanTitle = pageTitle.trim().ifBlank { "$host Video" }

    val videoItem = VideoItem(
        id = media.url.hashCode().toUInt().toString(),
        url = pageUrl,
        title = cleanTitle,
        author = host,
        durationSeconds = media.durationSeconds,
        thumbnailUrl = null,
        platform = platform
    )
    val stream = StreamSource(
        url = media.url,
        contentLength = media.contentLength,
        bitrate = media.bitrateBps,
        resolutionLabel = "${media.height}p",
        height = media.height,
        fps = 30,
        codec = if (media.isHls) "HLS" else container.extension.uppercase(Locale.US),
        formatSuffix = media.formatExt,
        headers = media.headers
    )
    val option = VideoDownloadOption(
        container = container,
        qualityLabel = media.qualityLabel,
        height = media.height,
        fps = 30,
        isMuxedAlready = true,
        videoStream = stream,
        audioStream = null,
        estimatedBytes = media.contentLength.coerceAtLeast(0L)
    )
    return VideoDownloadDetails(
        video = videoItem,
        options = listOf(option),
        subtitles = emptyList()
    )
}

@Composable
private fun ContextMenuActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF1E2B45).copy(alpha = 0.7f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        }
    }
}
