package com.mexxz.mediadownloader.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class VaultMediaItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val fileName: String,
    val storedFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lockedAt: Long = System.currentTimeMillis(),
    val isImage: Boolean = false
)

class PrivateVaultRepository(private val context: Context) {
    private val appContext = context.applicationContext
    private val vaultDir = File(appContext.filesDir, "private_vault").apply { mkdirs() }
    private val indexFile = File(vaultDir, "vault_index.json")
    private val lock = Any()

    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<VaultMediaItem>> = _items.asStateFlow()

    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("mexxz_vault_v1:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return false
        return hashPin(pin) == storedHash
    }

    fun fileFor(item: VaultMediaItem): File = File(vaultDir, item.storedFileName)

    fun moveIntoVault(
        sourceUriString: String,
        title: String,
        displayFileName: String,
        mimeType: String,
        deleteOriginal: Boolean = true
    ): Result<VaultMediaItem> = runCatching {
        val uri = Uri.parse(sourceUriString)
        val ext = displayFileName.substringAfterLast('.', "mp4").take(8)
        val storedName = "v_${UUID.randomUUID().toString().replace("-", "").take(16)}.$ext"
        val destFile = File(vaultDir, storedName)

        appContext.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: error("Could not read source media file")

        val isImg = mimeType.startsWith("image/") || ext.lowercase() in setOf("jpg", "jpeg", "png", "webp")
        val item = VaultMediaItem(
            title = title.ifBlank { displayFileName },
            fileName = displayFileName.ifBlank { "media.$ext" },
            storedFileName = storedName,
            mimeType = mimeType.ifBlank { if (isImg) "image/jpeg" else "video/mp4" },
            sizeBytes = destFile.length(),
            isImage = isImg
        )
        _items.update { current ->
            val updated = listOf(item) + current
            save(updated)
            updated
        }
        if (deleteOriginal) {
            runCatching { appContext.contentResolver.delete(uri, null, null) }
        }
        item
    }

    fun unlockToDownloads(
        item: VaultMediaItem,
        subfolder: String
    ): Result<SavedMediaResult> = runCatching {
        val src = fileFor(item)
        if (!src.exists()) error("Vault file missing on disk")
        val saved = MediaStorageHelper.saveToDownloads(
            context = appContext,
            sourceFile = src,
            fileName = item.fileName,
            mimeType = item.mimeType,
            subfolder = subfolder
        )
        src.delete()
        _items.update { current ->
            val updated = current.filterNot { it.id == item.id }
            save(updated)
            updated
        }
        saved
    }

    fun deleteItem(item: VaultMediaItem) {
        runCatching { fileFor(item).delete() }
        _items.update { current ->
            val updated = current.filterNot { it.id == item.id }
            save(updated)
            updated
        }
    }

    fun renameItem(id: String, newTitle: String) {
        val clean = newTitle.trim().take(100)
        if (clean.isBlank()) return
        _items.update { current ->
            val updated = current.map { if (it.id == id) it.copy(title = clean) else it }
            save(updated)
            updated
        }
    }

    fun wipeAll() = synchronized(lock) {
        runCatching {
            vaultDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
        _items.value = emptyList()
        save(emptyList())
    }

    private fun load(): List<VaultMediaItem> = synchronized(lock) {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val stored = o.optString("storedFileName")
                    if (stored.isBlank()) continue
                    val f = File(vaultDir, stored)
                    if (!f.exists()) continue
                    add(
                        VaultMediaItem(
                            id = o.optString("id"),
                            title = o.optString("title", "Private Media"),
                            fileName = o.optString("fileName", stored),
                            storedFileName = stored,
                            mimeType = o.optString("mimeType", "video/mp4"),
                            sizeBytes = o.optLong("sizeBytes", f.length()),
                            lockedAt = o.optLong("lockedAt", System.currentTimeMillis()),
                            isImage = o.optBoolean("isImage", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(items: List<VaultMediaItem>) = synchronized(lock) {
        runCatching {
            val arr = JSONArray()
            for (v in items) {
                arr.put(
                    JSONObject().apply {
                        put("id", v.id)
                        put("title", v.title)
                        put("fileName", v.fileName)
                        put("storedFileName", v.storedFileName)
                        put("mimeType", v.mimeType)
                        put("sizeBytes", v.sizeBytes)
                        put("lockedAt", v.lockedAt)
                        put("isImage", v.isImage)
                    }
                )
            }
            indexFile.writeText(arr.toString())
        }
    }
}
