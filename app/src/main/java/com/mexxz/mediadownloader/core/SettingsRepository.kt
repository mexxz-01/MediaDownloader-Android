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

        val searchName = prefs.getString("search_engine", SearchEngine.GOOGLE.name)
        val searchEngine = SearchEngine.entries.firstOrNull { it.name == searchName }
            ?: SearchEngine.GOOGLE

        val safeFolder = (prefs.getString("download_subfolder", "mediadownloader") ?: "mediadownloader")
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .ifBlank { "mediadownloader" }

        return AppSettings(
            themeMode = theme,
            parallelLimit = prefs.getInt("parallel_limit", 2).coerceIn(1, 5),
            fileNameTemplate = prefs.getString("filename_template", "\$title") ?: "\$title",
            lastContainer = container,
            lastQualityPreference = quality,
            shouldDownloadSubtitles = prefs.getBoolean("download_subtitles", false),
            shouldInjectMetadata = prefs.getBoolean("inject_metadata", true),
            shouldSkipExistingFiles = prefs.getBoolean("skip_existing", false),
            wifiOnly = prefs.getBoolean("wifi_only", false),
            downloadSubfolder = safeFolder,
            searchEngine = searchEngine,
            desktopModeDefault = prefs.getBoolean("desktop_mode_default", false),
            vaultPinHash = prefs.getString("vault_pin_hash", "") ?: "",
            decoyVaultPinHash = prefs.getString("decoy_vault_pin_hash", "") ?: "",
            vaultFailedAttempts = prefs.getInt("vault_failed_attempts", 0).coerceAtLeast(0),
            adBlockWhitelist = prefs.getStringSet("adblock_whitelist", emptySet())?.toSet() ?: emptySet(),
            youtubeAuthCookies = prefs.getString("yt_auth_cookies", "") ?: "",
            tiktokAuthCookies = prefs.getString("tt_auth_cookies", "") ?: "",
            instagramAuthCookies = prefs.getString("ig_auth_cookies", "") ?: "",
            facebookAuthCookies = prefs.getString("fb_auth_cookies", "") ?: ""
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val raw = transform(_settings.value)
        val safeFolder = raw.downloadSubfolder
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .trim()
            .ifBlank { "mediadownloader" }
        val updated = raw.copy(
            parallelLimit = raw.parallelLimit.coerceIn(1, 5),
            downloadSubfolder = safeFolder
        )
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
            .putBoolean("wifi_only", updated.wifiOnly)
            .putString("download_subfolder", updated.downloadSubfolder)
            .putString("search_engine", updated.searchEngine.name)
            .putBoolean("desktop_mode_default", updated.desktopModeDefault)
            .putString("vault_pin_hash", updated.vaultPinHash)
            .putString("decoy_vault_pin_hash", updated.decoyVaultPinHash)
            .putInt("vault_failed_attempts", updated.vaultFailedAttempts.coerceAtLeast(0))
            .putStringSet("adblock_whitelist", updated.adBlockWhitelist)
            .putString("yt_auth_cookies", updated.youtubeAuthCookies)
            .putString("tt_auth_cookies", updated.tiktokAuthCookies)
            .putString("ig_auth_cookies", updated.instagramAuthCookies)
            .putString("fb_auth_cookies", updated.facebookAuthCookies)
            .apply()
    }
}
