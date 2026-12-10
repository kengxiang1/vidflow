package com.vidflow.app.ui.settings

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vidflow.app.data.network.SecureDnsManager
import com.vidflow.app.data.preferences.AccentColorPreference
import com.vidflow.app.data.preferences.BrowsingDataCleaner
import com.vidflow.app.data.preferences.DecoderPreference
import com.vidflow.app.data.preferences.HoldSpeedPreference
import com.vidflow.app.data.preferences.PlayerOrientationPreference
import com.vidflow.app.data.preferences.SkipDurationPreference
import com.vidflow.app.data.preferences.ThemePreference
import com.vidflow.app.data.preferences.UserPreferences
import com.vidflow.app.data.preferences.UserPreferencesRepository
import com.vidflow.app.data.repository.DownloadRepository
import com.vidflow.app.ui.browser.AdBlockEngine
import com.vidflow.app.ui.browser.ShieldStateHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * ViewModel managing user preferences and application configuration.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    val adBlockEngine: AdBlockEngine,
    private val shieldStateHolder: ShieldStateHolder,
    private val secureDnsManager: SecureDnsManager,
    private val downloadRepository: DownloadRepository,
    private val browsingDataCleaner: BrowsingDataCleaner,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val uiState: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = preferencesRepository.getCachedInitialPreferences()
        )

    val filterRulesCount: StateFlow<Int> = adBlockEngine.filterRulesCount

    private val _isUpdatingFilters = MutableStateFlow(false)
    val isUpdatingFilters: StateFlow<Boolean> = _isUpdatingFilters.asStateFlow()

    fun updateFilterLists() {
        if (_isUpdatingFilters.value) return
        viewModelScope.launch {
            _isUpdatingFilters.value = true
            adBlockEngine.updateFilterLists()
            _isUpdatingFilters.value = false
        }
    }

    fun clearBrowsingAndAppData() {
        adBlockEngine.resetBlockedCounts()
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        runCatching {
            WebStorage.getInstance().deleteAllData()
        }
        runCatching {
            context.getSharedPreferences("vidflow_browser_tabs_store", Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    File(context.cacheDir, "tab_previews").listFiles()?.forEach { it.delete() }
                }
                try {
                    downloadRepository.clearStoredCookies()
                } catch (_: Exception) {
                }
            }
            shieldStateHolder.updateDisabledDomains(emptySet())
            preferencesRepository.clearBrowsingPreferences()
            browsingDataCleaner.notifyCleared()
        }
    }

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch {
            preferencesRepository.setTheme(theme)
        }
    }

    fun setAccentColor(accentColor: AccentColorPreference) {
        viewModelScope.launch {
            preferencesRepository.setAccentColor(accentColor)
        }
    }

    fun setDecoder(decoder: DecoderPreference) {
        viewModelScope.launch {
            preferencesRepository.setDecoder(decoder)
        }
    }

    fun setHoldSpeed(holdSpeed: HoldSpeedPreference) {
        viewModelScope.launch {
            preferencesRepository.setHoldSpeed(holdSpeed)
        }
    }

    fun setSkipDuration(skipDuration: SkipDurationPreference) {
        viewModelScope.launch {
            preferencesRepository.setSkipDuration(skipDuration)
        }
    }

    fun setPlayerOrientation(orientation: PlayerOrientationPreference) {
        viewModelScope.launch {
            preferencesRepository.setPlayerOrientation(orientation)
        }
    }

    fun setConcurrentDownloads(limit: Int) {
        viewModelScope.launch {
            preferencesRepository.setConcurrentDownloads(limit)
        }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setWifiOnlyDownloads(enabled)
        }
    }

    fun setAdBlocking(enabled: Boolean) {
        shieldStateHolder.updateAdBlocking(enabled)
        viewModelScope.launch {
            preferencesRepository.setAdBlockingEnabled(enabled)
        }
    }

    fun setPopupBlocking(enabled: Boolean) {
        shieldStateHolder.updatePopupBlocking(enabled)
        viewModelScope.launch {
            preferencesRepository.setPopupBlockingEnabled(enabled)
        }
    }

    fun setSecureDns(enabled: Boolean) {
        secureDnsManager.applyEnabledState(enabled)
        viewModelScope.launch {
            preferencesRepository.setSecureDnsEnabled(enabled)
        }
    }

    fun removeDisabledShieldDomain(domain: String) {
        viewModelScope.launch {
            val updated = preferencesRepository.removeDisabledShieldDomain(domain)
            shieldStateHolder.updateDisabledDomains(updated)
        }
    }

    fun clearDisabledShieldDomains() {
        shieldStateHolder.updateDisabledDomains(emptySet())
        viewModelScope.launch {
            preferencesRepository.clearDisabledShieldDomains()
        }
    }

    fun setLegalNoticeAccepted(accepted: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLegalNoticeAccepted(accepted)
        }
    }
}
