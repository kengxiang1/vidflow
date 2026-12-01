package com.vidflow.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.vidflow.app.ui.theme.PressScale
import com.vidflow.app.ui.theme.Springs
import com.vidflow.app.ui.theme.VidFlowTheme

/**
 * Apple-style press feedback — DESIGN_SYSTEM.md §7.4 "Any tap".
 *
 * Scales the element down slightly while a finger is on it and springs back on release.
 * Observes pointer events on the Initial pass without consuming them, so existing
 * click / long-click / scroll handling is completely unaffected.
 * Disabled when the user has turned animations off (§7.5).
 */
fun Modifier.pressScale(scale: Float = PressScale.card): Modifier = composed {
    if (VidFlowTheme.reduceMotion) return@composed this
    var pressed by remember { mutableStateOf(false) }
    val animated by animateFloatAsState(
        targetValue = if (pressed) scale else 1f,
        animationSpec = Springs.snappy(),
        label = "pressScale"
    )
    this
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                pressed = true
                try {
                    // Final pass: if a scroll consumes the drag, this returns early and we release.
                    waitForUpOrCancellation(pass = PointerEventPass.Final)
                } finally {
                    pressed = false
                }
            }
        }
        .graphicsLayer {
            scaleX = animated
            scaleY = animated
        }
}
