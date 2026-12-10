package com.vidflow.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vidflow.app.util.UrlUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

val Context.userDataStore: DataStore<Preferences> by preferencesDataStore(name = "vidflow_preferences")

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK,
    OLED_DARK
}

enum class AccentColorPreference(val label: String) {
    MONOCHROME("Monochrome Black"),
    CHAMPAGNE("Titanium"),
    BLUE("iOS Blue"),
    INDIGO("Indigo"),
    EMERALD("Emerald"),
    ORANGE("Sunset Orange")
}

enum class DecoderPreference(val label: String) {
    AUTO("Auto (HW → HW+ → SW)"),
    HW("Hardware (HW)"),
    HW_PLUS("Hardware Plus (HW+)"),
    SW("Software (SW)")
}

enum class HoldSpeedPreference(val label: String, val speed: Float) {
    SPEED_2X("2x", 2.0f),
    SPEED_4X("4x", 4.0f),
    SPEED_8X("8x", 8.0f)
}

enum class SkipDurationPreference(val seconds: Int, val label: String) {
    SKIP_5(5, "5 seconds"),
    SKIP_10(10, "10 seconds"),
    SKIP_15(15, "15 seconds"),
    SKIP_30(30, "30 seconds")
}

enum class PlayerOrientationPreference(val label: String, val shortLabel: String) {
    AUTO_MEDIA("According to Media", "Auto (Media)"),
    LANDSCAPE("Always Landscape", "Landscape"),
    PORTRAIT("Always Portrait", "Portrait"),
    SYSTEM("System / Sensor", "System")
}

data class UserPreferences(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val accentColor: AccentColorPreference = AccentColorPreference.MONOCHROME,
    val decoder: DecoderPreference = DecoderPreference.AUTO,
    val holdSpeed: HoldSpeedPreference = HoldSpeedPreference.SPEED_2X,
    val skipDuration: SkipDurationPreference = SkipDurationPreference.SKIP_10,
    val playerOrientation: PlayerOrientationPreference = PlayerOrientationPreference.AUTO_MEDIA,
    val concurrentDownloads: Int = 3,
    val wifiOnlyDownloads: Boolean = false,
    val adBlockingEnabled: Boolean = true,
    val popupBlockingEnabled: Boolean = true,
    val secureDnsEnabled: Boolean = false,
    val isLegalNoticeAccepted: Boolean = false,
    val disabledShieldDomains: Set<String> = emptySet()
)

@Singleton
open class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val fastStartupPrefs by lazy {
        runCatching {
            context.getSharedPreferences("vidflow_fast_startup_cache", Context.MODE_PRIVATE)
        }.getOrNull()
    }

    /**
     * Provides an instant synchronous initial [UserPreferences] on app cold start so
     * [VidFlowNavHost] never flashes [LegalNoticeScreen] while waiting for DataStore I/O.
     */
    open fun getCachedInitialPreferences(): UserPreferences {
        val sp = fastStartupPrefs ?: return UserPreferences()
        val legalAccepted = sp.getBoolean("legal_accepted", false)
        val themeName = sp.getString("theme", ThemePreference.SYSTEM.name) ?: ThemePreference.SYSTEM.name
        val theme = runCatching { ThemePreference.valueOf(themeName) }.getOrDefault(ThemePreference.SYSTEM)
        val accentColorName = sp.getString("accent_color_v2", AccentColorPreference.MONOCHROME.name) ?: AccentColorPreference.MONOCHROME.name
        val accentColor = runCatching { AccentColorPreference.valueOf(accentColorName) }.getOrDefault(AccentColorPreference.MONOCHROME)
        val decoderName = sp.getString("decoder", DecoderPreference.AUTO.name) ?: DecoderPreference.AUTO.name
        val decoder = runCatching { DecoderPreference.valueOf(decoderName) }.getOrDefault(DecoderPreference.AUTO)
        val holdSpeedName = sp.getString("hold_speed", HoldSpeedPreference.SPEED_2X.name) ?: HoldSpeedPreference.SPEED_2X.name
        val holdSpeed = runCatching { HoldSpeedPreference.valueOf(holdSpeedName) }.getOrDefault(HoldSpeedPreference.SPEED_2X)
        val skipDurationSec = sp.getInt("skip_duration", SkipDurationPreference.SKIP_10.seconds)
        val skipDuration = SkipDurationPreference.entries.firstOrNull { it.seconds == skipDurationSec }
            ?: SkipDurationPreference.SKIP_10
        val orientationName = sp.getString("player_orientation", PlayerOrientationPreference.AUTO_MEDIA.name) ?: PlayerOrientationPreference.AUTO_MEDIA.name
        val playerOrientation = runCatching { PlayerOrientationPreference.valueOf(orientationName) }.getOrDefault(PlayerOrientationPreference.AUTO_MEDIA)
        val adBlockingEnabled = sp.getBoolean("ad_blocking_enabled", true)
        val popupBlockingEnabled = sp.getBoolean("popup_blocking_enabled", true)
        val secureDnsEnabled = sp.getBoolean("secure_dns_enabled", false)
        val disabledShieldDomains = sp.getStringSet("disabled_shield_domains", emptySet())
            ?.mapNotNull { normalizeShieldDomain(it).takeIf(String::isNotEmpty) }
            ?.toSet()
            ?: emptySet()
        return UserPreferences(
            theme = theme,
            accentColor = accentColor,
            decoder = decoder,
            holdSpeed = holdSpeed,
            skipDuration = skipDuration,
            playerOrientation = playerOrientation,
            adBlockingEnabled = adBlockingEnabled,
            popupBlockingEnabled = popupBlockingEnabled,
            secureDnsEnabled = secureDnsEnabled,
            isLegalNoticeAccepted = legalAccepted,
            disabledShieldDomains = disabledShieldDomains
        )
    }

    private fun normalizeShieldDomain(raw: String): String {
        val extracted = UrlUtils.extractHost(raw)
        return if (extracted.isNotEmpty()) {
            extracted
        } else {
            raw.trim().lowercase(Locale.ROOT).trimEnd('.').removePrefix("www.")
        }
    }

    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val ACCENT_COLOR = stringPreferencesKey("accent_color_preference_v2")
        val DECODER = stringPreferencesKey("decoder_preference")
        val HOLD_SPEED = stringPreferencesKey("hold_speed_preference")
        val SKIP_DURATION = intPreferencesKey("skip_duration_preference")
        val PLAYER_ORIENTATION = stringPreferencesKey("player_orientation_preference")
        val CONCURRENT_DOWNLOADS = intPreferencesKey("concurrent_downloads")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val AD_BLOCKING_ENABLED = booleanPreferencesKey("ad_blocking_enabled")
        val POPUP_BLOCKING_ENABLED = booleanPreferencesKey("popup_blocking_enabled")
        val SECURE_DNS_ENABLED = booleanPreferencesKey("secure_dns_enabled")
        val LEGAL_NOTICE_ACCEPTED = booleanPreferencesKey("legal_notice_accepted")
        val DISABLED_SHIELD_DOMAINS = stringSetPreferencesKey("disabled_shield_domains")
    }

    open val userPreferencesFlow: Flow<UserPreferences>
        get() = context.userDataStore.data
            .catch { exception ->
                if (exception is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw exception
                }
            }
            .map { preferences ->
                val themeName = preferences[Keys.THEME] ?: ThemePreference.SYSTEM.name
                val theme = runCatching { ThemePreference.valueOf(themeName) }.getOrDefault(ThemePreference.SYSTEM)

                val accentColorName = preferences[Keys.ACCENT_COLOR] ?: AccentColorPreference.MONOCHROME.name
                val accentColor = runCatching { AccentColorPreference.valueOf(accentColorName) }.getOrDefault(AccentColorPreference.MONOCHROME)

                val decoderName = preferences[Keys.DECODER] ?: DecoderPreference.AUTO.name
                val decoder = runCatching { DecoderPreference.valueOf(decoderName) }.getOrDefault(DecoderPreference.AUTO)

                val holdSpeedName = preferences[Keys.HOLD_SPEED] ?: HoldSpeedPreference.SPEED_2X.name
                val holdSpeed = runCatching { HoldSpeedPreference.valueOf(holdSpeedName) }.getOrDefault(HoldSpeedPreference.SPEED_2X)

                val skipDurationSec = preferences[Keys.SKIP_DURATION] ?: SkipDurationPreference.SKIP_10.seconds
                val skipDuration = SkipDurationPreference.entries.firstOrNull { it.seconds == skipDurationSec }
                    ?: SkipDurationPreference.SKIP_10

                val orientationName = preferences[Keys.PLAYER_ORIENTATION] ?: PlayerOrientationPreference.AUTO_MEDIA.name
                val playerOrientation = runCatching { PlayerOrientationPreference.valueOf(orientationName) }
                    .getOrDefault(PlayerOrientationPreference.AUTO_MEDIA)

                val concurrentDownloads = preferences[Keys.CONCURRENT_DOWNLOADS] ?: 3
                val wifiOnly = preferences[Keys.WIFI_ONLY_DOWNLOADS] ?: false
                val adBlocking = preferences[Keys.AD_BLOCKING_ENABLED] ?: true
                val popupBlocking = preferences[Keys.POPUP_BLOCKING_ENABLED] ?: true
                val secureDns = preferences[Keys.SECURE_DNS_ENABLED] ?: false
                val legalAccepted = preferences[Keys.LEGAL_NOTICE_ACCEPTED] ?: false
                val disabledShieldDomains = (preferences[Keys.DISABLED_SHIELD_DOMAINS] ?: emptySet())
                    .mapNotNull { normalizeShieldDomain(it).takeIf(String::isNotEmpty) }
                    .toSet()

                // Keep fast startup cache synchronized
                runCatching {
                    fastStartupPrefs?.edit()
                        ?.putBoolean("legal_accepted", legalAccepted)
                        ?.putString("theme", theme.name)
                        ?.putString("accent_color_v2", accentColor.name)
                        ?.putString("decoder", decoder.name)
                        ?.putString("hold_speed", holdSpeed.name)
                        ?.putInt("skip_duration", skipDuration.seconds)
                        ?.putString("player_orientation", playerOrientation.name)
                        ?.putBoolean("ad_blocking_enabled", adBlocking)
                        ?.putBoolean("popup_blocking_enabled", popupBlocking)
                        ?.putBoolean("secure_dns_enabled", secureDns)
                        ?.putStringSet("disabled_shield_domains", HashSet(disabledShieldDomains))
                        ?.apply()
                }

                UserPreferences(
                    theme = theme,
                    accentColor = accentColor,
                    decoder = decoder,
                    holdSpeed = holdSpeed,
                    skipDuration = skipDuration,
                    playerOrientation = playerOrientation,
                    concurrentDownloads = concurrentDownloads.coerceIn(1, 5),
                    wifiOnlyDownloads = wifiOnly,
                    adBlockingEnabled = adBlocking,
                    popupBlockingEnabled = popupBlocking,
                    secureDnsEnabled = secureDns,
                    isLegalNoticeAccepted = legalAccepted,
                    disabledShieldDomains = disabledShieldDomains
                )
            }

    suspend fun setTheme(theme: ThemePreference) {
        runCatching { fastStartupPrefs?.edit()?.putString("theme", theme.name)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.THEME] = theme.name
        }
    }

    suspend fun setAccentColor(accentColor: AccentColorPreference) {
        runCatching { fastStartupPrefs?.edit()?.putString("accent_color_v2", accentColor.name)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.ACCENT_COLOR] = accentColor.name
        }
    }

    suspend fun setDecoder(decoder: DecoderPreference) {
        runCatching { fastStartupPrefs?.edit()?.putString("decoder", decoder.name)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.DECODER] = decoder.name
        }
    }

    suspend fun setHoldSpeed(holdSpeed: HoldSpeedPreference) {
        runCatching { fastStartupPrefs?.edit()?.putString("hold_speed", holdSpeed.name)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.HOLD_SPEED] = holdSpeed.name
        }
    }

    suspend fun setSkipDuration(skipDuration: SkipDurationPreference) {
        runCatching { fastStartupPrefs?.edit()?.putInt("skip_duration", skipDuration.seconds)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.SKIP_DURATION] = skipDuration.seconds
        }
    }

    suspend fun setPlayerOrientation(orientation: PlayerOrientationPreference) {
        runCatching { fastStartupPrefs?.edit()?.putString("player_orientation", orientation.name)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.PLAYER_ORIENTATION] = orientation.name
        }
    }

    suspend fun setConcurrentDownloads(limit: Int) {
        context.userDataStore.edit { preferences ->
            preferences[Keys.CONCURRENT_DOWNLOADS] = limit.coerceIn(1, 5)
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[Keys.WIFI_ONLY_DOWNLOADS] = enabled
        }
    }

    suspend fun setAdBlockingEnabled(enabled: Boolean) {
        runCatching { fastStartupPrefs?.edit()?.putBoolean("ad_blocking_enabled", enabled)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.AD_BLOCKING_ENABLED] = enabled
        }
    }

    suspend fun setPopupBlockingEnabled(enabled: Boolean) {
        runCatching { fastStartupPrefs?.edit()?.putBoolean("popup_blocking_enabled", enabled)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.POPUP_BLOCKING_ENABLED] = enabled
        }
    }

    suspend fun setSecureDnsEnabled(enabled: Boolean) {
        runCatching { fastStartupPrefs?.edit()?.putBoolean("secure_dns_enabled", enabled)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.SECURE_DNS_ENABLED] = enabled
        }
    }

    suspend fun setLegalNoticeAccepted(accepted: Boolean) {
        runCatching { fastStartupPrefs?.edit()?.putBoolean("legal_accepted", accepted)?.apply() }
        context.userDataStore.edit { preferences ->
            preferences[Keys.LEGAL_NOTICE_ACCEPTED] = accepted
        }
    }

    suspend fun toggleSiteShield(domain: String): Set<String> {
        val normalized = normalizeShieldDomain(domain)
        if (normalized.isEmpty()) return emptySet()
        var updatedSet = emptySet<String>()
        context.userDataStore.edit { preferences ->
            val current = (preferences[Keys.DISABLED_SHIELD_DOMAINS] ?: emptySet())
                .mapNotNull { normalizeShieldDomain(it).takeIf(String::isNotEmpty) }
                .toSet()
            updatedSet = if (current.any { UrlUtils.isSameSiteOrSubdomain(it, normalized) }) {
                current.filterNot { UrlUtils.isSameSiteOrSubdomain(it, normalized) }.toSet()
            } else {
                current + normalized
            }
            preferences[Keys.DISABLED_SHIELD_DOMAINS] = updatedSet
        }
        runCatching {
            fastStartupPrefs?.edit()?.putStringSet("disabled_shield_domains", HashSet(updatedSet))?.apply()
        }
        return updatedSet
    }

    suspend fun removeDisabledShieldDomain(domain: String): Set<String> {
        val normalized = normalizeShieldDomain(domain)
        var updatedSet = emptySet<String>()
        context.userDataStore.edit { preferences ->
            val current = (preferences[Keys.DISABLED_SHIELD_DOMAINS] ?: emptySet())
                .mapNotNull { normalizeShieldDomain(it).takeIf(String::isNotEmpty) }
                .toSet()
            updatedSet = if (normalized.isEmpty()) {
                current
            } else {
                current.filterNot { UrlUtils.isSameSiteOrSubdomain(it, normalized) }.toSet()
            }
            preferences[Keys.DISABLED_SHIELD_DOMAINS] = updatedSet
        }
        runCatching {
            fastStartupPrefs?.edit()?.putStringSet("disabled_shield_domains", HashSet(updatedSet))?.apply()
        }
        return updatedSet
    }

    suspend fun clearDisabledShieldDomains() {
        runCatching {
            fastStartupPrefs?.edit()?.putStringSet("disabled_shield_domains", HashSet())?.apply()
        }
        context.userDataStore.edit { preferences ->
            preferences.remove(Keys.DISABLED_SHIELD_DOMAINS)
        }
    }

    suspend fun clearBrowsingPreferences() {
        clearDisabledShieldDomains()
    }
}
