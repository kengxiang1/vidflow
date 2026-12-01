package com.vidflow.app.util

import java.net.URI
import java.util.Locale

/**
 * Centralized URL, host, filename sanitization, and SSRF-safety helpers
 * shared across download, browser, sniffer, and ad-block components.
 */
object UrlUtils {

    private val MULTI_PART_PUBLIC_SUFFIXES = setOf(
        "workers.dev",
        "pages.dev",
        "cloudfront.net",
        "googleapis.com",
        "amazonaws.com",
        "github.io",
        "herokuapp.com",
        "appspot.com",
        "co.uk",
        "org.uk",
        "ac.uk",
        "com.au",
        "net.au",
        "org.au",
        "co.jp",
        "ne.jp",
        "or.jp",
        "com.br",
        "com.cn",
        "co.kr",
        "co.in",
        "com.sg",
        "com.hk",
        "com.tw"
    )

    private val SHARE_URL_REGEX = Regex(
        "https?://[A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]+",
        RegexOption.IGNORE_CASE
    )

    /**
     * Extracts a normalized lowercase host without a leading `www.` prefix,
     * handling optional `blob:` prefixes and scheme-less host inputs.
     */
    fun extractHost(rawUrl: String): String {
        return runCatching {
            var trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.startsWith("blob:", ignoreCase = true)) {
                trimmed = trimmed.substring(5).trim()
            }
            val uri = if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                URI("https://$trimmed")
            } else {
                URI(trimmed)
            }
            uri.host
                ?.lowercase(Locale.ROOT)
                ?.removePrefix("[")
                ?.removeSuffix("]")
                ?.trimEnd('.')
                ?.removePrefix("www.")
                ?: ""
        }.getOrDefault("")
    }

    /**
     * Returns true if [hostA] and [hostB] represent the same site or subdomain relationship,
     * while avoiding false matches on shared multi-tenant hosting / ccTLD suffixes.
     */
    fun isSameSiteOrSubdomain(hostA: String, hostB: String): Boolean {
        val a = hostA.trim().lowercase(Locale.ROOT).trimEnd('.').removePrefix("www.")
        val b = hostB.trim().lowercase(Locale.ROOT).trimEnd('.').removePrefix("www.")
        if (a.isBlank() || b.isBlank()) return false
        if (a == b || a.endsWith(".$b") || b.endsWith(".$a")) return true

        val partsA = a.split('.')
        val partsB = b.split('.')
        if (partsA.size < 2 || partsB.size < 2) return false

        val suffixA = "${partsA[partsA.size - 2]}.${partsA.last()}"
        val suffixB = "${partsB[partsB.size - 2]}.${partsB.last()}"
        if (suffixA != suffixB) return false

        return suffixA !in MULTI_PART_PUBLIC_SUFFIXES
    }

    /**
     * Performs a fast syntactic check (no live DNS lookup) ensuring [rawUrl] is a public
     * `http://` or `https://` URL and does not target localhost, link-local, metadata,
     * private IPv4/IPv6 ranges, or obfuscated numeric/octal/hex IP literals.
     */
    fun isSafePublicHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false

        val rawHost = uri.host ?: return false
        val host = rawHost
            .lowercase(Locale.ROOT)
            .removePrefix("[")
            .removeSuffix("]")
            .trimEnd('.')
        if (host.isEmpty()) return false

        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host == "ip6-localhost" ||
            host == "ip6-loopback"
        ) {
            return false
        }

        // IPv6 literal check
        if (host.contains(':')) {
            return isPublicIpv6Literal(host)
        }

        // Single integer or hex IP obfuscation (e.g., 2130706433, 0x7f000001)
        if (host.matches(Regex("^\\d+$")) || host.matches(Regex("^0x[0-9a-f]+$"))) {
            return false
        }

        // Dotted numeric / IPv4 (including octal/hex/shortened IPv4 forms like 127.1 or 0177.0.0.1)
        val labels = host.split('.')
        if (labels.isNotEmpty() && labels.all { it.matches(Regex("^(?:0x[0-9a-f]+|[0-9]+)$")) }) {
            if (labels.size != 4) return false
            val octets = IntArray(4)
            for (i in 0 until 4) {
                val part = labels[i]
                if (part.startsWith("0x") || (part.length > 1 && part.startsWith("0"))) {
                    return false
                }
                val value = part.toIntOrNull() ?: return false
                if (value !in 0..255) return false
                octets[i] = value
            }
            return isPublicIpv4Octets(octets[0], octets[1], octets[2], octets[3])
        }

        return true
    }

    private fun isPublicIpv4Octets(a: Int, b: Int, c: Int, d: Int): Boolean {
        if (a == 0) return false // 0.0.0.0/8 "this network"
        if (a == 10) return false // 10.0.0.0/8 private
        if (a == 127) return false // 127.0.0.0/8 loopback
        if (a == 169 && b == 254) return false // 169.254.0.0/16 link-local & metadata
        if (a == 172 && b in 16..31) return false // 172.16.0.0/12 private
        if (a == 192 && b == 168) return false // 192.168.0.0/16 private
        if (a == 100 && b in 64..127) return false // 100.64.0.0/10 CGNAT
        if (a == 192 && b == 0 && (c == 0 || c == 2)) return false // IETF protocol / TEST-NET-1
        if (a == 198 && (b == 18 || b == 19)) return false // benchmarking
        if (a >= 224) return false // multicast / reserved (including 255.255.255.255)
        @Suppress("UNUSED_VARIABLE") val unused = d
        return true
    }

    private fun isPublicIpv6Literal(rawIp6: String): Boolean {
        val ip6 = rawIp6.substringBefore('%').lowercase(Locale.ROOT)
        if (ip6.isEmpty()) return false

        // Unspecified or loopback shorthand / full forms
        if (ip6 == "::" || ip6 == "::1") return false

        // IPv4-mapped / compatible suffixes (e.g. ::ffff:127.0.0.1, ::ffff:7f00:1, 0:0:0:0:0:ffff:127.0.0.1)
        val lastColon = ip6.lastIndexOf(':')
        val tail = if (lastColon >= 0) ip6.substring(lastColon + 1) else ""
        if (tail.contains('.')) {
            val parts = tail.split('.')
            if (parts.size != 4) return false
            val octets = parts.map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            return isPublicIpv4Octets(octets[0], octets[1], octets[2], octets[3])
        }

        // Expand compressed :: into 8 16-bit hextets
        val sides = ip6.split("::")
        if (sides.size > 2) return false
        val left = if (sides[0].isEmpty()) emptyList() else sides[0].split(':')
        val right = if (sides.size == 2 && sides[1].isNotEmpty()) sides[1].split(':') else emptyList()
        val missing = 8 - (left.size + right.size)
        if ((sides.size == 1 && missing != 0) || (sides.size == 2 && missing < 1)) return false

        val hextets = IntArray(8)
        var idx = 0
        for (h in left) {
            hextets[idx++] = h.toIntOrNull(16)?.takeIf { it in 0..0xFFFF } ?: return false
        }
        repeat(missing) {
            hextets[idx++] = 0
        }
        for (h in right) {
            hextets[idx++] = h.toIntOrNull(16)?.takeIf { it in 0..0xFFFF } ?: return false
        }

        val isAllZeroExceptLast = (0..6).all { hextets[it] == 0 }
        if (isAllZeroExceptLast && (hextets[7] == 0 || hextets[7] == 1)) return false // :: or ::1

        // IPv4-mapped ::ffff:AABB:CCDD (0:0:0:0:0:ffff:w0:w1)
        val isMappedPrefix = (0..4).all { hextets[it] == 0 } && (hextets[5] == 0xFFFF || hextets[5] == 0)
        if (isMappedPrefix) {
            val w0 = hextets[6]
            val w1 = hextets[7]
            return isPublicIpv4Octets((w0 ushr 8) and 0xFF, w0 and 0xFF, (w1 ushr 8) and 0xFF, w1 and 0xFF)
        }

        val first = hextets[0]
        if ((first and 0xFE00) == 0xFC00) return false // fc00::/7 Unique Local
        if ((first and 0xFFC0) == 0xFE80) return false // fe80::/10 Link-Local
        if ((first and 0xFF00) == 0xFF00) return false // ff00::/8 Multicast

        return true
    }

    /**
     * Sanitizes an untrusted filename to prevent path traversal, control-character injection,
     * and OS-disallowed filesystem characters while preserving extension when truncated.
     */
    fun sanitizeFileName(rawName: String, fallback: String = "video.mp4"): String {
        val noControl = rawName
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\.{2,}"), ".")
            .trim()
            .trim('.')
            .trim()

        if (noControl.isBlank() || noControl == "." || noControl == "..") {
            return fallback
        }

        if (noControl.length <= 120) {
            return noControl
        }

        val lastDot = noControl.lastIndexOf('.')
        return if (lastDot in 1 until noControl.length - 1 && (noControl.length - lastDot) <= 10) {
            val ext = noControl.substring(lastDot)
            val stem = noControl.substring(0, (120 - ext.length).coerceAtLeast(1)).trimEnd('.')
            if (stem.isBlank()) fallback else "$stem$ext"
        } else {
            noControl.take(120).trimEnd('.').ifBlank { fallback }
        }
    }

    /**
     * Extracts the first HTTP/HTTPS URL from shared text using RFC 3986 characters,
     * trimming trailing sentence punctuation or unmatched closing brackets.
     */
    fun extractUrlFromSharedText(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = SHARE_URL_REGEX.find(text.trim()) ?: return null
        var candidate = match.value

        while (candidate.isNotEmpty()) {
            val last = candidate.last()
            val shouldTrim = when (last) {
                '.', ',', ';', '>', '!' -> true
                '?' -> candidate.indexOf('?') == candidate.lastIndex
                ')' -> candidate.count { it == ')' } > candidate.count { it == '(' }
                ']' -> candidate.count { it == ']' } > candidate.count { it == '[' }
                else -> false
            }
            if (shouldTrim) {
                candidate = candidate.dropLast(1)
            } else {
                break
            }
        }

        return candidate.takeIf { it.isNotBlank() && isSafePublicHttpUrl(it) }
    }
}
