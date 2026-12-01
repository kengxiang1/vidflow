package com.vidflow.app.ui.browser

import com.vidflow.app.data.preferences.UserPreferencesRepository
import com.vidflow.app.util.UrlUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Immutable thread-safe snapshot of global ad/pop-up blocking and per-site shield exceptions.
 */
data class ShieldConfigSnapshot(
    val adBlockingEnabled: Boolean = true,
    val popupBlockingEnabled: Boolean = true,
    val disabledShieldDomains: Set<String> = emptySet()
) {
    fun isShieldEnabledForUrl(url: String): Boolean {
        val host = UrlUtils.extractHost(url)
        if (host.isEmpty()) return true
        return disabledShieldDomains.none { disabledHost ->
            UrlUtils.isSameSiteOrSubdomain(disabledHost, host)
        }
    }

    fun isEffectiveAdBlockEnabled(url: String): Boolean =
        adBlockingEnabled && isShieldEnabledForUrl(url)

    fun isEffectivePopupBlockEnabled(url: String): Boolean =
        popupBlockingEnabled && isShieldEnabledForUrl(url)
}

/**
 * Eager singleton holder providing synchronous, lock-free reads for WebViewClient and
 * ServiceWorkerClient IO threads alongside reactive StateFlow updates for Compose UI.
 */
@Singleton
class ShieldStateHolder @Inject constructor(
    preferencesRepository: UserPreferencesRepository
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val initialSnapshot: ShieldConfigSnapshot = preferencesRepository
        .getCachedInitialPreferences()
        .let { prefs ->
            ShieldConfigSnapshot(
                adBlockingEnabled = prefs.adBlockingEnabled,
                popupBlockingEnabled = prefs.popupBlockingEnabled,
                disabledShieldDomains = prefs.disabledShieldDomains
            )
        }

    @Volatile
    var snapshot: ShieldConfigSnapshot = initialSnapshot
        private set

    @Volatile
    var activePageUrl: String = ""

    private val _state = MutableStateFlow(initialSnapshot)
    val state: StateFlow<ShieldConfigSnapshot> = _state.asStateFlow()

    init {
        scope.launch {
            preferencesRepository.userPreferencesFlow.collect { prefs ->
                val updated = ShieldConfigSnapshot(
                    adBlockingEnabled = prefs.adBlockingEnabled,
                    popupBlockingEnabled = prefs.popupBlockingEnabled,
                    disabledShieldDomains = prefs.disabledShieldDomains
                )
                snapshot = updated
                _state.value = updated
            }
        }
    }

    fun updateAdBlocking(enabled: Boolean) {
        _state.update { current ->
            current.copy(adBlockingEnabled = enabled).also { snapshot = it }
        }
    }

    fun updatePopupBlocking(enabled: Boolean) {
        _state.update { current ->
            current.copy(popupBlockingEnabled = enabled).also { snapshot = it }
        }
    }

    fun updateDisabledDomains(domains: Set<String>) {
        val copy = domains.toSet()
        _state.update { current ->
            current.copy(disabledShieldDomains = copy).also { snapshot = it }
        }
    }
}
