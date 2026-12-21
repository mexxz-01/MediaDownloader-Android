package com.mexxz.mediadownloader.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("mxdl_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val themeName = prefs.getString("theme_mode", ThemeMode.DARK.name)
        val theme = ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.DARK

        val containerName = prefs.getString("last_container", DownloadContainer.MP4.name)
        val container = DownloadContainer.entries.firstOrNull { it.name == containerName }
            ?: DownloadContainer.MP4

        val qualityName = prefs.getString("last_quality", VideoQualityPreference.HIGHEST.name)
        val quality = VideoQualityPreference.entries.firstOrNull { it.name == qualityName }
            ?: VideoQualityPreference.HIGHEST

        return AppSettings(
            themeMode = theme,
            parallelLimit = prefs.getInt("parallel_limit", 2).coerceIn(1, 5),
            fileNameTemplate = prefs.getString("filename_template", "\$title") ?: "\$title",
            lastContainer = container,
            lastQualityPreference = quality,
            shouldDownloadSubtitles = prefs.getBoolean("download_subtitles", false),
            shouldInjectMetadata = prefs.getBoolean("inject_metadata", true),
            shouldSkipExistingFiles = prefs.getBoolean("skip_existing", false),
            youtubeAuthCookies = prefs.getString("yt_auth_cookies", "") ?: "",
            tiktokAuthCookies = prefs.getString("tt_auth_cookies", "") ?: "",
            instagramAuthCookies = prefs.getString("ig_auth_cookies", "") ?: "",
            facebookAuthCookies = prefs.getString("fb_auth_cookies", "") ?: ""
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value).let {
            it.copy(parallelLimit = it.parallelLimit.coerceIn(1, 5))
        }
        _settings.value = updated
        prefs.edit()
            .putString("theme_mode", updated.themeMode.name)
            .putInt("parallel_limit", updated.parallelLimit)
            .putString("filename_template", updated.fileNameTemplate)
            .putString("last_container", updated.lastContainer.name)
            .putString("last_quality", updated.lastQualityPreference.name)
            .putBoolean("download_subtitles", updated.shouldDownloadSubtitles)
            .putBoolean("inject_metadata", updated.shouldInjectMetadata)
            .putBoolean("skip_existing", updated.shouldSkipExistingFiles)
            .putString("yt_auth_cookies", updated.youtubeAuthCookies)
            .putString("tt_auth_cookies", updated.tiktokAuthCookies)
            .putString("ig_auth_cookies", updated.instagramAuthCookies)
            .putString("fb_auth_cookies", updated.facebookAuthCookies)
            .apply()
    }
}
