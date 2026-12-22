package com.mexxz.mediadownloader.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mexxz.mediadownloader.MediaDownloaderApp
import com.mexxz.mediadownloader.core.AppSettings
import com.mexxz.mediadownloader.core.AppUpdateInfo
import com.mexxz.mediadownloader.core.AppUpdater
import com.mexxz.mediadownloader.core.BrowserBookmark
import com.mexxz.mediadownloader.core.BrowserHistoryItem
import com.mexxz.mediadownloader.core.CrashReport
import com.mexxz.mediadownloader.core.CrashReporter
import com.mexxz.mediadownloader.core.DownloadContainer
import com.mexxz.mediadownloader.core.DownloadStatus
import com.mexxz.mediadownloader.core.DownloadTask
import com.mexxz.mediadownloader.core.FileNameTemplate
import com.mexxz.mediadownloader.core.HistoryItem
import com.mexxz.mediadownloader.core.MediaStorageHelper
import com.mexxz.mediadownloader.core.PlatformTarget
import com.mexxz.mediadownloader.core.QueryResolver
import com.mexxz.mediadownloader.core.QueryResult
import com.mexxz.mediadownloader.core.QueryResultKind
import com.mexxz.mediadownloader.core.SearchEngine
import com.mexxz.mediadownloader.core.ThemeMode
import com.mexxz.mediadownloader.core.VaultMediaItem
import com.mexxz.mediadownloader.core.VideoDownloadDetails
import com.mexxz.mediadownloader.core.VideoDownloadOption
import com.mexxz.mediadownloader.core.VideoDownloadResolver
import com.mexxz.mediadownloader.core.VideoItem
import com.mexxz.mediadownloader.core.VideoQualityPreference
import com.mexxz.mediadownloader.core.formatBytes
import android.net.Uri
import com.mexxz.mediadownloader.download.DownloadForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface ActiveDialog {
    data class SingleSetup(val details: VideoDownloadDetails) : ActiveDialog
    data class MultipleSetup(val result: QueryResult) : ActiveDialog
    data object Settings : ActiveDialog
    data object AuthSetup : ActiveDialog
    data object PrivateVault : ActiveDialog
    data class ImagePreview(val uriString: String, val title: String) : ActiveDialog
}

data class PermissionHealth(
    val notificationsGranted: Boolean = true,
    val storageGranted: Boolean = true,
    val batteryUnrestricted: Boolean = true
) {
    val allGranted: Boolean
        get() = notificationsGranted && storageGranted && batteryUnrestricted
}

data class ForceUpdateState(
    val isChecking: Boolean = false,
    val updateInfo: AppUpdateInfo? = null,
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val bytesStatus: String = "",
    val downloadedApk: File? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null
)

data class MainUiState(
    val query: String = "",
    val platformTarget: PlatformTarget = PlatformTarget.AUTO,
    val isResolving: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val activeDialog: ActiveDialog? = null,
    val activePlayerTask: DownloadTask? = null,
    val isBrowserOpen: Boolean = false,
    val browserInitialUrl: String = "https://www.google.com",
    val forceUpdate: ForceUpdateState = ForceUpdateState(),
    val pendingCrashReport: CrashReport? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MediaDownloaderApp
    private val settingsRepo = app.settingsRepository
    private val historyRepo = app.historyRepository
    private val browserDataRepo = app.browserDataRepository
    private val vaultRepo = app.privateVaultRepository
    private val downloadManager = app.downloadManager
    val httpClient = app.downloader.client

    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val tasks: StateFlow<List<DownloadTask>> = downloadManager.tasks
    val history: StateFlow<List<HistoryItem>> = historyRepo.history
    val bookmarks: StateFlow<List<BrowserBookmark>> = browserDataRepo.bookmarks
    val browserHistory: StateFlow<List<BrowserHistoryItem>> = browserDataRepo.history
    val vaultItems: StateFlow<List<VaultMediaItem>> = vaultRepo.items

    private val _uiState = MutableStateFlow(
        MainUiState(pendingCrashReport = CrashReporter.getPendingCrash(application))
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean = false) {
        if (_uiState.value.forceUpdate.isChecking || _uiState.value.forceUpdate.isDownloading) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    forceUpdate = it.forceUpdate.copy(isChecking = true, errorMessage = null),
                    statusBanner = if (manual) "Scanning GitHub for updates..." else it.statusBanner
                )
            }
            runCatching {
                AppUpdater.checkForUpdate(httpClient)
            }.onSuccess { info ->
                if (info != null) {
                    DownloadForegroundService.notifyUpdateAvailable(
                        context = app,
                        version = info.latestVersion,
                        apkName = info.apkName
                    )
                    _uiState.update {
                        it.copy(
                            activeDialog = null,
                            statusBanner = null,
                            forceUpdate = ForceUpdateState(
                                isChecking = false,
                                updateInfo = info
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            forceUpdate = it.forceUpdate.copy(isChecking = false),
                            statusBanner = if (manual) "You are on the latest version." else it.statusBanner
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        forceUpdate = it.forceUpdate.copy(isChecking = false),
                        errorMessage = if (manual) {
                            "Update check failed: ${err.message ?: "Network error"}"
                        } else it.errorMessage
                    )
                }
            }
        }
    }

    fun startForceUpdateDownload() {
        val info = _uiState.value.forceUpdate.updateInfo ?: return
        if (_uiState.value.forceUpdate.isDownloading) return

        val existingApk = _uiState.value.forceUpdate.downloadedApk
        if (existingApk != null && existingApk.exists()) {
            triggerApkInstall(existingApk)
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    forceUpdate = it.forceUpdate.copy(
                        isDownloading = true,
                        progress = 0f,
                        bytesStatus = "Starting download...",
                        errorMessage = null
                    )
                )
            }
            runCatching {
                AppUpdater.downloadUpdateApk(
                    context = app,
                    client = httpClient,
                    update = info
                ) { frac, downloaded, total ->
                    val status = if (total > 0) {
                        "${formatBytes(downloaded)} / ${formatBytes(total)}"
                    } else {
                        formatBytes(downloaded)
                    }
                    _uiState.update {
                        it.copy(
                            forceUpdate = it.forceUpdate.copy(
                                isDownloading = true,
                                progress = frac,
                                bytesStatus = status
                            )
                        )
                    }
                }
            }.onSuccess { apkFile ->
                _uiState.update {
                    it.copy(
                        forceUpdate = it.forceUpdate.copy(
                            isDownloading = false,
                            progress = 1f,
                            downloadedApk = apkFile,
                            bytesStatus = "Ready to install"
                        )
                    )
                }
                triggerApkInstall(apkFile)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        forceUpdate = it.forceUpdate.copy(
                            isDownloading = false,
                            errorMessage = err.message ?: "Failed to download APK"
                        )
                    )
                }
            }
        }
    }

    fun retryInstallIfPending() {
        val state = _uiState.value.forceUpdate
        val apk = state.downloadedApk ?: return
        if (state.needsInstallPermission && apk.exists() && AppUpdater.canInstallPackages(app)) {
            _uiState.update {
                it.copy(forceUpdate = it.forceUpdate.copy(needsInstallPermission = false))
            }
            AppUpdater.launchApkInstaller(app, apk)
        }
    }

    private fun triggerApkInstall(apkFile: File) {
        if (AppUpdater.canInstallPackages(app)) {
            _uiState.update {
                it.copy(forceUpdate = it.forceUpdate.copy(needsInstallPermission = false))
            }
            AppUpdater.launchApkInstaller(app, apkFile)
        } else {
            _uiState.update {
                it.copy(forceUpdate = it.forceUpdate.copy(needsInstallPermission = true))
            }
            app.startActivity(AppUpdater.requestInstallPermissionIntent(app))
        }
    }

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, errorMessage = null) }
    }

    fun updatePlatformTarget(target: PlatformTarget) {
        _uiState.update { it.copy(platformTarget = target) }
    }

    fun submitQuery(overrideQuery: String? = null) {
        val raw = (overrideQuery ?: _uiState.value.query).trim()
        if (raw.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Paste a YouTube, TikTok, Instagram, Facebook, or any video URL.") }
            return
        }
        if (overrideQuery != null) {
            _uiState.update { it.copy(query = raw) }
        }
        if (_uiState.value.isResolving) return

        val target = _uiState.value.platformTarget
        viewModelScope.launch {
            CrashReporter.logBreadcrumb("QUERY", "Resolving [${target.name}]: ${raw.take(80)}")
            _uiState.update { it.copy(isResolving = true, errorMessage = null, statusBanner = null) }
            runCatching {
                val result = QueryResolver.resolve(raw, target)
                if (result.videos.isEmpty()) {
                    error("No downloadable videos found for that query.")
                }
                if (result.kind == QueryResultKind.VIDEO && result.videos.size == 1) {
                    val details = VideoDownloadResolver.getDownloadDetails(result.videos.first())
                    if (details.options.isEmpty()) {
                        error("No compatible streams found for this media.")
                    }
                    ActiveDialog.SingleSetup(details)
                } else {
                    ActiveDialog.MultipleSetup(result)
                }
            }.onSuccess { dialog ->
                CrashReporter.logBreadcrumb("QUERY", "Resolved ${raw.take(40)}")
                _uiState.update { it.copy(isResolving = false, activeDialog = dialog) }
            }.onFailure { err ->
                CrashReporter.logBreadcrumb("QUERY_ERR", "${err::class.java.simpleName}: ${err.message}")
                _uiState.update {
                    it.copy(
                        isResolving = false,
                        errorMessage = err.message ?: "Failed to resolve query."
                    )
                }
            }
        }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = null) }
    }

    fun openSettings() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.Settings) }
    }

    fun openAuthSetup() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.AuthSetup) }
    }

    fun openBrowser(initialUrl: String? = null) {
        val candidate = (initialUrl ?: _uiState.value.query).trim()
        val urlToOpen = if (candidate.startsWith("http://", true) || candidate.startsWith("https://", true)) {
            candidate
        } else {
            "https://www.google.com"
        }
        _uiState.update {
            it.copy(
                isBrowserOpen = true,
                browserInitialUrl = urlToOpen
            )
        }
    }

    fun closeBrowser() {
        _uiState.update { it.copy(isBrowserOpen = false) }
    }

    fun openSingleSetupFromBrowser(details: VideoDownloadDetails) {
        _uiState.update { it.copy(activeDialog = ActiveDialog.SingleSetup(details)) }
    }

    fun extractFromBrowser(url: String) {
        submitQuery(url)
    }

    fun clearBanner() {
        _uiState.update { it.copy(errorMessage = null, statusBanner = null) }
    }

    fun startSingleDownload(
        video: VideoItem,
        option: VideoDownloadOption,
        customFileName: String,
        downloadSubtitles: Boolean,
        injectMetadata: Boolean
    ) {
        runCatching {
            settingsRepo.update {
                it.copy(
                    lastContainer = option.container,
                    shouldDownloadSubtitles = downloadSubtitles,
                    shouldInjectMetadata = injectMetadata
                )
            }
            val cleanStem = FileNameTemplate.sanitize(customFileName)
                .ifBlank { FileNameTemplate.sanitize(video.title).ifBlank { video.id } }
            val ext = if (option.photoUrls.isNotEmpty()) "jpg" else option.container.extension
            val cleanName = "$cleanStem.$ext"

            downloadManager.enqueueSingle(
                DownloadTask(
                    video = video,
                    container = option.container,
                    qualityLabel = option.qualityLabel,
                    fileName = cleanName,
                    option = option,
                    downloadSubtitles = downloadSubtitles,
                    injectMetadata = injectMetadata,
                    totalBytes = option.estimatedBytes
                )
            )
            _uiState.update {
                it.copy(
                    activeDialog = null,
                    query = "",
                    statusBanner = "Queued \"${video.title}\""
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    activeDialog = null,
                    errorMessage = err.message ?: "Unable to start download."
                )
            }
        }
    }

    fun startMultipleDownloads(
        videos: List<VideoItem>,
        container: DownloadContainer,
        qualityPreference: VideoQualityPreference,
        downloadSubtitles: Boolean
    ) {
        if (videos.isEmpty()) return
        val currentSettings = settingsRepo.settings.value
        settingsRepo.update {
            it.copy(
                lastContainer = container,
                lastQualityPreference = qualityPreference,
                shouldDownloadSubtitles = downloadSubtitles
            )
        }

        val total = videos.size
        val tasks = videos.mapIndexed { idx, video ->
            val fileName = FileNameTemplate.apply(
                template = currentSettings.fileNameTemplate,
                video = video,
                extension = container.extension,
                index = idx + 1,
                total = total
            )
            DownloadTask(
                video = video,
                container = container,
                qualityLabel = if (container.isAudioOnly) container.label else qualityPreference.label,
                fileName = fileName,
                option = null,
                qualityPreference = qualityPreference,
                downloadSubtitles = downloadSubtitles,
                injectMetadata = currentSettings.shouldInjectMetadata
            )
        }

        downloadManager.enqueueBatch(tasks)
        _uiState.update {
            it.copy(
                activeDialog = null,
                query = "",
                statusBanner = "Queued ${tasks.size} downloads"
            )
        }
    }

    fun cancelTask(id: String) = downloadManager.cancel(id)
    fun retryTask(id: String) = downloadManager.retry(id)
    fun removeTask(id: String) = downloadManager.remove(id)
    fun clearFinishedTasks() = downloadManager.clearFinished()

    fun openDownloadedFile(task: DownloadTask) {
        if (task.outputUriString.isNullOrBlank()) {
            _uiState.update { it.copy(errorMessage = "Media file not available.") }
            return
        }
        if (task.fileName.endsWith(".jpg", ignoreCase = true) ||
            task.option?.photoUrls?.isNotEmpty() == true
        ) {
            openExternally(task)
            return
        }
        _uiState.update { it.copy(activePlayerTask = task) }
    }

    fun closePlayer() {
        _uiState.update { it.copy(activePlayerTask = null) }
    }

    fun openExternally(task: DownloadTask) {
        if (!downloadManager.openTask(task)) {
            _uiState.update { it.copy(errorMessage = "No external player app found.") }
        }
    }

    fun shareDownloadedFile(task: DownloadTask) {
        if (!downloadManager.shareTask(task)) {
            _uiState.update { it.copy(errorMessage = "Unable to share file.") }
        }
    }

    fun playHistoryItem(item: HistoryItem) {
        openDownloadedFile(item.toDownloadTask())
    }

    fun shareHistoryItem(item: HistoryItem) {
        shareDownloadedFile(item.toDownloadTask())
    }

    fun redownloadHistoryItem(item: HistoryItem) {
        if (item.video.url.isNotBlank()) {
            submitQuery(item.video.url)
        }
    }

    fun deleteHistoryItem(id: String) = historyRepo.remove(id)
    fun clearHistory() = historyRepo.clearAll()

    fun updateThemeMode(mode: ThemeMode) {
        settingsRepo.update { it.copy(themeMode = mode) }
    }

    fun updateParallelLimit(limit: Int) {
        settingsRepo.update { it.copy(parallelLimit = limit) }
    }

    fun updateFileNameTemplate(template: String) {
        settingsRepo.update { it.copy(fileNameTemplate = template) }
    }

    fun updateSkipExisting(enabled: Boolean) {
        settingsRepo.update { it.copy(shouldSkipExistingFiles = enabled) }
    }

    fun updateDefaultSubtitles(enabled: Boolean) {
        settingsRepo.update { it.copy(shouldDownloadSubtitles = enabled) }
    }

    fun updateDefaultMetadata(enabled: Boolean) {
        settingsRepo.update { it.copy(shouldInjectMetadata = enabled) }
    }

    fun updateWifiOnly(enabled: Boolean) {
        settingsRepo.update { it.copy(wifiOnly = enabled) }
        if (!enabled) downloadManager.resumeAll()
    }

    fun updateDownloadSubfolder(folder: String) {
        settingsRepo.update { it.copy(downloadSubfolder = folder) }
    }

    fun updateSearchEngine(engine: SearchEngine) {
        settingsRepo.update { it.copy(searchEngine = engine) }
    }

    fun updateDesktopModeDefault(enabled: Boolean) {
        settingsRepo.update { it.copy(desktopModeDefault = enabled) }
    }

    fun pauseTask(taskId: String) = downloadManager.pause(taskId)
    fun resumeTask(taskId: String) = downloadManager.resume(taskId)
    fun pauseAllDownloads() = downloadManager.pauseAll()
    fun resumeAllDownloads() = downloadManager.resumeAll()

    fun openPrivateVault() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.PrivateVault) }
    }

    fun openImagePreview(uriString: String, title: String) {
        _uiState.update { it.copy(activeDialog = ActiveDialog.ImagePreview(uriString, title)) }
    }

    fun addBookmark(title: String, url: String, category: String = "Saved"): Boolean =
        browserDataRepo.addBookmark(title, url, category)

    fun removeBookmark(url: String) = browserDataRepo.removeBookmark(url)
    fun recordBrowserVisit(title: String, url: String) = browserDataRepo.recordVisit(title, url)
    fun removeBrowserHistoryItem(id: String) = browserDataRepo.removeHistoryItem(id)
    fun clearBrowserHistory() = browserDataRepo.clearHistory()

    fun setVaultPin(pin: String) {
        settingsRepo.update { it.copy(vaultPinHash = vaultRepo.hashPin(pin), vaultFailedAttempts = 0) }
    }

    fun verifyVaultPin(pin: String): Boolean {
        val ok = vaultRepo.verifyPin(pin, settings.value.vaultPinHash)
        if (ok) {
            if (settings.value.vaultFailedAttempts != 0) {
                settingsRepo.update { it.copy(vaultFailedAttempts = 0) }
            }
            return true
        }
        val attempts = settings.value.vaultFailedAttempts + 1
        if (attempts >= 10) {
            vaultRepo.wipeAll()
            settingsRepo.update { it.copy(vaultPinHash = "", vaultFailedAttempts = 0) }
            _uiState.update {
                it.copy(statusBanner = "Vault wiped after 10 incorrect PIN attempts.")
            }
        } else {
            settingsRepo.update { it.copy(vaultFailedAttempts = attempts) }
        }
        return false
    }

    fun clearVaultPin() {
        vaultRepo.wipeAll()
        settingsRepo.update { it.copy(vaultPinHash = "", decoyVaultPinHash = "", vaultFailedAttempts = 0) }
        _uiState.update {
            it.copy(statusBanner = "PIN reset. Private Vault wiped.")
        }
    }

    fun setDecoyVaultPin(pin: String) {
        settingsRepo.update {
            it.copy(decoyVaultPinHash = if (pin.isBlank()) "" else vaultRepo.hashPin(pin))
        }
    }

    fun isDecoyVaultPin(pin: String): Boolean {
        val hash = settings.value.decoyVaultPinHash
        return hash.isNotBlank() && vaultRepo.verifyPin(pin, hash)
    }

    fun toggleAdBlockWhitelist(host: String) {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isBlank()) return
        settingsRepo.update { current ->
            val updated = if (current.adBlockWhitelist.contains(clean)) {
                current.adBlockWhitelist - clean
            } else {
                current.adBlockWhitelist + clean
            }
            current.copy(adBlockWhitelist = updated)
        }
    }

    fun getStorageStats(): Pair<Long, Long> {
        fun dirSize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            return runCatching {
                dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }.getOrDefault(0L)
        }
        val cacheBytes = dirSize(app.cacheDir)
        val vaultBytes = dirSize(File(app.filesDir, "private_vault"))
        return cacheBytes to vaultBytes
    }

    fun cleanAppCache() {
        runCatching {
            app.cacheDir.listFiles()?.forEach { f -> f.deleteRecursively() }
        }
        _uiState.update { it.copy(statusBanner = "App cache cleaned!") }
    }

    fun moveTaskToVault(task: DownloadTask) {
        val uri = task.outputUriString ?: run {
            _uiState.update { it.copy(errorMessage = "File not available to lock.") }
            return
        }
        viewModelScope.launch {
            vaultRepo.moveIntoVault(
                sourceUriString = uri,
                title = task.video.title,
                displayFileName = task.fileName,
                mimeType = task.container.mimeType,
                deleteOriginal = true
            ).onSuccess {
                _uiState.update { it.copy(statusBanner = "Moved to Private Vault") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "Could not lock file: ${err.message}") }
            }
        }
    }

    fun moveHistoryToVault(item: HistoryItem) {
        val uri = item.outputUriString ?: run {
            _uiState.update { it.copy(errorMessage = "File not available to lock.") }
            return
        }
        viewModelScope.launch {
            vaultRepo.moveIntoVault(
                sourceUriString = uri,
                title = item.video.title,
                displayFileName = item.fileName,
                mimeType = item.container.mimeType,
                deleteOriginal = true
            ).onSuccess {
                historyRepo.remove(item.id)
                _uiState.update { it.copy(statusBanner = "Moved to Private Vault") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = "Could not lock file: ${err.message}") }
            }
        }
    }

    fun unlockVaultItem(item: VaultMediaItem) {
        viewModelScope.launch {
            vaultRepo.unlockToDownloads(item, settings.value.downloadSubfolder)
                .onSuccess { res ->
                    _uiState.update { it.copy(statusBanner = "Unlocked to ${res.displayPath}") }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = "Unlock failed: ${err.message}") }
                }
        }
    }

    fun deleteVaultItem(item: VaultMediaItem) = vaultRepo.deleteItem(item)
    fun renameVaultItem(id: String, newTitle: String) = vaultRepo.renameItem(id, newTitle)

    fun playVaultItem(item: VaultMediaItem) {
        val file = vaultRepo.fileFor(item)
        if (!file.exists()) {
            _uiState.update { it.copy(errorMessage = "Vault file missing on disk.") }
            return
        }
        val uriStr = Uri.fromFile(file).toString()
        if (item.isImage) {
            openImagePreview(uriStr, item.title)
        } else {
            val task = DownloadTask(
                video = VideoItem(
                    id = item.id,
                    url = uriStr,
                    title = item.title,
                    author = "Private Vault",
                    durationSeconds = 0L,
                    thumbnailUrl = null
                ),
                container = if (item.mimeType.startsWith("audio/")) DownloadContainer.M4A else DownloadContainer.MP4,
                qualityLabel = "Private",
                fileName = item.fileName,
                status = DownloadStatus.COMPLETED,
                progress = 1f,
                totalBytes = item.sizeBytes,
                outputUriString = uriStr,
                outputFilePath = file.absolutePath
            )
            _uiState.update { it.copy(activeDialog = null, activePlayerTask = task) }
        }
    }

    fun renameHistoryFile(item: HistoryItem, newName: String) {
        val uri = item.outputUriString ?: return
        val ext = item.fileName.substringAfterLast('.', "")
        val finalName = if (ext.isNotBlank() && !newName.endsWith(".$ext", ignoreCase = true)) {
            "$newName.$ext"
        } else newName
        val ok = MediaStorageHelper.renameMedia(app, uri, finalName)
        if (ok) {
            historyRepo.record(item.toDownloadTask().copy(fileName = finalName))
            _uiState.update { it.copy(statusBanner = "Renamed to $finalName") }
        } else {
            _uiState.update { it.copy(errorMessage = "Could not rename file.") }
        }
    }

    fun deleteHistoryFileAndRecord(item: HistoryItem) {
        item.outputUriString?.let { MediaStorageHelper.deleteMedia(app, it) }
        historyRepo.remove(item.id)
        _uiState.update { it.copy(statusBanner = "Deleted file") }
    }

    fun saveYoutubeCookies(cookies: String) {
        settingsRepo.update { it.copy(youtubeAuthCookies = cookies.trim()) }
        _uiState.update {
            it.copy(
                activeDialog = null,
                statusBanner = if (cookies.isBlank()) "YouTube cookies cleared" else "YouTube cookies saved"
            )
        }
    }

    fun saveTiktokCookies(cookies: String) {
        settingsRepo.update { it.copy(tiktokAuthCookies = cookies.trim()) }
        _uiState.update {
            it.copy(
                activeDialog = null,
                statusBanner = if (cookies.isBlank()) "TikTok cookies cleared" else "TikTok cookies saved"
            )
        }
    }

    fun saveInstagramCookies(cookies: String) {
        settingsRepo.update { it.copy(instagramAuthCookies = cookies.trim()) }
        _uiState.update {
            it.copy(
                activeDialog = null,
                statusBanner = if (cookies.isBlank()) "Instagram cookies cleared" else "Instagram cookies saved"
            )
        }
    }

    fun saveFacebookCookies(cookies: String) {
        settingsRepo.update { it.copy(facebookAuthCookies = cookies.trim()) }
        _uiState.update {
            it.copy(
                activeDialog = null,
                statusBanner = if (cookies.isBlank()) "Facebook cookies cleared" else "Facebook cookies saved"
            )
        }
    }

    fun sendPendingCrashReport() {
        val report = _uiState.value.pendingCrashReport ?: return
        val launched = CrashReporter.sendCrashEmailIntent(app, report)
        CrashReporter.clearPendingCrash(app)
        _uiState.update {
            it.copy(
                pendingCrashReport = null,
                statusBanner = if (launched) {
                    "Email prepared for ${CrashReporter.DEVELOPER_EMAIL}"
                } else {
                    null
                },
                errorMessage = if (!launched) {
                    "No email app found. Copy the crash log from details or install Gmail."
                } else {
                    it.errorMessage
                }
            )
        }
    }

    fun dismissPendingCrashReport() {
        CrashReporter.clearPendingCrash(app)
        _uiState.update { it.copy(pendingCrashReport = null) }
    }

    fun reportBugFromSettings() {
        CrashReporter.logBreadcrumb("BUG_REPORT", "Opened Report a Bug from Settings")
        val launched = CrashReporter.sendBugReportEmailIntent(app, settings.value)
        _uiState.update {
            it.copy(
                activeDialog = null,
                statusBanner = if (launched) {
                    "Device details attached for ${CrashReporter.DEVELOPER_EMAIL}"
                } else {
                    it.statusBanner
                },
                errorMessage = if (!launched) {
                    "No email app found to send bug report to ${CrashReporter.DEVELOPER_EMAIL}."
                } else {
                    it.errorMessage
                }
            )
        }
    }
}
