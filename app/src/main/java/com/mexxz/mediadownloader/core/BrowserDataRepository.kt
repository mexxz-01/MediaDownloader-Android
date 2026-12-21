package com.mexxz.mediadownloader.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class BrowserDataRepository(context: Context) {
    private val bookmarksFile = File(context.applicationContext.filesDir, "browser_bookmarks.json")
    private val historyFile = File(context.applicationContext.filesDir, "browser_history.json")
    private val lock = Any()

    private val _bookmarks = MutableStateFlow(loadBookmarks())
    val bookmarks: StateFlow<List<BrowserBookmark>> = _bookmarks.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<BrowserHistoryItem>> = _history.asStateFlow()

    fun addBookmark(title: String, url: String, category: String = "Saved"): Boolean {
        val normalized = url.trim()
        if (normalized.isBlank()) return false
        if (_bookmarks.value.any { it.url.equals(normalized, ignoreCase = true) }) return false
        val item = BrowserBookmark(
            title = title.ifBlank { normalized }.take(80),
            url = normalized,
            category = category
        )
        _bookmarks.update { current ->
            val updated = listOf(item) + current
            saveBookmarks(updated)
            updated
        }
        return true
    }

    fun removeBookmark(url: String) {
        _bookmarks.update { current ->
            val updated = current.filterNot { it.url.equals(url, ignoreCase = true) }
            saveBookmarks(updated)
            updated
        }
    }

    fun isBookmarked(url: String): Boolean {
        return _bookmarks.value.any { it.url.equals(url.trim(), ignoreCase = true) }
    }

    fun recordVisit(title: String, url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank() || cleanUrl.startsWith("about:") || cleanUrl.startsWith("data:")) return
        val item = BrowserHistoryItem(
            title = title.ifBlank { cleanUrl }.take(90),
            url = cleanUrl,
            visitedAt = System.currentTimeMillis()
        )
        _history.update { current ->
            val updated = (listOf(item) + current.filterNot { it.url == cleanUrl }).take(250)
            saveHistory(updated)
            updated
        }
    }

    fun removeHistoryItem(id: String) {
        _history.update { current ->
            val updated = current.filterNot { it.id == id }
            saveHistory(updated)
            updated
        }
    }

    fun clearHistory() {
        _history.value = emptyList()
        saveHistory(emptyList())
    }

    private fun defaultBookmarks(): List<BrowserBookmark> = listOf(
        BrowserBookmark(title = "Google", url = "https://www.google.com", category = "Popular"),
        BrowserBookmark(title = "YouTube", url = "https://m.youtube.com", category = "Video Sites"),
        BrowserBookmark(title = "TikTok", url = "https://www.tiktok.com", category = "Social"),
        BrowserBookmark(title = "Instagram", url = "https://www.instagram.com", category = "Social"),
        BrowserBookmark(title = "Facebook", url = "https://m.facebook.com", category = "Social"),
        BrowserBookmark(title = "X / Twitter", url = "https://x.com", category = "Social"),
        BrowserBookmark(title = "Vimeo", url = "https://vimeo.com", category = "Video Sites"),
        BrowserBookmark(title = "Dailymotion", url = "https://www.dailymotion.com", category = "Video Sites"),
        BrowserBookmark(title = "Reddit", url = "https://www.reddit.com", category = "Social")
    )

    private fun loadBookmarks(): List<BrowserBookmark> = synchronized(lock) {
        if (!bookmarksFile.exists()) return defaultBookmarks()
        return runCatching {
            val arr = JSONArray(bookmarksFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.isBlank()) continue
                    add(
                        BrowserBookmark(
                            id = o.optString("id"),
                            title = o.optString("title", u),
                            url = u,
                            category = o.optString("category", "Saved"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }.ifEmpty { defaultBookmarks() }
        }.getOrDefault(defaultBookmarks())
    }

    private fun saveBookmarks(items: List<BrowserBookmark>) = synchronized(lock) {
        runCatching {
            val arr = JSONArray()
            for (b in items) {
                arr.put(
                    JSONObject().apply {
                        put("id", b.id)
                        put("title", b.title)
                        put("url", b.url)
                        put("category", b.category)
                        put("createdAt", b.createdAt)
                    }
                )
            }
            bookmarksFile.writeText(arr.toString())
        }
    }

    private fun loadHistory(): List<BrowserHistoryItem> = synchronized(lock) {
        if (!historyFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(historyFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("url")
                    if (u.isBlank()) continue
                    add(
                        BrowserHistoryItem(
                            id = o.optString("id"),
                            title = o.optString("title", u),
                            url = u,
                            visitedAt = o.optLong("visitedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(items: List<BrowserHistoryItem>) = synchronized(lock) {
        runCatching {
            val arr = JSONArray()
            for (h in items) {
                arr.put(
                    JSONObject().apply {
                        put("id", h.id)
                        put("title", h.title)
                        put("url", h.url)
                        put("visitedAt", h.visitedAt)
                    }
                )
            }
            historyFile.writeText(arr.toString())
        }
    }
}
