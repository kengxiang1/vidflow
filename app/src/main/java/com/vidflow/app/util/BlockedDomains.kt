package com.vidflow.app.util

import java.util.Locale

/**
 * Registry of domains blocked from downloading due to terms of service,
 * digital rights management (DRM), or copyright compliance policies.
 *
 * Downloads from these services are strictly prohibited to comply with
 * platform guidelines and copyright law.
 */
object BlockedDomains {

    private val BLOCKED_HOSTS: Set<String> = setOf(
        "netflix.com",
        "disneyplus.com",
        "primevideo.com",
        "spotify.com",
        "hulu.com",
        "hbomax.com",
        "max.com",
        "peacocktv.com",
        "paramountplus.com",
        "appletv.apple.com",
        "crunchyroll.com",
        "funimation.com",
        "tiktok.com",
        "instagram.com",
        "facebook.com"
    )

    private val UNSUPPORTED_EXTENSIONS = listOf(".mpd", ".ism", ".dash")
    private val DRM_TOKENS = listOf("drm", "widevine", "playready", "fairplay")

    fun isBlobUrl(rawUrl: String): Boolean = rawUrl.trim().startsWith("blob:", ignoreCase = true)

    fun isUnsupportedOrDrmUrl(rawUrl: String): Boolean {
        if (isBlobUrl(rawUrl)) return true
        val path = rawUrl.trim().substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        if (UNSUPPORTED_EXTENSIONS.any { path.endsWith(it) }) {
            return true
        }
        return DRM_TOKENS.any { path.contains(it) }
    }

    /**
     * Checks whether the given [rawUrl] belongs to a prohibited or DRM-protected service.
     *
     * @param rawUrl The URL string to evaluate.
     * @return `true` if the URL is from a blocked domain; `false` otherwise.
     */
    fun isBlocked(rawUrl: String): Boolean {
        if (isBlobUrl(rawUrl)) return true
        val normalizedHost = UrlUtils.extractHost(rawUrl)
        if (normalizedHost.isEmpty()) return false

        return BLOCKED_HOSTS.any { blocked ->
            normalizedHost == blocked || normalizedHost.endsWith(".$blocked")
        }
    }

    /**
     * Returns a user-friendly explanation if the domain is restricted, or null if allowed.
     */
    fun getBlockedReason(rawUrl: String): String? {
        if (isBlobUrl(rawUrl)) {
            return "This video can't be saved"
        }
        val normalizedHost = UrlUtils.extractHost(rawUrl)
        if (normalizedHost.isEmpty()) return null

        val matchedDomain = BLOCKED_HOSTS.firstOrNull { blocked ->
            normalizedHost == blocked || normalizedHost.endsWith(".$blocked")
        }

        return matchedDomain?.let {
            "Downloading from $it is not supported in compliance with platform terms and copyright policies."
        }
    }
}
