package com.mexxz.mediadownloader.core

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale

object AdBlockEngine {

    private val blockedHosts = hashSetOf(
        // Google / DoubleClick / Major Ad Networks
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "adservice.google.com", "adservice.google.co.in",
        "pagead2.googlesyndication.com", "tpc.googlesyndication.com", "partner.googleadservices.com",
        "fundingchoicesmessages.google.com", "imasdk.googleapis.com",
        "ads.pubmatic.com", "pubmatic.com", "adnxs.com", "rubiconproject.com", "openx.net",
        "casalemedia.com", "criteo.com", "criteo.net", "taboola.com", "outbrain.com",
        "mgid.com", "revcontent.com", "scorecardresearch.com", "quantserve.com", "moatads.com",
        "amazon-adsystem.com", "media.net", "adroll.com", "adsrvr.org", "bidswitch.net",
        "sharethrough.com", "smartadserver.com", "yieldmo.com", "33across.com", "sovrn.com",
        "teads.tv", "spotxchange.com", "lkqd.net", "innovid.com", "flashtalking.com",
        "sizmek.com", "serving-sys.com", "advertising.com", "adtech.de", "adform.net",
        "indexexchange.com", "contextweb.com", "lijit.com", "gumgum.com", "triplelift.com",
        "kargo.com", "undertone.com", "sonobi.com", "conversantmedia.com", "adcolony.com",
        "applovin.com", "unityads.unity3d.com", "chartboost.com", "vungle.com", "ironsrc.com",
        "inmobi.com", "fyber.com", "smaato.net", "tapjoy.com", "pangle.io",
        // Analytics, Telemetry & Fingerprinting
        "chartbeat.com", "hotjar.com", "mixpanel.com", "segment.io", "segment.com",
        "amplitude.com", "omtrdc.net", "demdex.net", "krxd.net", "bluekai.com", "rlcdn.com",
        "clarity.ms", "mc.yandex.ru", "yandex.ru", "fpjs.io", "fingerprintjs.com",
        "fullstory.com", "heap.io", "mouseflow.com", "crazyegg.com", "luckyorange.com",
        "newrelic.com", "nr-data.net", "bugsnag.com", "sentry.io", "browser-intake-datadoghq.com",
        "onesignal.com", "pushengage.com", "izooto.com", "gravitec.net",
        // Pop-under, Redirect, Push & Adult/Streaming Ad Networks
        "exoclick.com", "exosrv.com", "realsrv.com", "syndication.exoclick.com", "main.exoclick.com",
        "trafficjunky.net", "trafficjunky.com", "media.trafficjunky.net",
        "juicyads.com", "adserver.juicyads.com", "poweredby.jads.co", "jads.co",
        "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "propu.sh",
        "adsterra.com", "highperformanceformat.com", "profitablecpmrate.com", "effectivegatecpm.com",
        "hilltopads.net", "hilltopads.com", "clickadu.com", "admaven.com", "monetag.com",
        "ero-advertising.com", "plugrush.com", "trafficstars.com", "tsyndicate.com",
        "adtng.com", "twinrdengine.com", "chaturbate.com", "bongacams.com", "livejasmin.com",
        "stripchat.com", "camsoda.com", "cam4.com", "myfreecams.com",
        "acscdn.com", "onclickalgo.com", "onclkds.com", "onclasrv.com", "pushame.com",
        "richpush.co", "evadav.com", "galaksion.com", "adskeeper.com", "adskeeper.co.uk",
        "bidgear.com", "bidvertiser.com", "infolinks.com", "skimresources.com", "viglink.com",
        "adcash.com", "popmyads.com", "popunderjs.com", "juicyads.net", "trafficforce.com",
        "a-ads.com", "coinzilla.com", "bitmedia.io", "coin-hive.com", "coinhive.com",
        "jsecoin.com", "cryptoloot.pro", "wmcdp.io", "tsyndicate.net", "realsrv.net",
        // Social / Mobile Attribution & Trackers
        "connect.facebook.net", "an.facebook.com", "pixel.facebook.com",
        "analytics.tiktok.com", "ads.tiktok.com", "log.tiktokv.com",
        "ads-twitter.com", "analytics.twitter.com", "ads.linkedin.com", "snap.licdn.com",
        "app-measurement.com", "branch.io", "adjust.com", "appsflyer.com", "kochava.com"
    )

    private val blockedUrlPatterns = listOf(
        "/pagead/", "/adserver", "/adserv", "/popunder", "/popup", "/pop.js",
        "doubleclick.net", "googlesyndication", "googleadservices", "vast.xml", "vpaid",
        "ima3.js", "/banners/", "/ads/", "/ad_tag", "/adunit", "/prebid", "hb_bid",
        "exoclick", "trafficjunky", "juicyads", "popads", "adsterra", "propeller",
        "hilltopads", "clickadu", "monetag", "ero-advertising", "plugrush",
        "trafficstars", "tsyndicate", "adskeeper", "mgid.com", "taboola", "outbrain",
        "outstream", "interstitial", "clicktrack", "trackclick", "/pixel?", "/beacon?"
    )

    private val neverBlockExtensions = listOf(
        ".mp4", ".m3u8", ".webm", ".m4v", ".m4s", ".mp3", ".m4a", ".aac", ".ogg"
    )

    fun isAdRequest(url: String, pageHost: String?): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

        val pathPart = lower.substringBefore('?')
        if (neverBlockExtensions.any { pathPart.endsWith(it) } ||
            lower.contains(".m3u8") ||
            lower.contains(".mp4") ||
            lower.contains("videoplayback") ||
            lower.contains("mime_type=video")
        ) {
            return false
        }

        val host = runCatching { Uri.parse(lower).host.orEmpty() }.getOrDefault("")
        if (host.isBlank()) return false

        // Block common ad subdomains even on first-party sites (ads.example.com, adserver.example.com)
        if (host.startsWith("ads.") || host.startsWith("ad.") || host.startsWith("adserver.") ||
            host.startsWith("pop.") || host.startsWith("track.") || host.startsWith("analytics.")
        ) {
            return true
        }

        // Check exact domain and parent domains
        var cursor = host
        while (cursor.contains('.')) {
            if (blockedHosts.contains(cursor)) return true
            cursor = cursor.substringAfter('.')
        }

        // Apply URL pattern matching
        val isThirdParty = pageHost.isNullOrBlank() || !isSameSite(host, pageHost)
        for (pattern in blockedUrlPatterns) {
            if (lower.contains(pattern)) {
                if (isThirdParty || pattern.startsWith("/ads/") || pattern.contains("popunder") || pattern.contains("vast")) {
                    return true
                }
            }
        }
        return false
    }

    fun isSameSite(hostA: String, hostB: String): Boolean {
        val a = hostA.lowercase(Locale.US).removePrefix("www.").removePrefix("m.")
        val b = hostB.lowercase(Locale.US).removePrefix("www.").removePrefix("m.")
        return a == b || a.endsWith(".$b") || b.endsWith(".$a")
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
                // 1. Lock down popups
                Object.defineProperty(window, 'open', {
                    value: function() { return null; },
                    writable: false,
                    configurable: false
                });
                if (navigator.sendBeacon) {
                    var origBeacon = navigator.sendBeacon.bind(navigator);
                    navigator.sendBeacon = function(url, data) {
                        if (url && /doubleclick|analytics|pixel|track|ads|exoclick|juicy|traffic/i.test(url)) {
                            return true;
                        }
                        return origBeacon(url, data);
                    };
                }

                // 2. Inject strict CSS hiding ad slots & pop overlays
                if (!document.getElementById('mexxz-adblock-css')) {
                    var style = document.createElement('style');
                    style.id = 'mexxz-adblock-css';
                    style.innerHTML = [
                        '[id*="ad_"], [id*="-ad-"], [id^="ad-"], [id$="-ad"],',
                        '[class*="ad-banner"], [class*="ad_banner"], [class*="ad-box"], [class*="ad-slot"],',
                        '[class*="popup-ad"], [class*="popunder"], [class*="exo-"], [class*="tj_"],',
                        '[class*="juicy"], [class*="adsterra"], [data-ad], [data-ad-slot],',
                        'iframe[src*="doubleclick"], iframe[src*="googlesyndication"],',
                        'iframe[src*="exoclick"], iframe[src*="trafficjunky"], iframe[src*="juicyads"],',
                        'iframe[src*="adsterra"], iframe[src*="propeller"], iframe[src*="hilltop"],',
                        '.adsbygoogle, ins.adsbygoogle, .ad-overlay, .video-ads, .ytp-ad-module',
                        '{ display: none !important; visibility: hidden !important; width: 0 !important; height: 0 !important; pointer-events: none !important; }'
                    ].join(' ');
                    (document.head || document.documentElement).appendChild(style);
                }

                // 3. Remove invisible click-jacking overlays placed over video players
                function cleanOverlays() {
                    try {
                        var vw = window.innerWidth || 360;
                        var vh = window.innerHeight || 640;
                        document.querySelectorAll('div, a, section').forEach(function(el) {
                            if (el.tagName === 'VIDEO' || el.querySelector('video')) return;
                            var st = window.getComputedStyle(el);
                            var z = parseInt(st.zIndex, 10);
                            if ((st.position === 'fixed' || st.position === 'absolute') && z >= 999) {
                                var rect = el.getBoundingClientRect();
                                var coversMost = rect.width >= vw * 0.7 && rect.height >= vh * 0.5;
                                var isTransparent = parseFloat(st.opacity) < 0.15 || st.backgroundColor === 'rgba(0, 0, 0, 0)' || st.backgroundColor === 'transparent';
                                if (coversMost && isTransparent && el.innerText.trim().length < 20) {
                                    el.style.setProperty('display', 'none', 'important');
                                    el.style.setProperty('pointer-events', 'none', 'important');
                                }
                            }
                        });
                    } catch (e) {}
                }
                cleanOverlays();

                // 4. MutationObserver to catch dynamically injected ad iframes & overlays
                if (!window.__mexxzObserverInstalled && document.documentElement) {
                    window.__mexxzObserverInstalled = true;
                    var obs = new MutationObserver(function() { cleanOverlays(); });
                    obs.observe(document.documentElement, { childList: true, subtree: true });
                }
            } catch (e) {}
        })();
    """.trimIndent()
}
