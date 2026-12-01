package com.vidflow.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.vidflow.app.navigation.Screen
import com.vidflow.app.ui.theme.AppShapes
import com.vidflow.app.ui.theme.Durations
import com.vidflow.app.ui.theme.Easings
import com.vidflow.app.ui.theme.PressScale
import com.vidflow.app.ui.theme.Sizes
import com.vidflow.app.ui.theme.Spacing
import com.vidflow.app.ui.theme.Springs
import com.vidflow.app.ui.theme.VidFlowTheme
import kotlin.math.roundToInt

/**
 * Bottom navigation bar — DESIGN_SYSTEM.md §6.8.
 *
 * Icon-only (by design decision), on the shared `surfaceContainerHigh` chrome surface with no
 * top divider. Selected state = accent color + filled icon + indicator pill, so color is never
 * the only cue. Each icon keeps its contentDescription for accessibility.
 */
@Composable
fun VidFlowBottomBar(
    currentRoute: String?,
    onNavigate: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentScreen = Screen.fromRoute(currentRoute)

    val navBarBottomSlot = WindowInsets.navigationBars
        .union(WindowInsets.tappableElement)
        .asPaddingValues()
        .calculateBottomPadding()
    // Keep the existing 10dp minimum: BrowserScreen's keyboard detection mirrors this value.
    val safeBottomPadding = maxOf(navBarBottomSlot, Spacing.s8 + Spacing.s2)

    val tabs = Screen.bottomNavTabs
    val selectedIndex = tabs.indexOfFirst { it.route == currentScreen.route }.coerceAtLeast(0)
    val reduceMotion = VidFlowTheme.reduceMotion
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = Springs.gentle(reduceMotion = false),
        label = "navPillIndex"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(bottom = safeBottomPadding)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(Sizes.navBar)
                .padding(horizontal = Spacing.s8)
        ) {
            val slotWidth = maxWidth / tabs.size.coerceAtLeast(1)
            if (!reduceMotion) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset {
                            val slotWidthPx = slotWidth.toPx()
                            val indicatorWidthPx = Sizes.navIndicatorWidth.toPx()
                            val offsetX = animatedIndex * slotWidthPx + (slotWidthPx - indicatorWidthPx) / 2f
                            IntOffset(offsetX.roundToInt(), 0)
                        }
                        .size(width = Sizes.navIndicatorWidth, height = Sizes.navIndicatorHeight)
                        .clip(AppShapes.full)
                        .background(VidFlowTheme.colors.selectedContainer)
                )
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEach { screen ->
                    BottomBarItem(
                        screen = screen,
                        isSelected = currentScreen.route == screen.route,
                        showStaticIndicator = reduceMotion,
                        onClick = { onNavigate(screen) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    screen: Screen,
    isSelected: Boolean,
    showStaticIndicator: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val reduceMotion = VidFlowTheme.reduceMotion

    val iconColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else VidFlowTheme.colors.textTertiary,
        animationSpec = tween(Durations.short3, easing = Easings.standard),
        label = "navIconColor"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) PressScale.button else 1f,
        animationSpec = Springs.snappy(),
        label = "navPressScale"
    )

    Box(
        modifier = modifier
            .height(Sizes.navBar)
            .semantics { selected = isSelected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = Sizes.navIndicatorWidth, height = Sizes.navIndicatorHeight)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
        ) {
            if (showStaticIndicator) {
                val indicatorAlpha by animateFloatAsState(
                    targetValue = if (isSelected) 1f else 0f,
                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                    label = "navIndicatorAlpha"
                )
                // Indicator pill (accent @ 12%, monochrome: onSurface @ 10%)
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = indicatorAlpha }
                        .clip(AppShapes.full)
                        .background(VidFlowTheme.colors.selectedContainer)
                )
            }
            Crossfade(
                targetState = isSelected,
                animationSpec = tween(Durations.short3, easing = Easings.standard),
                label = "navIconSwap"
            ) { selected ->
                Icon(
                    imageVector = if (selected) screen.selectedIcon else screen.unselectedIcon,
                    contentDescription = screen.title,
                    tint = iconColor,
                    modifier = Modifier.size(Sizes.icon)
                )
            }
        }
    }
}
