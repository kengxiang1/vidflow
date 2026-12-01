package com.vidflow.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.vidflow.app.navigation.VidFlowNavHost
import com.vidflow.app.ui.settings.SettingsViewModel
import com.vidflow.app.ui.theme.VidFlowTheme
import com.vidflow.app.util.UrlUtils
import dagger.hilt.android.AndroidEntryPoint

/**
 * Single-activity entry point for VidFlow.
 * Configures edge-to-edge drawing, observes appearance preferences,
 * requests notification permission on Android 13+, and intercepts incoming URL share intents.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val settingsViewModel: SettingsViewModel by viewModels()
    private val _sharedUrl = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val settingsState by settingsViewModel.uiState.collectAsState()
            val sharedUrl by _sharedUrl.collectAsState()

            LaunchedEffect(settingsState.isLegalNoticeAccepted) {
                if (settingsState.isLegalNoticeAccepted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            VidFlowTheme(
                themePreference = settingsState.theme,
                accentColorPreference = settingsState.accentColor
            ) {
                VidFlowNavHost(
                    sharedUrl = sharedUrl,
                    onUrlConsumed = { _sharedUrl.value = null },
                    settingsViewModel = settingsViewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        when (intent.action) {
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val extractedUrl = UrlUtils.extractUrlFromSharedText(sharedText)
                    if (extractedUrl != null) {
                        _sharedUrl.value = extractedUrl
                    }
                }
            }
            Intent.ACTION_VIEW -> {
                val dataUri = intent.data?.toString()
                if (!dataUri.isNullOrBlank() && UrlUtils.isSafePublicHttpUrl(dataUri)) {
                    _sharedUrl.value = dataUri
                }
            }
        }
    }
}
