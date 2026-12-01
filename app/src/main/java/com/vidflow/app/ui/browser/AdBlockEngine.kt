package com.vidflow.app.ui.browser

import android.content.Context
import com.vidflow.app.util.UrlUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * High-performance Ad & Tracker blocking engine implementing EasyList and EasyPrivacy
 * filter specifications with `$domain=` / `$third-party` / `$popup` / `$badfilter` / `$generichide`
 * support, atomic immutable rule snapshots, and cosmetic CSS element hiding.
 */
@Singleton
class AdBlockEngine internal constructor(
    private val context: Context?,
    private val okHttpClient: OkHttpClient?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {
    private enum class PartyConstraint {
        ANY,
        THIRD_PARTY_ONLY,
        FIRST_PARTY_ONLY
    }

    private data class ParsedOptions(
        val includeDomains: Set<String> = emptySet(),
        val excludeDomains: Set<String> = emptySet(),
        val party: PartyConstraint = PartyConstraint.ANY,
        val popupOnly: Boolean = false,
        val isBadfilter: Boolean = false,
        val isDocument: Boolean = false,
        val isGenericHide: Boolean = false,
        val isElemHide: Boolean = false,
        val hasNetworkTypeOptions: Boolean = false,
        val hasUnsupported: Boolean = false
    ) {
        val hasConstraints: Boolean
            get() = excludeDomains.isNotEmpty() || party != PartyConstraint.ANY || popupOnly
    }

    private data class NetworkRule(
        val domainAnchor: String? = null,
        val pathPattern: String? = null,
        val excludeDomains: Set<String> = emptySet(),
        val party: PartyConstraint = PartyConstraint.ANY,
        val popupOnly: Boolean = false
    ) {
        fun matchesRequest(
            reqHost: String,
            lowerReq: String,
            pageHost: String,
            isFirstParty: Boolean,
            isPopupOrRedirect: Boolean
        ): Boolean {
            if (popupOnly && !isPopupOrRedirect) return false
            when (party) {
                PartyConstraint.THIRD_PARTY_ONLY -> if (isFirstParty || pageHost.isEmpty()) return false
                PartyConstraint.FIRST_PARTY_ONLY -> if (!isFirstParty) return false
                PartyConstraint.ANY -> {}
            }
            if (excludeDomains.isNotEmpty() && pageHost.isNotEmpty() && matchesDomainSet(pageHost, excludeDomains)) {
                return false
            }
            if (domainAnchor != null && !matchesDomainSuffix(reqHost, domainAnchor)) {
                return false
            }
            if (pathPattern != null && !lowerReq.contains(pathPattern)) {
                return false
            }
            return domainAnchor != null || pathPattern != null
        }
    }

    private data class PendingNetworkRule(
        val isException: Boolean,
        val canonicalKeyExact: String,
        val canonicalKeyBase: String,
        val includeDomains: Set<String>,
        val hasConstraints: Boolean,
        val rule: NetworkRule
    )

    private class CompiledFilterSet(
        val globalBlockDomains: Set<String> = emptySet(),
        val constrainedBlockDomains: Map<String, List<NetworkRule>> = emptyMap(),
        val blockPathNgramIndex: Map<Int, List<NetworkRule>> = emptyMap(),
        val blockFallbackPaths: List<NetworkRule> = emptyList(),
        val scopedBlockRulesByPageDomain: Map<String, List<NetworkRule>> = emptyMap(),
        val globalExceptionDomains: Set<String> = emptySet(),
        val constrainedExceptionDomains: Map<String, List<NetworkRule>> = emptyMap(),
        val exceptionPathNgramIndex: Map<Int, List<NetworkRule>> = emptyMap(),
        val exceptionFallbackPaths: List<NetworkRule> = emptyList(),
        val scopedExceptionRulesByPageDomain: Map<String, List<NetworkRule>> = emptyMap(),
        val documentWhitelistDomains: Set<String> = emptySet(),
        val generichideDomains: Set<String> = emptySet(),
        val elemhideDomains: Set<String> = emptySet(),
        val globalCosmeticSelectors: List<String> = emptyList(),
        val domainCosmeticSelectors: Map<String, List<String>> = emptyMap(),
        val totalRuleCount: Int = 0
    )

    @Inject
    constructor(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient
    ) : this(context, okHttpClient, Unit) {
        // Load fast built-in default rules immediately so initial app startup never blocks on disk I/O
        parseFilterRules(DEFAULT_FILTER_RULES.asSequence())

        // Load downloaded EasyList / EasyPrivacy file asynchronously off the main thread
        engineScope.launch {
            val dir = File(context.filesDir, "adblock")
            val filterFile = File(dir, "filters.txt")
            if (filterFile.exists() && filterFile.length() > 0L) {
                runCatching {
                    val compiled = filterFile.useLines { fileLines ->
                        compileFilterSet(DEFAULT_FILTER_RULES.asSequence() + fileLines)
                    }
                    activeRules = compiled
                    cachedCosmeticScript = null
                    cachedCosmeticScriptSet = null
                    _filterRulesCount.value = compiled.totalRuleCount
                    runCatching {
                        File(dir, "parser_version").writeText(PARSER_VERSION.toString())
                    }
                }
            }
        }
    }

    internal constructor(initialRules: List<String> = emptyList()) : this(null, null, Unit) {
        if (initialRules.isNotEmpty()) {
            parseFilterRules(initialRules.asSequence())
        }
    }

    private val engineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val compileLock = Any()

    private val _totalBlockedCount = MutableStateFlow(0)
    val totalBlockedCount: StateFlow<Int> = _totalBlockedCount.asStateFlow()

    private val _filterRulesCount = MutableStateFlow(0)
    val filterRulesCount: StateFlow<Int> = _filterRulesCount.asStateFlow()

    private val hostBlockedCounts = ConcurrentHashMap<String, AtomicInteger>()

    @Volatile
    private var activeRules = CompiledFilterSet()

    @Volatile
    private var cachedCosmeticScript: String? = null

    @Volatile
    private var cachedCosmeticScriptSet: CompiledFilterSet? = null

    private val explicitAdPaths = listOf(
        "/ads/", "/adserver", "/pagead/", "/popunder", "/advertisement", "/ad-banner", "/ad_banner",
        "/vast", "/vast.php", "/vast?", "/preroll", "/midroll", "ad_tag", "adsystem", "/adbreak",
        "youtube.com/api/stats/ads", "youtube.com/pagead/", "youtube.com/ptracking", "/get_midroll_"
    )

    /**
     * Parses ABP / EasyList formatted filter lines and merges them cleanly with active rules.
     * Note: Used directly by tests or incremental additions; builds an atomic immutable snapshot.
     */
    fun parseFilterRules(lines: Sequence<String>) {
        synchronized(compileLock) {
            val base = activeRules
            val compiled = compileFilterSet(lines, mergeInto = base)
            activeRules = compiled
            cachedCosmeticScript = null
            cachedCosmeticScriptSet = null
            _filterRulesCount.value = compiled.totalRuleCount
        }
    }

    private fun compileFilterSet(
        lines: Sequence<String>,
        mergeInto: CompiledFilterSet? = null
    ): CompiledFilterSet {
        val globalBlockDomains = HashSet<String>()
        val constrainedBlockDomains = HashMap<String, MutableList<NetworkRule>>()
        val blockPathRules = ArrayList<NetworkRule>()
        val scopedBlockRules = HashMap<String, MutableList<NetworkRule>>()

        val globalExceptionDomains = HashSet<String>()
        val constrainedExceptionDomains = HashMap<String, MutableList<NetworkRule>>()
        val exceptionPathRules = ArrayList<NetworkRule>()
        val scopedExceptionRules = HashMap<String, MutableList<NetworkRule>>()

        val documentWhitelistDomains = HashSet<String>()
        val generichideDomains = HashSet<String>()
        val elemhideDomains = HashSet<String>()
        val globalCosmeticSet = LinkedHashSet<String>()
        val domainCosmeticMap = HashMap<String, LinkedHashSet<String>>()

        if (mergeInto != null) {
            globalBlockDomains.addAll(mergeInto.globalBlockDomains)
            mergeInto.constrainedBlockDomains.forEach { (k, v) -> constrainedBlockDomains[k] = v.toMutableList() }
            mergeInto.blockPathNgramIndex.values.forEach { blockPathRules.addAll(it) }
            blockPathRules.addAll(mergeInto.blockFallbackPaths)
            mergeInto.scopedBlockRulesByPageDomain.forEach { (k, v) -> scopedBlockRules[k] = v.toMutableList() }

            globalExceptionDomains.addAll(mergeInto.globalExceptionDomains)
            mergeInto.constrainedExceptionDomains.forEach { (k, v) -> constrainedExceptionDomains[k] = v.toMutableList() }
            mergeInto.exceptionPathNgramIndex.values.forEach { exceptionPathRules.addAll(it) }
            exceptionPathRules.addAll(mergeInto.exceptionFallbackPaths)
            mergeInto.scopedExceptionRulesByPageDomain.forEach { (k, v) -> scopedExceptionRules[k] = v.toMutableList() }

            documentWhitelistDomains.addAll(mergeInto.documentWhitelistDomains)
            generichideDomains.addAll(mergeInto.generichideDomains)
            elemhideDomains.addAll(mergeInto.elemhideDomains)
            globalCosmeticSet.addAll(mergeInto.globalCosmeticSelectors)
            mergeInto.domainCosmeticSelectors.forEach { (k, v) ->
                domainCosmeticMap[k] = LinkedHashSet(v)
            }
        }

        val pendingRules = ArrayList<PendingNetworkRule>()
        val badfilterKeys = HashSet<String>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) {
                continue
            }

            // Skip procedural / exception cosmetic rules / scriptlets
            if (line.contains("#@#") || line.contains("#?#") || line.contains("#$#")) {
                continue
            }

            // Cosmetic hiding rules (##... or domain##...)
            val cosmeticIdx = line.indexOf("##")
            if (cosmeticIdx >= 0) {
                val domainPrefix = line.substring(0, cosmeticIdx).trim()
                val selector = line.substring(cosmeticIdx + 2).trim()
                if (selector.startsWith("+js(") ||
                    selector.contains(":has(") ||
                    selector.contains(":-abp-") ||
                    selector.contains(":style(") ||
                    selector.contains(":xpath(") ||
                    selector.contains(":matches-css") ||
                    selector.contains(":upward(") ||
                    selector.contains(":remove(") ||
                    selector.contains(":watch-attr(") ||
                    !isSafeCssSelector(selector)
                ) {
                    continue
                }

                if (domainPrefix.isEmpty()) {
                    if (globalCosmeticSet.size < MAX_GLOBAL_COSMETIC_SELECTORS) {
                        globalCosmeticSet.add(selector)
                    }
                } else {
                    val domains = domainPrefix.split(',')
                    if (!domains.any { it.trim().startsWith("~") }) {
                        for (rawDom in domains) {
                            val host = normalizeHostToken(rawDom)
                            if (host.isNotEmpty() && !host.contains('*') && host.contains('.')) {
                                val existingSet = domainCosmeticMap[host]
                                if (existingSet != null) {
                                    if (existingSet.size < MAX_COSMETIC_PER_DOMAIN) {
                                        existingSet.add(selector)
                                    }
                                } else if (domainCosmeticMap.size < MAX_COSMETIC_DOMAINS) {
                                    domainCosmeticMap[host] = LinkedHashSet<String>().apply { add(selector) }
                                }
                            }
                        }
                    }
                }
                continue
            }

            // Network blocking & exception rules
            val isException = line.startsWith("@@")
            val bodyWithoutAt = if (isException) line.substring(2) else line
            val dollarIdx = findOptionsSeparatorIndex(bodyWithoutAt)
            val rawPattern = (if (dollarIdx >= 0) bodyWithoutAt.substring(0, dollarIdx) else bodyWithoutAt).trim()
            val rawOptions = if (dollarIdx >= 0) bodyWithoutAt.substring(dollarIdx + 1).trim() else ""

            if (rawPattern.isEmpty() || isRegexRule(rawPattern)) {
                continue
            }

            val options = parseOptions(rawOptions)
            if (options.hasUnsupported) {
                continue
            }

            val keyBase = "${if (isException) "@@" else ""}$rawPattern"
            val keyExact = "$keyBase|${options.party.name}|${options.popupOnly}"

            if (options.isBadfilter) {
                badfilterKeys.add(keyExact)
                if (!options.hasConstraints && options.includeDomains.isEmpty()) {
                    badfilterKeys.add(keyBase)
                }
                continue
            }

            // Handle cosmetic/document-level exceptions separately so they never allowlist network ads
            if (isException && (options.isGenericHide || options.isElemHide) && !options.isDocument && !options.hasNetworkTypeOptions) {
                if (rawPattern.startsWith("||")) {
                    val domain = extractDomainFromAnchor(rawPattern.substring(2))
                    if (domain.isNotEmpty() && !domain.contains('*') && domain.contains('.')) {
                        if (options.isElemHide) {
                            elemhideDomains.add(domain)
                        } else {
                            generichideDomains.add(domain)
                        }
                    }
                }
                continue
            }

            if (!isException && (options.isGenericHide || options.isElemHide)) {
                continue
            }

            if (isException && options.isDocument && !options.hasNetworkTypeOptions) {
                if (rawPattern.startsWith("||") && options.includeDomains.isEmpty() && !options.popupOnly) {
                    val afterAnchor = rawPattern.substring(2)
                    val hasSpecificPath = hasPathAfterHost(afterAnchor)
                    if (!hasSpecificPath) {
                        val domain = extractDomainFromAnchor(afterAnchor)
                        if (domain.isNotEmpty() && !domain.contains('*') && domain.contains('.')) {
                            documentWhitelistDomains.add(domain)
                        }
                    }
                }
                continue
            }

            val effectivePopupOnly = options.popupOnly || (!isException && options.isDocument && !options.hasNetworkTypeOptions)

            val parsedRule: NetworkRule? = when {
                rawPattern.startsWith("||") -> {
                    val afterAnchor = rawPattern.substring(2)
                    val hasSpecificPath = hasPathAfterHost(afterAnchor)
                    val domain = extractDomainFromAnchor(afterAnchor)
                    if (domain.isEmpty() || domain.contains('*') || domain.contains('^')) {
                        null
                    } else if (!isException && !hasSpecificPath && isEssentialMediaCdn(domain)) {
                        null
                    } else if (!hasSpecificPath) {
                        NetworkRule(
                            domainAnchor = domain,
                            pathPattern = null,
                            excludeDomains = options.excludeDomains,
                            party = options.party,
                            popupOnly = effectivePopupOnly
                        )
                    } else {
                        val cleanPath = ("/" + afterAnchor.substringAfter('/'))
                            .removeSuffix("^")
                            .removeSuffix("|")
                            .lowercase(Locale.ROOT)
                        if (cleanPath.contains('*') || cleanPath.contains('^') || cleanPath.length < 2) {
                            null
                        } else {
                            NetworkRule(
                                domainAnchor = domain,
                                pathPattern = cleanPath,
                                excludeDomains = options.excludeDomains,
                                party = options.party,
                                popupOnly = effectivePopupOnly
                            )
                        }
                    }
                }

                else -> {
                    val clean = rawPattern.removePrefix("|").removeSuffix("|").removeSuffix("^")
                    val lowerClean = clean.lowercase(Locale.ROOT)
                    val validLength = clean.length >= 5
                    val hasWildcards = clean.contains('*') || clean.contains('^')
                    val safeBlockingPrefix = isException || (
                        !clean.startsWith("/") ||
                            clean.startsWith("/ads/") ||
                            clean.startsWith("/adserver") ||
                            clean.startsWith("/pagead/") ||
                            clean.startsWith("/popunder") ||
                            clean.startsWith("/advertisement") ||
                            clean.startsWith("/vast.php") ||
                            clean.startsWith("/vast?")
                        )
                    val safeExceptionPattern = !isException || (
                        lowerClean !in OVERBROAD_EXCEPTION_LITERALS &&
                            !lowerClean.startsWith("://") &&
                            !lowerClean.startsWith("data:") &&
                            (lowerClean.contains('.') || lowerClean.contains('/'))
                        )
                    if (validLength && !hasWildcards && safeBlockingPrefix && safeExceptionPattern) {
                        NetworkRule(
                            domainAnchor = null,
                            pathPattern = lowerClean,
                            excludeDomains = options.excludeDomains,
                            party = options.party,
                            popupOnly = effectivePopupOnly
                        )
                    } else {
                        null
                    }
                }
            }

            if (parsedRule != null) {
                pendingRules.add(
                    PendingNetworkRule(
                        isException = isException,
                        canonicalKeyExact = keyExact,
                        canonicalKeyBase = keyBase,
                        includeDomains = options.includeDomains,
                        hasConstraints = options.hasConstraints || effectivePopupOnly,
                        rule = parsedRule
                    )
                )
            }
        }

        // Apply $badfilter cancellations and populate immutable index structures
        val seenBlockPathRules = HashSet<NetworkRule>(blockPathRules)
        val seenExceptionPathRules = HashSet<NetworkRule>(exceptionPathRules)

        for (pending in pendingRules) {
            if (pending.canonicalKeyExact in badfilterKeys || pending.canonicalKeyBase in badfilterKeys) {
                continue
            }

            val rule = pending.rule
            if (pending.includeDomains.isNotEmpty()) {
                val targetMap = if (pending.isException) scopedExceptionRules else scopedBlockRules
                for (incDom in pending.includeDomains) {
                    val list = targetMap.getOrPut(incDom) { ArrayList() }
                    if (rule !in list) list.add(rule)
                }
            } else if (rule.domainAnchor != null && rule.pathPattern == null) {
                if (pending.hasConstraints) {
                    val targetMap = if (pending.isException) constrainedExceptionDomains else constrainedBlockDomains
                    val list = targetMap.getOrPut(rule.domainAnchor) { ArrayList() }
                    if (rule !in list) list.add(rule)
                } else {
                    if (pending.isException) {
                        globalExceptionDomains.add(rule.domainAnchor)
                    } else {
                        globalBlockDomains.add(rule.domainAnchor)
                    }
                }
            } else if (rule.pathPattern != null) {
                if (pending.isException) {
                    if (seenExceptionPathRules.add(rule)) {
                        exceptionPathRules.add(rule)
                    }
                } else {
                    if (seenBlockPathRules.add(rule)) {
                        blockPathRules.add(rule)
                    }
                }
            }
        }

        val (blockPathNgramIndex, blockFallbackPaths) = buildPathNgramIndex(blockPathRules)
        val (exceptionPathNgramIndex, exceptionFallbackPaths) = buildPathNgramIndex(exceptionPathRules)

        val scopedBlockCount = scopedBlockRules.values.sumOf { it.size }
        val constrainedBlockDomainCount = constrainedBlockDomains.values.sumOf { it.size }
        val domainCosmeticCount = domainCosmeticMap.values.sumOf { it.size }
        val totalRules = globalBlockDomains.size +
            constrainedBlockDomainCount +
            blockPathRules.size +
            scopedBlockCount +
            globalCosmeticSet.size +
            domainCosmeticCount

        return CompiledFilterSet(
            globalBlockDomains = globalBlockDomains,
            constrainedBlockDomains = constrainedBlockDomains,
            blockPathNgramIndex = blockPathNgramIndex,
            blockFallbackPaths = blockFallbackPaths,
            scopedBlockRulesByPageDomain = scopedBlockRules,
            globalExceptionDomains = globalExceptionDomains,
            constrainedExceptionDomains = constrainedExceptionDomains,
            exceptionPathNgramIndex = exceptionPathNgramIndex,
            exceptionFallbackPaths = exceptionFallbackPaths,
            scopedExceptionRulesByPageDomain = scopedExceptionRules,
            documentWhitelistDomains = documentWhitelistDomains,
            generichideDomains = generichideDomains,
            elemhideDomains = elemhideDomains,
            globalCosmeticSelectors = globalCosmeticSet.toList(),
            domainCosmeticSelectors = domainCosmeticMap.mapValues { it.value.toList() },
            totalRuleCount = totalRules
        )
    }

    private fun buildPathNgramIndex(rules: List<NetworkRule>): Pair<Map<Int, List<NetworkRule>>, List<NetworkRule>> {
        val localIndex = HashMap<Int, MutableList<NetworkRule>>()
        val localFallback = ArrayList<NetworkRule>()
        for (rule in rules) {
            val p = rule.pathPattern ?: continue
            var indexed = false
            if (p.length >= 4) {
                for (i in (p.length - 4) downTo 0) {
                    val key = asciiFourGramKeyOrZero(p, i)
                    if (key != 0) {
                        localIndex.getOrPut(key) { ArrayList() }.add(rule)
                        indexed = true
                        break
                    }
                }
            }
            if (!indexed) {
                localFallback.add(rule)
            }
        }
        return localIndex to localFallback
    }

    private fun asciiFourGramKeyOrZero(text: String, offset: Int): Int {
        val c0 = text[offset].code
        val c1 = text[offset + 1].code
        val c2 = text[offset + 2].code
        val c3 = text[offset + 3].code
        if (c0 !in 1..127 || c1 !in 1..127 || c2 !in 1..127 || c3 !in 1..127) {
            return 0
        }
        return (c0 shl 24) or (c1 shl 16) or (c2 shl 8) or c3
    }

    private fun findOptionsSeparatorIndex(bodyWithoutAt: String): Int {
        val idx = bodyWithoutAt.lastIndexOf('$')
        if (idx < 0) return -1
        val after = bodyWithoutAt.substring(idx + 1)
        if (after.isEmpty() || after.contains('/')) return -1
        return idx
    }

    private fun isRegexRule(rawPattern: String): Boolean {
        if (!rawPattern.startsWith("/") || !rawPattern.endsWith("/") || rawPattern.length <= 2) {
            return false
        }
        val inner = rawPattern.substring(1, rawPattern.length - 1)
        return inner.any { ch ->
            ch == '\\' || ch == '(' || ch == ')' || ch == '[' || ch == ']' ||
                ch == '{' || ch == '}' || ch == '+' || ch == '?' || ch == '*'
        }
    }

    private fun hasPathAfterHost(afterAnchor: String): Boolean {
        val slashIdx = afterAnchor.indexOf('/')
        if (slashIdx < 0) return false
        val afterSlash = afterAnchor.substring(slashIdx + 1)
            .replace("^", "")
            .replace("|", "")
        return afterSlash.isNotEmpty()
    }

    private fun parseOptions(rawOptions: String): ParsedOptions {
        if (rawOptions.isEmpty()) return ParsedOptions()

        val includeDomains = HashSet<String>()
        val excludeDomains = HashSet<String>()
        var party = PartyConstraint.ANY
        var popupOnly = false
        var isBadfilter = false
        var isDocument = false
        var isGenericHide = false
        var isElemHide = false
        var hasNetworkTypeOptions = false
        var hasUnsupported = false

        for (rawToken in rawOptions.split(',')) {
            val token = rawToken.trim().lowercase(Locale.ROOT)
            if (token.isEmpty()) continue

            when {
                token == "badfilter" -> isBadfilter = true
                token == "third-party" || token == "3p" || token == "~first-party" -> {
                    party = PartyConstraint.THIRD_PARTY_ONLY
                }
                token == "~third-party" || token == "~3p" || token == "1p" || token == "first-party" -> {
                    party = PartyConstraint.FIRST_PARTY_ONLY
                }
                token == "popup" || token == "popunder" -> popupOnly = true
                token == "document" || token == "doc" || token == "all" -> isDocument = true
                token == "generichide" || token == "ghide" -> isGenericHide = true
                token == "elemhide" || token == "ehide" || token == "specifichide" -> isElemHide = true
                token == "important" || token == "match-case" -> {}
                token.startsWith("domain=") -> {
                    val domainListRaw = token.substringAfter("domain=")
                    if (domainListRaw.isBlank()) {
                        hasUnsupported = true
                    } else {
                        for (rawEntry in domainListRaw.split('|')) {
                            val trimmedEntry = rawEntry.trim()
                            if (trimmedEntry.isEmpty()) continue
                            val isNegated = trimmedEntry.startsWith("~")
                            val rawHost = if (isNegated) trimmedEntry.substring(1) else trimmedEntry
                            if (rawHost.startsWith("/") || rawHost.contains('*') || rawHost.contains('^')) {
                                hasUnsupported = true
                                continue
                            }
                            val host = normalizeHostToken(rawHost)
                            if (host.isEmpty() || !host.contains('.')) {
                                hasUnsupported = true
                            } else if (isNegated) {
                                excludeDomains.add(host)
                            } else {
                                includeDomains.add(host)
                            }
                        }
                    }
                }
                token in NETWORK_TYPE_TOKENS -> {
                    hasNetworkTypeOptions = true
                }
                token.startsWith("~") && token.substring(1) in NETWORK_TYPE_TOKENS -> {
                    hasNetworkTypeOptions = true
                }
                else -> {
                    hasUnsupported = true
                }
            }
        }

        return ParsedOptions(
            includeDomains = includeDomains,
            excludeDomains = excludeDomains,
            party = party,
            popupOnly = popupOnly,
            isBadfilter = isBadfilter,
            isDocument = isDocument,
            isGenericHide = isGenericHide,
            isElemHide = isElemHide,
            hasNetworkTypeOptions = hasNetworkTypeOptions,
            hasUnsupported = hasUnsupported
        )
    }

    /**
     * Protects essential video playback CDNs and player scripts (such as YouTube's googlevideo.com, ytimg.com,
     * and streaming CDNs) from being accidentally added as whole-domain blocks when parsing remote EasyList files.
     */
    private fun isEssentialMediaCdn(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        return ESSENTIAL_MEDIA_DOMAINS.any { d -> h == d || h.endsWith(".$d") }
    }

    /**
     * Evaluates whether a network request should be blocked.
     * Exception rules and essential media CDNs are evaluated first. First-party media is protected from overblocking.
     */
    fun shouldBlockRequest(
        requestUrl: String,
        pageUrl: String,
        adBlockEnabled: Boolean,
        isSiteShieldEnabled: Boolean,
        isPopupOrRedirect: Boolean = false,
        recordMetric: Boolean = true
    ): Boolean {
        if (!adBlockEnabled || !isSiteShieldEnabled) {
            return false
        }

        val rules = activeRules
        val reqHost = UrlUtils.extractHost(requestUrl)
        val pageHost = UrlUtils.extractHost(pageUrl)
        val lowerReq = requestUrl.lowercase(Locale.ROOT)
        val cleanReqPath = lowerReq.substringBefore('?').substringBefore('#')

        // 0. Never block direct video / audio streams or HLS/DASH manifests/segments unless from an explicit ad domain
        val isMediaStreamRequest = lowerReq.contains(".m3u8") ||
            cleanReqPath.endsWith(".m3u") ||
            cleanReqPath.contains(".m3u/") ||
            lowerReq.contains(".m3u?") ||
            lowerReq.contains(".mp4") ||
            cleanReqPath.endsWith(".flv") ||
            lowerReq.contains(".flv") ||
            cleanReqPath.endsWith(".f4v") ||
            cleanReqPath.endsWith(".m4v") ||
            lowerReq.contains(".m4v") ||
            cleanReqPath.endsWith(".mov") ||
            lowerReq.contains(".mov?") ||
            lowerReq.contains(".mov/") ||
            cleanReqPath.endsWith(".ts") ||
            lowerReq.contains(".ts?") ||
            cleanReqPath.endsWith(".m4s") ||
            lowerReq.contains(".m4s?") ||
            lowerReq.contains("/hls/") ||
            lowerReq.contains(".webm") ||
            lowerReq.contains(".mkv") ||
            lowerReq.contains("videoplayback") ||
            lowerReq.contains("mime=video") ||
            lowerReq.contains("mime_type=video") ||
            lowerReq.contains("mime=audio") ||
            reqHost.endsWith("googlevideo.com") ||
            reqHost == "googlevideo.com"

        // 1. Protect essential YouTube / media player infrastructure unless it's an explicit ad endpoint
        if (isEssentialMediaCdn(reqHost)) {
            val isExplicitYouTubeOrPlayerAd = explicitAdPaths.any { path -> lowerReq.contains(path) } ||
                lowerReq.contains("&adformat=") ||
                lowerReq.contains("?adformat=") ||
                lowerReq.contains("&ad_type=") ||
                lowerReq.contains("/get_midroll_") ||
                lowerReq.contains("youtube.com/api/stats/ads") ||
                lowerReq.contains("youtube.com/pagead/") ||
                lowerReq.contains("youtube.com/ptracking")
            if (isExplicitYouTubeOrPlayerAd && !reqHost.endsWith("googlevideo.com")) {
                if (recordMetric) recordBlocked(pageHost)
                return true
            }
            return false
        }

        // 2. Document-level whitelist exceptions (@@||site.com^$document)
        if (pageHost.isNotEmpty() && matchesDomainSet(pageHost, rules.documentWhitelistDomains)) {
            return false
        }

        val isFirstParty = isSameOriginOrSubdomain(reqHost, pageHost)

        // 3. Exception rules evaluation (domain-scoped + global/constrained)
        if (matchesScopedRules(
                pageHost = pageHost,
                scopedMap = rules.scopedExceptionRulesByPageDomain,
                reqHost = reqHost,
                lowerReq = lowerReq,
                isFirstParty = isFirstParty,
                isPopupOrRedirect = isPopupOrRedirect
            )
        ) {
            return false
        }
        if (matchesDomainSet(reqHost, rules.globalExceptionDomains)) {
            return false
        }
        if (matchesConstrainedDomainMap(
                reqHost = reqHost,
                domainMap = rules.constrainedExceptionDomains,
                lowerReq = lowerReq,
                pageHost = pageHost,
                isFirstParty = isFirstParty,
                isPopupOrRedirect = isPopupOrRedirect
            )
        ) {
            return false
        }
        if (matchesPathNgrams(
                lowerReq = lowerReq,
                ngramIndex = rules.exceptionPathNgramIndex,
                fallbackRules = rules.exceptionFallbackPaths,
                reqHost = reqHost,
                pageHost = pageHost,
                isFirstParty = isFirstParty,
                isPopupOrRedirect = isPopupOrRedirect
            )
        ) {
            return false
        }

        // 4. First-party check (never block legitimate first-party assets unless explicit ad path)
        if (isFirstParty) {
            val hasExplicitAdPath = explicitAdPaths.any { path -> lowerReq.contains(path) }
            if (!hasExplicitAdPath) {
                return false
            }
        }

        // 5. Domain-anchored blocking rules (evaluated before isMediaStreamRequest so ad-network VAST videos still block)
        val matchedDomainBlock = matchesDomainSet(reqHost, rules.globalBlockDomains) ||
            matchesConstrainedDomainMap(
                reqHost = reqHost,
                domainMap = rules.constrainedBlockDomains,
                lowerReq = lowerReq,
                pageHost = pageHost,
                isFirstParty = isFirstParty,
                isPopupOrRedirect = isPopupOrRedirect
            ) ||
            matchesScopedDomainRules(
                pageHost = pageHost,
                scopedMap = rules.scopedBlockRulesByPageDomain,
                reqHost = reqHost,
                lowerReq = lowerReq,
                isFirstParty = isFirstParty,
                isPopupOrRedirect = isPopupOrRedirect
            )
        if (matchedDomainBlock) {
            if (recordMetric) recordBlocked(pageHost)
            return true
        }

        // 6. If it's a media stream not from a known ad-network domain, allow it through
        if (isMediaStreamRequest) {
            return false
        }

        // 7. Scoped path blocks + n-gram indexed path patterns
        val matchedPathBlock = matchesScopedPathRules(
            pageHost = pageHost,
            scopedMap = rules.scopedBlockRulesByPageDomain,
            reqHost = reqHost,
            lowerReq = lowerReq,
            isFirstParty = isFirstParty,
            isPopupOrRedirect = isPopupOrRedirect
        ) || matchesPathNgrams(
            lowerReq = lowerReq,
            ngramIndex = rules.blockPathNgramIndex,
            fallbackRules = rules.blockFallbackPaths,
            reqHost = reqHost,
            pageHost = pageHost,
            isFirstParty = isFirstParty,
            isPopupOrRedirect = isPopupOrRedirect
        )
        if (matchedPathBlock) {
            if (recordMetric) recordBlocked(pageHost)
            return true
        }

        return false
    }

    private fun matchesConstrainedDomainMap(
        reqHost: String,
        domainMap: Map<String, List<NetworkRule>>,
        lowerReq: String,
        pageHost: String,
        isFirstParty: Boolean,
        isPopupOrRedirect: Boolean
    ): Boolean {
        if (reqHost.isEmpty() || domainMap.isEmpty()) return false
        var current = reqHost
        while (true) {
            val rules = domainMap[current]
            if (rules != null && rules.any { it.matchesRequest(reqHost, lowerReq, pageHost, isFirstParty, isPopupOrRedirect) }) {
                return true
            }
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) return false
            current = current.substring(dotIndex + 1)
        }
    }

    private fun matchesScopedRules(
        pageHost: String,
        scopedMap: Map<String, List<NetworkRule>>,
        reqHost: String,
        lowerReq: String,
        isFirstParty: Boolean,
        isPopupOrRedirect: Boolean
    ): Boolean {
        if (pageHost.isEmpty() || scopedMap.isEmpty()) return false
        var current = pageHost
        while (true) {
            val rules = scopedMap[current]
            if (rules != null && rules.any { it.matchesRequest(reqHost, lowerReq, pageHost, isFirstParty, isPopupOrRedirect) }) {
                return true
            }
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) return false
            current = current.substring(dotIndex + 1)
        }
    }

    private fun matchesScopedDomainRules(
        pageHost: String,
        scopedMap: Map<String, List<NetworkRule>>,
        reqHost: String,
        lowerReq: String,
        isFirstParty: Boolean,
        isPopupOrRedirect: Boolean
    ): Boolean {
        if (pageHost.isEmpty() || scopedMap.isEmpty()) return false
        var current = pageHost
        while (true) {
            val rules = scopedMap[current]
            if (rules != null && rules.any { it.domainAnchor != null && it.matchesRequest(reqHost, lowerReq, pageHost, isFirstParty, isPopupOrRedirect) }) {
                return true
            }
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) return false
            current = current.substring(dotIndex + 1)
        }
    }

    private fun matchesScopedPathRules(
        pageHost: String,
        scopedMap: Map<String, List<NetworkRule>>,
        reqHost: String,
        lowerReq: String,
        isFirstParty: Boolean,
        isPopupOrRedirect: Boolean
    ): Boolean {
        if (pageHost.isEmpty() || scopedMap.isEmpty()) return false
        var current = pageHost
        while (true) {
            val rules = scopedMap[current]
            if (rules != null && rules.any { it.domainAnchor == null && it.matchesRequest(reqHost, lowerReq, pageHost, isFirstParty, isPopupOrRedirect) }) {
                return true
            }
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) return false
            current = current.substring(dotIndex + 1)
        }
    }

    private fun matchesPathNgrams(
        lowerReq: String,
        ngramIndex: Map<Int, List<NetworkRule>>,
        fallbackRules: List<NetworkRule>,
        reqHost: String,
        pageHost: String,
        isFirstParty: Boolean,
        isPopupOrRedirect: Boolean
    ): Boolean {
        if (fallbackRules.isNotEmpty() && fallbackRules.any {
                it.matchesRequest(reqHost, lowerReq, pageHost, isFirstParty, isPopupOrRedirect)
            }
        ) {
            return true
        }
        if (lowerReq.length >= 4 && ngramIndex.isNotEmpty()) {
            for (i in 0..(lowerReq.length - 4)) {
                val key = asciiFourGramKeyOrZero(lowerReq, i)
                if (key != 0) {
                    val bucket = ngramIndex[key]
                    if (bucket != null && bucket.any {
                            it.matchesRequest(reqHost, lowerReq, pageHost, isFirstParty, isPopupOrRedirect)
                        }
                    ) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun isSafeCssSelector(selector: String): Boolean {
        if (selector.isEmpty()) return false
        for (ch in selector) {
            when (ch) {
                '<', '>', '{', '}', ';', '\r', '\n', '\u2028', '\u2029' -> return false
            }
        }
        return true
    }

    internal fun escapeJsStringLiteral(value: String): String {
        val sb = StringBuilder(value.length + 16)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\u2028' -> sb.append("\\u2028")
                '\u2029' -> sb.append("\\u2029")
                '<' -> sb.append("\\u003C")
                '>' -> sb.append("\\u003E")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun collectDomainCosmeticSelectors(
        pageHost: String,
        domainMap: Map<String, List<String>>
    ): List<String> {
        if (pageHost.isEmpty() || domainMap.isEmpty()) return emptyList()
        val result = ArrayList<String>()
        var current = pageHost
        while (true) {
            domainMap[current]?.let { result.addAll(it) }
            val dotIndex = current.indexOf('.')
            if (dotIndex < 0) return result
            current = current.substring(dotIndex + 1)
        }
    }

    /**
     * Returns an optimized JavaScript snippet injecting global + per-site cosmetic CSS element-hiding rules
     * (respecting `$generichide` / `$elemhide`) plus automatic YouTube ad-skipper / overlay cleaner.
     */
    fun getCosmeticCssSelectorScript(pageUrl: String = ""): String {
        val rules = activeRules
        val pageHost = UrlUtils.extractHost(pageUrl)
        val isElemHidden = pageHost.isNotEmpty() && matchesDomainSet(pageHost, rules.elemhideDomains)
        val isGenericHidden = pageHost.isNotEmpty() && matchesDomainSet(pageHost, rules.generichideDomains)
        val domainSelectors = collectDomainCosmeticSelectors(pageHost, rules.domainCosmeticSelectors)

        val canUseGlobalCache = pageHost.isEmpty() || (!isElemHidden && !isGenericHidden && domainSelectors.isEmpty())
        if (canUseGlobalCache && cachedCosmeticScriptSet === rules) {
            cachedCosmeticScript?.let { return it }
        }

        val combined = LinkedHashSet<String>()
        if (!isElemHidden && !isGenericHidden) {
            val baseGlobal = if (rules.globalCosmeticSelectors.isNotEmpty()) {
                rules.globalCosmeticSelectors
            } else {
                DEFAULT_COSMETIC_SELECTORS
            }
            for (sel in baseGlobal) {
                if (isSafeCssSelector(sel)) {
                    combined.add(sel)
                }
                if (combined.size >= MAX_GLOBAL_COSMETIC_SELECTORS) break
            }
        }
        if (!isElemHidden) {
            for (sel in domainSelectors) {
                if (isSafeCssSelector(sel)) {
                    combined.add(sel)
                }
            }
        }

        val selectors = combined.joinToString(", ")
        val escaped = escapeJsStringLiteral(selectors)
        val built = """
            (function() {
                try {
                    window.__vidflowCosmeticDisabled = false;
                    var styleId = 'vidflow-adblock-cosmetic';
                    var cssRule = '$escaped';
                    var existing = document.getElementById(styleId);
                    if (cssRule.length > 0) {
                        var cssText = cssRule + ' { display: none !important; height: 0 !important; min-height: 0 !important; visibility: hidden !important; }';
                        if (existing) {
                            if (existing.textContent !== cssText) {
                                existing.textContent = cssText;
                            }
                        } else {
                            var style = document.createElement('style');
                            style.id = styleId;
                            style.type = 'text/css';
                            style.appendChild(document.createTextNode(cssText));
                            (document.head || document.documentElement).appendChild(style);
                        }
                    } else if (existing && existing.parentNode) {
                        existing.parentNode.removeChild(existing);
                    }
                    if (window.location.hostname.indexOf('youtube.com') !== -1 && !window.__vidflowYtAdSkipInstalled) {
                        window.__vidflowYtAdSkipInstalled = true;
                        setInterval(function() {
                            try {
                                if (window.__vidflowCosmeticDisabled) { return; }
                                var skipBtn = document.querySelector('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button');
                                if (skipBtn) { skipBtn.click(); }
                                var overlayClose = document.querySelector('.ytp-ad-overlay-close-button');
                                if (overlayClose) { overlayClose.click(); }
                                var player = document.querySelector('.html5-video-player.ad-showing video');
                                if (player && !isNaN(player.duration) && player.duration > 0 && player.duration < 120) {
                                    player.currentTime = player.duration;
                                }
                            } catch(e) {}
                        }, 600);
                    }
                } catch(e) {}
            })();
        """.trimIndent()
        if (canUseGlobalCache) {
            cachedCosmeticScript = built
            cachedCosmeticScriptSet = rules
        }
        return built
    }

    /**
     * Removes any injected cosmetic hiding `<style>` tag and pauses the YouTube skipper when Shield is turned OFF.
     */
    fun getRemoveCosmeticCssScript(): String = """
        (function() {
            try {
                window.__vidflowCosmeticDisabled = true;
                var existing = document.getElementById('vidflow-adblock-cosmetic');
                if (existing && existing.parentNode) {
                    existing.parentNode.removeChild(existing);
                }
            } catch(e) {}
        })();
    """.trimIndent()

    /**
     * Updates EasyList and EasyPrivacy filter lists from remote mirrors using atomic disk + memory replacement.
     */
    suspend fun updateFilterLists(): Result<Int> = withContext(Dispatchers.IO) {
        val client = okHttpClient ?: return@withContext Result.failure(IllegalStateException("No OkHttpClient"))
        val ctx = context ?: return@withContext Result.failure(IllegalStateException("No Context"))

        val filterUrls = listOf(
            "https://easylist.to/easylist/easylist.txt",
            "https://easylist.to/easylist/easyprivacy.txt"
        )

        try {
            val allRules = StringBuilder()
            var fetchCount = 0

            for (url in filterUrls) {
                val request = Request.Builder().url(url).build()
                runCatching {
                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val body = response.body?.string()
                            if (!body.isNullOrBlank()) {
                                allRules.append(body).append("\n")
                                fetchCount++
                            }
                        }
                    }
                }
            }

            if (fetchCount > 0) {
                val dir = File(ctx.filesDir, "adblock")
                if (!dir.exists()) dir.mkdirs()
                val tmpFile = File(dir, "filters.txt.tmp")
                val filterFile = File(dir, "filters.txt")
                tmpFile.writeText(allRules.toString())
                if (!tmpFile.renameTo(filterFile)) {
                    filterFile.writeText(allRules.toString())
                    tmpFile.delete()
                }
                runCatching {
                    File(dir, "parser_version").writeText(PARSER_VERSION.toString())
                }

                val compiled = compileFilterSet(DEFAULT_FILTER_RULES.asSequence() + allRules.lineSequence())
                synchronized(compileLock) {
                    activeRules = compiled
                    cachedCosmeticScript = null
                    cachedCosmeticScriptSet = null
                    _filterRulesCount.value = compiled.totalRuleCount
                }
                Result.success(compiled.totalRuleCount)
            } else {
                Result.failure(Exception("Failed to download filter lists from remote mirrors"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getHostBlockedCount(host: String): Int {
        val normalized = normalizeHostToken(host)
        return hostBlockedCounts[normalized]?.get() ?: 0
    }

    fun resetBlockedCounts() {
        _totalBlockedCount.value = 0
        hostBlockedCounts.clear()
    }

    private fun recordBlocked(pageHost: String) {
        _totalBlockedCount.update { it + 1 }
        if (pageHost.isNotEmpty()) {
            val normalized = normalizeHostToken(pageHost)
            hostBlockedCounts.computeIfAbsent(normalized) { AtomicInteger(0) }.incrementAndGet()
        }
    }

    private fun normalizeHostToken(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ROOT)
            .trimEnd('.')
            .removePrefix("www.")
    }

    private fun extractDomainFromAnchor(rule: String): String {
        val delimiterIdx = rule.indexOfAny(charArrayOf('^', '/', '$', '?'))
        val raw = if (delimiterIdx != -1) rule.substring(0, delimiterIdx) else rule
        return normalizeHostToken(raw)
    }

    private fun isSameOriginOrSubdomain(host1: String, host2: String): Boolean {
        return UrlUtils.isSameSiteOrSubdomain(host1, host2)
    }

    companion object {
        const val PARSER_VERSION = 2

        private const val MAX_GLOBAL_COSMETIC_SELECTORS = 180
        private const val MAX_COSMETIC_PER_DOMAIN = 40
        private const val MAX_COSMETIC_DOMAINS = 2000

        private fun matchesDomainSuffix(host: String, domain: String): Boolean {
            if (host.isEmpty() || domain.isEmpty()) return false
            return host == domain || host.endsWith(".$domain")
        }

        private fun matchesDomainSet(host: String, domainSet: Set<String>): Boolean {
            if (host.isEmpty() || domainSet.isEmpty()) return false
            var current = host
            while (true) {
                if (domainSet.contains(current)) return true
                val dotIndex = current.indexOf('.')
                if (dotIndex < 0) return false
                current = current.substring(dotIndex + 1)
            }
        }

        private val OVERBROAD_EXCEPTION_LITERALS = setOf(
            "http:", "https:", "http://", "https://", "data:text"
        )

        private val NETWORK_TYPE_TOKENS = setOf(
            "script", "image", "stylesheet", "xmlhttprequest", "xhr",
            "subdocument", "frame", "media", "font", "object",
            "ping", "websocket", "other"
        )

        private val ESSENTIAL_MEDIA_DOMAINS = listOf(
            "youtube.com",
            "youtu.be",
            "googlevideo.com",
            "ytimg.com",
            "ggpht.com",
            "youtube-nocookie.com",
            "googleapis.com",
            "gstatic.com",
            "cloudflare.com",
            "workers.dev",
            "jsdelivr.net",
            "cdnjs.cloudflare.com",
            "jwpsrv.com",
            "jwpcdn.com",
            "vimeocdn.com",
            "tmdb.org",
            "image.tmdb.org",
            "bilivideo.com",
            "bilivideo.cn",
            "hdslb.com",
            "douyinvod.com",
            "bytecdn.cn",
            "bytedance.com",
            "xhscdn.com",
            "weibocdn.com",
            "alicdn.com",
            "aliyuncs.com",
            "myqcloud.com",
            "gtimg.com",
            "unpkg.com",
            "bootcdn.net",
            "baomitu.com"
        )

        val DEFAULT_COSMETIC_SELECTORS = listOf(
            ".ad-banner",
            ".adsbox",
            "[id^=\"div-gpt-ad\"]",
            ".sponsored-content",
            ".ad-container",
            ".ad-slot",
            ".ad-wrapper",
            "[class*=\"ad-box\"]",
            "[id*=\"google_ads\"]",
            ".advertisement",
            "ytm-promoted-sparkles-web-renderer",
            "ytm-companion-ad-renderer",
            ".ytp-ad-overlay-container"
        )

        val DEFAULT_FILTER_RULES = listOf(
            // Ad Network & Tracker Domain Anchors
            "||doubleclick.net^",
            "||googlesyndication.com^",
            "||googleadservices.com^",
            "||adnxs.com^",
            "||taboola.com^",
            "||outbrain.com^",
            "||criteo.com^",
            "||scorecardresearch.com^",
            "||amazon-adsystem.com^",
            "||moatads.com^",
            "||openx.net^",
            "||pubmatic.com^",
            "||rubiconproject.com^",
            "||smartadserver.com^",
            "||bidswitch.net^",
            "||adroll.com^",
            "||quantserve.com^",
            "||chartbeat.com^",
            "||hotjar.com^",
            "||casalemedia.com^",
            "||serving-sys.com^",
            "||advertising.com^",
            "||popads.net^",
            "||popcash.net^",
            "||propellerads.com^",
            "||zedo.com^",
            "||2mdn.net^",
            "||innovid.com^",
            "||flashtalking.com^",
            "||teads.tv^",
            "||spotxchange.com^",
            "||springserve.com^",
            "||exoclick.com^",
            "||realsrv.com^",
            "||juicyads.com^",
            "||tsyndicate.com^",
            "||magsrv.com^",
            "||exosrv.com^",
            "||aucdn.net^",
            "||pemsrv.com^",
            "||trafficjunky.net^",
            "||adtng.com^",
            "||adsco.re^",
            "||hilltopads.net^",
            "||clickadu.com^",
            "||adsterra.com^",
            "||galaksion.com^",
            "||bidgear.com^",
            "||vidoomy.com^",
            "||viads.com^",
            // Substring & Path Trackers
            "facebook.net/en_US/fbevents.js",
            "analytics.",
            "/ads/",
            "/adserver",
            "/pagead/",
            "/popunder",
            "/advertisement",
            "/vast.php",
            "/vast?",
            // Standard Exception Rule
            "@@||allowed-exception.example.com^",
            // Cosmetic Selectors
            "##.ad-banner",
            "##.adsbox",
            "##[id^=\"div-gpt-ad\"]",
            "##.sponsored-content",
            "##.ad-container",
            "##.ad-slot",
            "##.ad-wrapper",
            "##[class*=\"ad-box\"]",
            "##[id*=\"google_ads\"]",
            "##.advertisement"
        )
    }
}
