package com.mexxz.mediadownloader.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.util.concurrent.CopyOnWriteArrayList

data class SniffedWebResult(
    val title: String?,
    val thumbnailUrl: String?,
    val mediaUrls: List<Pair<String, Map<String, String>>>
)

object WebViewSniffer {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniff(
        context: Context,
        targetUrl: String,
        timeoutMs: Long = 12_000L
    ): SniffedWebResult {
        val captured = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        val seen = HashSet<String>()
        val resultDeferred = CompletableDeferred<SniffedWebResult>()
        val mainHandler = Handler(Looper.getMainLooper())
        var webViewRef: WebView? = null

        fun addCandidate(url: String, headers: Map<String, String>) {
            val clean = url.trim()
            if (!clean.startsWith("http", ignoreCase = true)) return
            val lower = clean.lowercase()
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
                lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".svg") ||
                lower.endsWith(".css") || lower.endsWith(".js") || lower.contains(".ts?") ||
                lower.endsWith(".ts")
            ) {
                return
            }
            val isMedia = lower.contains(".mp4") ||
                lower.contains(".m3u8") ||
                lower.contains(".webm") ||
                lower.contains(".m4v") ||
                lower.contains("mime_type=video") ||
                lower.contains("videoplayback") ||
                lower.contains("/video/") && lower.contains("token=")
            if (isMedia && synchronized(seen) { seen.add(clean) }) {
                captured.add(clean to headers)
            }
        }

        mainHandler.post {
            runCatching {
                val wv = WebView(context.applicationContext)
                webViewRef = wv
                CookieManager.getInstance().setAcceptCookie(true)
                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    userAgentString = OkHttpNewPipeDownloader.USER_AGENT
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString()
                        if (!reqUrl.isNullOrBlank()) {
                            val reqHeaders = buildMap {
                                put("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                                put("Referer", targetUrl)
                                request.requestHeaders?.forEach { (k, v) ->
                                    if (!k.equals("User-Agent", ignoreCase = true)) {
                                        put(k, v)
                                    }
                                }
                                val ck = runCatching { CookieManager.getInstance().getCookie(reqUrl) }.getOrNull()
                                if (!ck.isNullOrBlank()) put("Cookie", ck)
                            }
                            addCandidate(reqUrl, reqHeaders)
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        val js = """
                            (function() {
                                var urls = [];
                                document.querySelectorAll('video, source').forEach(function(el) {
                                    if (el.src) urls.push(el.src);
                                    if (el.currentSrc) urls.push(el.currentSrc);
                                });
                                return JSON.stringify({
                                    title: document.title || '',
                                    urls: urls
                                });
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(js) { raw ->
                            runCatching {
                                val unquoted = if (raw != null && raw.startsWith("\"") && raw.endsWith("\"")) {
                                    org.json.JSONTokener(raw).nextValue().toString()
                                } else raw.orEmpty()
                                val obj = org.json.JSONObject(unquoted)
                                val pageTitle = obj.optString("title").takeIf { it.isNotBlank() }
                                val arr = obj.optJSONArray("urls") ?: JSONArray()
                                val cookie = runCatching { CookieManager.getInstance().getCookie(targetUrl) }.getOrNull().orEmpty()
                                val headers = buildMap {
                                    put("User-Agent", OkHttpNewPipeDownloader.USER_AGENT)
                                    put("Referer", targetUrl)
                                    if (cookie.isNotBlank()) put("Cookie", cookie)
                                }
                                for (i in 0 until arr.length()) {
                                    val u = arr.optString(i)
                                    if (u.startsWith("http")) addCandidate(u, headers)
                                }
                                if (captured.isNotEmpty() && !resultDeferred.isCompleted) {
                                    resultDeferred.complete(SniffedWebResult(pageTitle, null, captured.toList()))
                                }
                            }
                        }
                    }
                }
                wv.loadUrl(targetUrl)
            }.onFailure {
                if (!resultDeferred.isCompleted) {
                    resultDeferred.complete(SniffedWebResult(null, null, emptyList()))
                }
            }
        }

        val finalRes = withTimeoutOrNull(timeoutMs) {
            resultDeferred.await()
        } ?: SniffedWebResult(null, null, captured.toList())

        mainHandler.post {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
        }

        return if (finalRes.mediaUrls.isNotEmpty()) finalRes
        else SniffedWebResult(finalRes.title, finalRes.thumbnailUrl, captured.toList())
    }
}
