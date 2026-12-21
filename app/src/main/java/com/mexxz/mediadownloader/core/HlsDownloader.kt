package com.mexxz.mediadownloader.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

object HlsDownloader {

    suspend fun downloadHls(
        httpClient: OkHttpClient,
        stream: StreamSource,
        tempDir: File,
        destFile: File,
        onProgress: (downloadedBytes: Long, completedSegments: Int, totalSegments: Int) -> Unit
    ) = coroutineScope {
        val playlistText = fetchText(httpClient, stream.url, stream.headers)
        var targetPlaylistUrl = stream.url
        var targetText = playlistText

        // If master playlist was passed directly, select highest-bandwidth variant
        if (targetText.contains("#EXT-X-STREAM-INF")) {
            val bestUrl = pickBestVariantUrl(targetPlaylistUrl, targetText)
                ?: error("No playable HLS variant found in playlist.")
            targetPlaylistUrl = bestUrl
            targetText = fetchText(httpClient, targetPlaylistUrl, stream.headers)
        }

        val lines = targetText.lines()
        val segments = mutableListOf<String>()
        var initMapUrl: String? = null
        var keyUri: String? = null
        var keyIv: ByteArray? = null

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-MAP:")) {
                val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                if (!uri.isNullOrBlank()) initMapUrl = resolveUrl(targetPlaylistUrl, uri)
            } else if (line.startsWith("#EXT-X-KEY:")) {
                val method = Regex("""METHOD=([^,]+)""").find(line)?.groupValues?.getOrNull(1)
                if (method.equals("AES-128", ignoreCase = true)) {
                    val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                    if (!uri.isNullOrBlank()) keyUri = resolveUrl(targetPlaylistUrl, uri)
                    val ivHex = Regex("""IV=0[xX]([0-9a-fA-F]+)""").find(line)?.groupValues?.getOrNull(1)
                    if (!ivHex.isNullOrBlank()) {
                        keyIv = hexToBytes(ivHex.padStart(32, '0').takeLast(32))
                    }
                }
            } else if (!line.startsWith("#")) {
                segments += resolveUrl(targetPlaylistUrl, line)
            }
        }

        require(segments.isNotEmpty()) { "HLS playlist contains 0 media segments." }

        val aesKeyBytes = keyUri?.let { kUrl ->
            fetchBytes(httpClient, kUrl, stream.headers)
        }

        val segDir = File(tempDir, "hls_segs").apply { mkdirs() }
        try {
            val initFile = initMapUrl?.let { mapUrl ->
                File(segDir, "init.mp4").also { f ->
                    val bytes = fetchBytes(httpClient, mapUrl, stream.headers)
                    f.writeBytes(bytes)
                }
            }

            val totalCount = segments.size
            val completedCount = AtomicInteger(0)
            val totalBytes = AtomicLong(0L)
            val concurrency = 8

            // Download segments in bounded batches of 8 concurrent requests
            for (chunkStart in segments.indices step concurrency) {
                coroutineContext.ensureActive()
                val chunkEnd = minOf(chunkStart + concurrency, segments.size)
                (chunkStart until chunkEnd).map { idx ->
                    async(Dispatchers.IO) {
                        val segUrl = segments[idx]
                        val rawBytes = fetchBytesWithRetry(httpClient, segUrl, stream.headers)
                        val finalBytes = if (aesKeyBytes != null) {
                            val iv = keyIv ?: sequenceNumberIv(idx)
                            decryptAes128(rawBytes, aesKeyBytes, iv)
                        } else rawBytes
                        val segFile = File(segDir, "seg_${idx.toString().padStart(6, '0')}.ts")
                        segFile.writeBytes(finalBytes)
                        val doneBytes = totalBytes.addAndGet(finalBytes.size.toLong())
                        val doneSegs = completedCount.incrementAndGet()
                        onProgress(doneBytes, doneSegs, totalCount)
                    }
                }.awaitAll()
            }

            // Concatenate init + all segments cleanly into destFile
            FileOutputStream(destFile, false).use { out ->
                initFile?.inputStream()?.use { it.copyTo(out) }
                for (idx in segments.indices) {
                    coroutineContext.ensureActive()
                    val segFile = File(segDir, "seg_${idx.toString().padStart(6, '0')}.ts")
                    segFile.inputStream().use { it.copyTo(out, bufferSize = 64 * 1024) }
                    segFile.delete()
                }
                out.flush()
            }
        } finally {
            runCatching { segDir.deleteRecursively() }
        }
    }

    private fun pickBestVariantUrl(masterUrl: String, text: String): String? {
        val lines = text.lines()
        var bestBw = -1
        var bestUrl: String? = null
        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim()
                if (!next.isNullOrBlank() && bw >= bestBw) {
                    bestBw = bw
                    bestUrl = resolveUrl(masterUrl, next)
                }
            }
        }
        return bestUrl
    }

    private fun fetchText(client: OkHttpClient, url: String, headers: Map<String, String>): String {
        val req = Request.Builder().url(url).apply {
            header("User-Agent", headers["User-Agent"] ?: OkHttpNewPipeDownloader.USER_AGENT)
            headers.forEach { (k, v) -> if (!k.equals("User-Agent", true) && v.isNotBlank()) header(k, v) }
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HLS playlist returned HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun fetchBytesWithRetry(client: OkHttpClient, url: String, headers: Map<String, String>): ByteArray {
        var lastErr: Throwable? = null
        repeat(3) {
            try {
                return fetchBytes(client, url, headers)
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw lastErr ?: IllegalStateException("Failed to fetch HLS segment")
    }

    private fun fetchBytes(client: OkHttpClient, url: String, headers: Map<String, String>): ByteArray {
        val req = Request.Builder().url(url).apply {
            header("User-Agent", headers["User-Agent"] ?: OkHttpNewPipeDownloader.USER_AGENT)
            headers.forEach { (k, v) -> if (!k.equals("User-Agent", true) && v.isNotBlank()) header(k, v) }
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HLS segment returned HTTP ${resp.code}")
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun resolveUrl(base: String, target: String): String {
        if (target.startsWith("http://", true) || target.startsWith("https://", true)) return target
        return runCatching { URI(base).resolve(target).toString() }.getOrDefault(target)
    }

    private fun decryptAes128(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(data)
    }

    private fun sequenceNumberIv(seq: Int): ByteArray {
        val iv = ByteArray(16)
        iv[12] = ((seq ushr 24) and 0xFF).toByte()
        iv[13] = ((seq ushr 16) and 0xFF).toByte()
        iv[14] = ((seq ushr 8) and 0xFF).toByte()
        iv[15] = (seq and 0xFF).toByte()
        return iv
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }
}
