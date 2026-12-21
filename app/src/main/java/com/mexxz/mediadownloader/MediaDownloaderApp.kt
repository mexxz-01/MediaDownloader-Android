package com.mexxz.mediadownloader

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.mexxz.mediadownloader.core.BrowserDataRepository
import com.mexxz.mediadownloader.core.CrashReporter
import com.mexxz.mediadownloader.core.HistoryRepository
import com.mexxz.mediadownloader.core.InstagramExtractor
import com.mexxz.mediadownloader.core.OkHttpNewPipeDownloader
import com.mexxz.mediadownloader.core.PrivateVaultRepository
import com.mexxz.mediadownloader.core.SettingsRepository
import com.mexxz.mediadownloader.core.TikTokExtractor
import com.mexxz.mediadownloader.core.UniversalWebExtractor
import com.mexxz.mediadownloader.download.DownloadManager
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization

class MediaDownloaderApp : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var historyRepository: HistoryRepository
        private set

    lateinit var browserDataRepository: BrowserDataRepository
        private set

    lateinit var privateVaultRepository: PrivateVaultRepository
        private set

    lateinit var downloader: OkHttpNewPipeDownloader
        private set

    lateinit var downloadManager: DownloadManager
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        settingsRepository = SettingsRepository(this)
        historyRepository = HistoryRepository(this)
        browserDataRepository = BrowserDataRepository(this)
        privateVaultRepository = PrivateVaultRepository(this)
        downloader = OkHttpNewPipeDownloader(
            youtubeCookiesProvider = { settingsRepository.settings.value.youtubeAuthCookies },
            tiktokCookiesProvider = { settingsRepository.settings.value.tiktokAuthCookies },
            instagramCookiesProvider = { settingsRepository.settings.value.instagramAuthCookies },
            facebookCookiesProvider = { settingsRepository.settings.value.facebookAuthCookies }
        )
        NewPipe.init(downloader, Localization.DEFAULT)
        TikTokExtractor.init(downloader)
        InstagramExtractor.init(this, downloader)
        UniversalWebExtractor.init(this, downloader)

        createNotificationChannels()
        downloadManager = DownloadManager(
            context = this,
            settingsRepository = settingsRepository,
            historyRepository = historyRepository,
            httpClient = downloader.client
        )
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val progressChannel = NotificationChannel(
            DOWNLOAD_CHANNEL_ID,
            getString(R.string.download_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.download_channel_desc)
            setShowBadge(false)
        }

        val completedChannel = NotificationChannel(
            COMPLETED_CHANNEL_ID,
            getString(R.string.completed_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.completed_channel_desc)
        }

        nm.createNotificationChannel(progressChannel)
        nm.createNotificationChannel(completedChannel)
    }

    companion object {
        const val DOWNLOAD_CHANNEL_ID = "mxdl_downloads"
        const val COMPLETED_CHANNEL_ID = "mxdl_completed"
    }
}
