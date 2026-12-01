package com.vidflow.app.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import com.vidflow.app.ui.components.VidFlowIcons

/**
 * Navigation destination contract for top-level tabs and screens in VidFlow.
 */
sealed class Screen(
    val route: String,
    val title: String,
    val unselectedIcon: ImageVector,
    val selectedIcon: ImageVector
) {
    object Downloads : Screen(
        route = "downloads",
        title = "Downloads",
        unselectedIcon = VidFlowIcons.Download,
        selectedIcon = VidFlowIcons.DownloadFilled
    )

    object Browser : Screen(
        route = "browser",
        title = "Browser",
        unselectedIcon = VidFlowIcons.Browser,
        selectedIcon = VidFlowIcons.BrowserFilled
    )

    object Settings : Screen(
        route = "settings",
        title = "Settings",
        unselectedIcon = VidFlowIcons.Settings,
        selectedIcon = VidFlowIcons.SettingsFilled
    )

    object Player : Screen(
        route = "player/{downloadId}",
        title = "Player",
        unselectedIcon = VidFlowIcons.Download,
        selectedIcon = VidFlowIcons.DownloadFilled
    ) {
        fun createRoute(downloadId: Long): String = "player/$downloadId"
    }

    companion object {
        val bottomNavTabs = listOf(Browser, Downloads, Settings)

        fun fromRoute(route: String?): Screen {
            return when {
                route?.startsWith("player") == true -> Player
                route?.substringBefore('?') == Downloads.route -> Downloads
                route?.substringBefore('?') == Settings.route -> Settings
                else -> Browser
            }
        }
    }
}
