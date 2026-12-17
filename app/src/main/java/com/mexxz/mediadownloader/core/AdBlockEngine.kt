package com.mexxz.mediadownloader.core

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

object AdBlockEngine {

    private val blockedHosts = hashSetOf(
        // Major ad & tracking networks
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "adservice.google.com", "pagead2.googlesyndication.com",
        "ads.pubmatic.com", "adnxs.com", "rubiconproject.com", "openx.net", "casalemedia.com",
        "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "mgid.com", "revcontent.com",
        "scorecardresearch.com", "quantserve.com", "moatads.com", "amazon-adsystem.com",
        "media.net", "adroll.com", "adsrvr.org", "bidswitch.net", "sharethrough.com",
        "smartadserver.com", "yieldmo.com", "33across.com", "sovrn.com", "teads.tv",
        "spotxchange.com", "lkqd.net", "innovid.com", "flashtalking.com", "sizmek.com",
        "serving-sys.com", "advertising.com", "adtech.de", "adform.net", "chartbeat.com",
        "hotjar.com", "mixpanel.com", "segment.io", "amplitude.com", "omtrdc.net",
        "demdex.net", "krxd.net", "bluekai.com", "exelator.com", "rlcdn.com",
        // Pop-under, redirect & adult/streaming ad networks
        "exoclick.com", "exosrv.com", "realsrv.com", "syndication.exoclick.com",
        "trafficjunky.net", "trafficjunky.com", "juicyads.com", "adserver.juicyads.com",
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com",
        "adsterra.com", "highperformanceformat.com", "profitablecpmrate.com",
        "hilltopads.net", "clickadu.com", "admaven.com", "monetag.com",
        "ero-advertising.com", "plugrush.com", "trafficstars.com", "tsyndicate.com",
        "adtng.com", "chaturbate.com", "bongacams.com", "livejasmin.com",
        "acscdn.com", "onclickalgo.com", "onclkds.com", "pushame.com",
        "richpush.co", "evadav.com", "galaksion.com", "adskeeper.com",
        "coin-hive.com", "coinhive.com", "jsecoin.com", "cryptoloot.pro",
        // Social / mobile tracking pixels
        "connect.facebook.net", "an.facebook.com", "pixel.facebook.com",
        "analytics.tiktok.com", "ads.tiktok.com", "log.tiktokv.com",
        "app-measurement.com", "branch.io", "adjust.com", "appsflyer.com"
    )

    private val blockedUrlPatterns = listOf(
        "/pagead/", "/adserver", "/adserv", "/popunder", "/popup",
        "doubleclick.net", "googlesyndication", "vast.xml", "vpaid",
        "/banners/", "/ads/", "/ad_tag", "adunit", "prebid",
        "exoclick", "trafficjunky", "juicyads", "popads", "adsterra"
    )

    fun isAdRequest(url: String, pageHost: String?): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

        // Never block actual video/playlist streams
        if (lower.contains(".mp4") || lower.contains(".m3u8") || lower.contains(".webm") ||
            lower.contains(".ts?") || lower.contains("videoplayback")
        ) {
            return false
        }

        val host = runCatching { Uri.parse(lower).host.orEmpty() }.getOrDefault("")
        if (host.isBlank()) return false

        // Check exact domain and parent domains (e.g. a.b.doubleclick.net -> doubleclick.net)
        var cursor = host
        while (cursor.contains('.')) {
            if (blockedHosts.contains(cursor)) return true
            cursor = cursor.substringAfter('.')
        }

        // Only apply path-based heuristics on third-party requests
        val isThirdParty = pageHost.isNullOrBlank() || !host.endsWith(pageHost)
        if (isThirdParty) {
            for (pattern in blockedUrlPatterns) {
                if (lower.contains(pattern)) return true
            }
        }
        return false
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    val cosmeticShieldJs: String = """
        (function() {
            try {
                window.open = function() { return null; };
                if (!document.getElementById('mexxz-adblock-css')) {
                    var style = document.createElement('style');
                    style.id = 'mexxz-adblock-css';
                    style.innerHTML = [
                        '[id*="ad_"], [id*="-ad-"], [class*="ad-banner"], [class*="ad_banner"],',
                        '[class*="popup-ad"], [class*="popunder"], [class*="exo-"], [class*="tj_"],',
                        'iframe[src*="doubleclick"], iframe[src*="googlesyndication"],',
                        'iframe[src*="exoclick"], iframe[src*="trafficjunky"], iframe[src*="juicyads"],',
                        'iframe[src*="adsterra"], .adsbygoogle, ins.adsbygoogle',
                        '{ display: none !important; visibility: hidden !important; pointer-events: none !important; }'
                    ].join(' ');
                    (document.head || document.documentElement).appendChild(style);
                }
            } catch (e) {}
        })();
    """.trimIndent()
}
