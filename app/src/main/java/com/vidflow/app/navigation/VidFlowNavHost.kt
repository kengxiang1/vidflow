package com.vidflow.app.navigation

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import com.vidflow.app.ui.theme.VidFlowTheme
import com.vidflow.app.ui.theme.Easings
import com.vidflow.app.ui.theme.Durations
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vidflow.app.data.preferences.PlayerOrientationPreference
import com.vidflow.app.ui.browser.BrowserScreen
import com.vidflow.app.ui.browser.BrowserViewModel
import com.vidflow.app.ui.components.VidFlowBottomBar
import com.vidflow.app.ui.downloads.DownloadsScreen
import com.vidflow.app.ui.downloads.DownloadsViewModel
import com.vidflow.app.ui.legal.LegalNoticeScreen
import com.vidflow.app.ui.player.PlayerLaunchCache
import com.vidflow.app.ui.player.PlayerScreen
import com.vidflow.app.ui.settings.SettingsScreen
import com.vidflow.app.ui.settings.SettingsViewModel

/**
 * Root navigation host managing the bottom navigation destinations and legal compliance gate.
 */
@Composable
fun VidFlowNavHost(
    modifier: Modifier = Modifier,
    sharedUrl: String? = null,
    onUrlConsumed: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
    browserViewModel: BrowserViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val settingsState by settingsViewModel.uiState.collectAsState()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val isPlayerRoute = currentRoute?.startsWith("player") == true

    // Handle shared incoming URL from system share sheet
    LaunchedEffect(sharedUrl, settingsState.isLegalNoticeAccepted, currentRoute) {
        if (settingsState.isLegalNoticeAccepted && !sharedUrl.isNullOrBlank() && currentRoute != null) {
            navController.navigate(Screen.Downloads.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
            }
            downloadsViewModel.addDownload(sharedUrl)
            onUrlConsumed()
        }
    }

    if (!settingsState.isLegalNoticeAccepted) {
        LegalNoticeScreen(
            onAccept = {
                settingsViewModel.setLegalNoticeAccepted(true)
            }
        )
    } else {
        Scaffold(
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (!isPlayerRoute) {
                    VidFlowBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = { screen ->
                            if (currentRoute != screen.route) {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    )
                }
            },
            modifier = modifier.fillMaxSize()
        ) { paddingValues ->
            Box(
                modifier = if (isPlayerRoute) Modifier.fillMaxSize() else Modifier.padding(paddingValues)
            ) {
                // Tab switch: quick crossfade (DESIGN_SYSTEM §7.4); shorter when animations are reduced
                val tabFadeMs = if (VidFlowTheme.reduceMotion) Durations.short3 else Durations.short4
                NavHost(
                    navController = navController,
                    startDestination = Screen.Browser.route,
                    enterTransition = { fadeIn(animationSpec = tween(tabFadeMs, easing = Easings.standard)) },
                    exitTransition = { fadeOut(animationSpec = tween(tabFadeMs, easing = Easings.standard)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(tabFadeMs, easing = Easings.standard)) },
                    popExitTransition = { fadeOut(animationSpec = tween(tabFadeMs, easing = Easings.standard)) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(Screen.Downloads.route) {
                        DownloadsScreen(
                            viewModel = downloadsViewModel,
                            onPlayVideo = { download ->
                                PlayerLaunchCache.preloadedDownload = download
                                // Pre-resolve video dimensions from cache or thumbnail header (<0.2ms)
                                // so orientation switches BEFORE PlayerScreen creates its SurfaceView
                                var dims = PlayerLaunchCache.getCachedDimensions(download.id)
                                if (dims == null && !download.thumbnailPath.isNullOrBlank()) {
                                    runCatching {
                                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                        BitmapFactory.decodeFile(download.thumbnailPath, opts)
                                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                                            PlayerLaunchCache.cacheDimensions(download.id, opts.outWidth, opts.outHeight)
                                            dims = opts.outWidth to opts.outHeight
                                        }
                                    }
                                }
                                when (settingsState.playerOrientation) {
                                    PlayerOrientationPreference.LANDSCAPE -> {
                                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    }
                                    PlayerOrientationPreference.PORTRAIT -> {
                                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                    }
                                    PlayerOrientationPreference.AUTO_MEDIA -> {
                                        dims?.let { (w, h) ->
                                            activity?.requestedOrientation = if (w >= h) {
                                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                            } else {
                                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                            }
                                        }
                                    }
                                    PlayerOrientationPreference.SYSTEM -> {}
                                }
                                navController.navigate(Screen.Player.createRoute(download.id))
                            }
                        )
                    }

                    composable(Screen.Browser.route) {
                        BrowserScreen(
                            viewModel = browserViewModel,
                            onDownloadVideo = { video ->
                                downloadsViewModel.addDownload(
                                    url = video.url,
                                    fileName = video.fileName,
                                    cookies = video.cookies,
                                    referer = video.referer,
                                    userAgent = video.userAgent
                                )
                            },
                            onNavigateToSettings = {
                                navController.navigate(Screen.Settings.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }

                    composable(Screen.Settings.route) {
                        SettingsScreen(viewModel = settingsViewModel)
                    }

                    composable(
                        route = Screen.Player.route,
                        arguments = listOf(
                            navArgument("downloadId") {
                                type = NavType.LongType
                            }
                        ),
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None }
                    ) {
                        PlayerScreen(
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
