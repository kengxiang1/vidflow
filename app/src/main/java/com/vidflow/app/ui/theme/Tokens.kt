package com.vidflow.app.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

// =====================================================================
// Spacing — 4dp grid. DESIGN_SYSTEM.md §3.
// =====================================================================
object Spacing {
    val s2: Dp = 2.dp
    val s4: Dp = 4.dp
    val s8: Dp = 8.dp
    val s12: Dp = 12.dp
    val s16: Dp = 16.dp
    val s20: Dp = 20.dp
    val s24: Dp = 24.dp
    val s32: Dp = 32.dp
    val s48: Dp = 48.dp

    /** Standard horizontal screen margin. */
    val screen: Dp = s16
    /** Horizontal padding inside bottom sheets. */
    val sheet: Dp = s20
    /** Gap between stacked cards. */
    val cardGap: Dp = s24
    /** Gap between settings groups / sections. */
    val sectionGap: Dp = s32
}

// =====================================================================
// Sizes. DESIGN_SYSTEM.md §3, §6.
// =====================================================================
object Sizes {
    val touchTarget: Dp = 48.dp
    val icon: Dp = 24.dp
    val iconSmall: Dp = 20.dp
    val button: Dp = 48.dp
    val field: Dp = 48.dp
    val fieldHero: Dp = 52.dp
    val chip: Dp = 36.dp
    val fab: Dp = 56.dp
    val iconTile: Dp = 32.dp
    val rowMin: Dp = 56.dp
    val rowMinTwoLine: Dp = 72.dp
    val navBar: Dp = 64.dp
    val navIndicatorWidth: Dp = 48.dp
    val navIndicatorHeight: Dp = 32.dp
    val dragHandleWidth: Dp = 36.dp
    val dragHandleHeight: Dp = 4.dp
    val progressBar: Dp = 3.dp
    val seekThumb: Dp = 12.dp
    val seekThumbActive: Dp = 18.dp
    val blurRadius: Dp = 24.dp
    val floatingShadow: Dp = 6.dp
}

// =====================================================================
// Shape scale. DESIGN_SYSTEM.md §4.
// =====================================================================
object Radii {
    val extraSmall: Dp = 4.dp
    val small: Dp = 8.dp
    val medium: Dp = 12.dp
    val large: Dp = 16.dp
    val extraLarge: Dp = 28.dp
}

object AppShapes {
    val extraSmall = RoundedCornerShape(Radii.extraSmall)
    val small = RoundedCornerShape(Radii.small)
    val medium = RoundedCornerShape(Radii.medium)
    val large = RoundedCornerShape(Radii.large)
    val extraLarge = RoundedCornerShape(Radii.extraLarge)
    val full = CircleShape

    val button = medium
    val card = large
    val thumbnailInCard = RoundedCornerShape(topStart = Radii.large, topEnd = Radii.large)
    val sheet = RoundedCornerShape(topStart = Radii.extraLarge, topEnd = Radii.extraLarge)
    val dialog = extraLarge
}

// =====================================================================
// Motion. DESIGN_SYSTEM.md §7.
// =====================================================================
object Durations {
    const val short1 = 50
    const val short2 = 100
    const val short3 = 150
    const val short4 = 200
    const val medium1 = 250
    const val medium2 = 300
    const val medium4 = 400
    const val long2 = 500
    const val thumbnailCrossfade = 200
    const val playerAutoHideMs = 3000L
}

object Easings {
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val emphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
}

object Springs {
    /** Press scale, toggles, thumb grow. */
    fun <T> snappy(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
    /** Sheets settling, expand/collapse, layout changes. */
    fun <T> smooth(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)
    /** Selected indicators, FAB appear — slight overshoot. */
    fun <T> gentle(reduceMotion: Boolean = false): SpringSpec<T> =
        spring(dampingRatio = if (reduceMotion) 1f else 0.8f, stiffness = Spring.StiffnessMediumLow)
    /** Route transitions, shared elements. */
    fun <T> slow(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessLow)
}

object PressScale {
    const val button = 0.97f
    const val card = 0.98f
    const val overlayAlpha = 0.08f
}

/** True when the user disabled animations (Developer options / Accessibility "Remove animations"). */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

// =====================================================================
// Extended colors not covered by Material's ColorScheme. §1.2 / §1.4.
// =====================================================================
@Immutable
data class VidFlowColors(
    val textTertiary: Color,
    val success: Color,
    val warning: Color,
    /** Translucent chrome fill used with blur on API 31+. */
    val chromeTranslucent: Color,
    /** Selected-but-quiet fill: accent @ 12% (monochrome: onSurface @ 10%). */
    val selectedContainer: Color,
    val pressedOverlay: Color,
    val videoOnScrim: Color = VideoOnScrim,
    val videoOnScrimSecondary: Color = VideoOnScrim.copy(alpha = 0.7f),
    val videoBadge: Color = VideoBadgeBackground,
    val videoTrack: Color = VideoOnScrim.copy(alpha = 0.3f),
    val videoBuffered: Color = VideoOnScrim.copy(alpha = 0.5f),
    val videoControlBackdrop: Color = Color.Black.copy(alpha = 0.35f),
    val isDark: Boolean
) {
    val videoScrimTop: Brush
        get() = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))
    val videoScrimBottom: Brush
        get() = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))
}

@Immutable
data class VidFlowType(
    val caption: TextStyle = TypeCaption,
    /** Compact badges (grid/list duration, counters). */
    val captionSmall: TextStyle = TypeCaption.copy(fontSize = 11.sp, lineHeight = 13.sp),
    /** Player timecode (current / total). */
    val timecode: TextStyle = TypeCaption.copy(fontSize = 14.sp, lineHeight = 18.sp)
)

val LocalVidFlowColors = staticCompositionLocalOf<VidFlowColors> {
    error("VidFlowColors not provided — wrap content in VidFlowTheme")
}
val LocalVidFlowType = staticCompositionLocalOf { VidFlowType() }
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Accessor for VidFlow-specific tokens: `VidFlowTheme.colors.success`. */
object VidFlowTheme {
    val colors: VidFlowColors
        @Composable @ReadOnlyComposable get() = LocalVidFlowColors.current
    val type: VidFlowType
        @Composable @ReadOnlyComposable get() = LocalVidFlowType.current
    val reduceMotion: Boolean
        @Composable @ReadOnlyComposable get() = LocalReduceMotion.current
}
