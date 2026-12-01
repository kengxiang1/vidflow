package com.vidflow.app.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.provider.Settings
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vidflow.app.data.preferences.DecoderPreference
import com.vidflow.app.data.preferences.PlayerOrientationPreference
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.URI
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.tween
import com.vidflow.app.ui.components.pressScale
import com.vidflow.app.ui.theme.AppShapes
import com.vidflow.app.ui.theme.PressScale
import com.vidflow.app.ui.theme.Sizes
import com.vidflow.app.ui.theme.Spacing
import com.vidflow.app.ui.theme.Springs
import com.vidflow.app.ui.theme.Durations
import com.vidflow.app.ui.theme.Easings
import com.vidflow.app.ui.theme.TabularNumbers
import com.vidflow.app.ui.theme.VidFlowTheme
import com.vidflow.app.ui.theme.NeutralDarkContainerHigh
import com.vidflow.app.ui.theme.ErrorDark

private enum class DragType {
    NONE, BRIGHTNESS, VOLUME, SCRUB, FULLSCREEN_SWIPE
}

/**
 * Session-scoped memory for player brightness & volume so that within the same app session,
 * opening another video remembers the user's last player brightness and volume while still
 * restoring normal device brightness & volume whenever the user exits the player.
 */
private object PlayerSessionState {
    var savedBrightnessPercent: Float? = null
    var savedVolumePercent: Float? = null
}

/**
 * Classic YouTube (2020–2023) full-height true elliptical semi-circle shape for Left skip overlay.
 * Uses [arcTo] on an ellipse centered on the left edge `(0, h/2)` with horizontal radius `w` and
 * vertical radius `h/2` (plus a slight vertical overhang) so the curve is always smoothly rounded
 * (never pointy or sharp in horizontal/landscape mode) and gives full horizontal room for text.
 */
private val YouTubeLeftSkipArcShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val extraY = h * 0.06f
    addArc(
        oval = Rect(
            left = -w,
            top = -extraY,
            right = w,
            bottom = h + extraY
        ),
        startAngleDegrees = -90f,
        sweepAngleDegrees = 180f
    )
    lineTo(0f, h)
    lineTo(0f, 0f)
    close()
}

/**
 * Classic YouTube (2020–2023) full-height true elliptical semi-circle shape for Right skip overlay.
 * Uses [arcTo] on an ellipse centered on the right edge `(w, h/2)` with horizontal radius `w` and
 * vertical radius `h/2` (plus a slight vertical overhang) so the curve is always smoothly rounded
 * (never pointy or sharp in horizontal/landscape mode) and gives full horizontal room for text.
 */
private val YouTubeRightSkipArcShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val extraY = h * 0.06f
    addArc(
        oval = Rect(
            left = 0f,
            top = -extraY,
            right = w * 2f,
            bottom = h + extraY
        ),
        startAngleDegrees = 90f,
        sweepAngleDegrees = 180f
    )
    lineTo(w, 0f)
    lineTo(w, h)
    close()
}

/**
 * Screen rendering full-screen YouTube-style video playback with Fullscreen toggle,
 * YouTube 2020–2023 semi-circle double-tap skip overlay, hold-for-2x speed, and streamlined gear menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsState()
    val controller = viewModel.playerController

    val isPlaying by controller.isPlaying.collectAsState()
    val durationSec by controller.durationSec.collectAsState()
    val isBuffering by controller.isBuffering.collectAsState()
    val playbackSpeed by controller.playbackSpeed.collectAsState()
    val isHoldSpeedActive by controller.isHoldSpeedActive.collectAsState()
    val activeHoldSpeed by controller.activeHoldSpeed.collectAsState()
    val isLooping by controller.isLooping.collectAsState()
    val isMuted by controller.isMuted.collectAsState()
    val aspectRatio by controller.aspectRatio.collectAsState()
    val selectedDecoderMode by controller.selectedDecoderMode.collectAsState()
    val videoWidth by controller.videoWidthFlow.collectAsState()
    val videoHeight by controller.videoHeightFlow.collectAsState()

    val effectiveDurationSec = remember(durationSec, uiState.download?.durationMs) {
        if (durationSec > 0.0) {
            durationSec
        } else {
            val dbDur = (uiState.download?.durationMs ?: 0L) / 1000.0
            dbDur.coerceAtLeast(0.0)
        }
    }

    // Screen State
    var areControlsVisible by remember { mutableStateOf(true) }
    var isControlsLocked by remember { mutableStateOf(false) }
    var isUnlockPillVisible by remember { mutableStateOf(false) }

    // Fullscreen & Orientation state synchronized with device orientation and user preference
    val activity = context as? Activity
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    var isFullScreen by remember(isLandscape) { mutableStateOf(isLandscape) }
    var isOrientationLocked by remember { mutableStateOf(false) }
    var hasAppliedInitialOrientation by remember(viewModel.downloadId) { mutableStateOf(false) }

    // Apply initial orientation upon entering player (Netflix-style auto-rotate to landscape for horizontal videos)
    LaunchedEffect(uiState.playerOrientation, videoWidth, videoHeight, isOrientationLocked) {
        if (isOrientationLocked) return@LaunchedEffect
        val act = activity ?: return@LaunchedEffect
        when (uiState.playerOrientation) {
            PlayerOrientationPreference.LANDSCAPE -> {
                if (!hasAppliedInitialOrientation) {
                    hasAppliedInitialOrientation = true
                    isFullScreen = true
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }
            PlayerOrientationPreference.PORTRAIT -> {
                if (!hasAppliedInitialOrientation) {
                    hasAppliedInitialOrientation = true
                    isFullScreen = false
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            }
            PlayerOrientationPreference.SYSTEM -> {
                if (!hasAppliedInitialOrientation) {
                    hasAppliedInitialOrientation = true
                    act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
            PlayerOrientationPreference.AUTO_MEDIA -> {
                if (!hasAppliedInitialOrientation && videoWidth > 0 && videoHeight > 0) {
                    hasAppliedInitialOrientation = true
                    val isHorizontalVideo = videoWidth >= videoHeight
                    isFullScreen = isHorizontalVideo
                    act.requestedOrientation = if (isHorizontalVideo) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                }
            }
        }
    }

    val toggleOrientationLock: () -> Unit = {
        val nextLocked = !isOrientationLocked
        isOrientationLocked = nextLocked
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (nextLocked) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        } else {
            activity?.requestedOrientation = if (isFullScreen) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    val toggleFullScreen: () -> Unit = {
        val nextFull = !isFullScreen
        isFullScreen = nextFull
        hasAppliedInitialOrientation = true
        activity?.requestedOrientation = if (nextFull) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        if (isOrientationLocked) {
            scope.launch {
                delay(350L)
                if (isOrientationLocked) {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
                }
            }
        }
    }

    val handleExitPlayer: () -> Unit = {
        controller.pause()
        viewModel.onPauseOrStop()
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        insetsController?.show(WindowInsetsCompat.Type.systemBars())
        onBack()
    }

    BackHandler(onBack = handleExitPlayer)

    // Dialog & BottomSheet state
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showDecoderDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showOrientationDialog by remember { mutableStateOf(false) }

    // Gesture HUD State
    var isScrubbing by remember { mutableStateOf(false) }
    var isDraggingSeekBar by remember { mutableStateOf(false) }
    var controlsHideResetTick by remember { mutableIntStateOf(0) }
    var scrubTargetSec by remember { mutableDoubleStateOf(0.0) }
    var scrubOffsetSec by remember { mutableDoubleStateOf(0.0) }

    // Audio Manager setup
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    val originalDeviceVolume = remember { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }

    var showVolumeHud by remember { mutableStateOf(false) }
    var isDraggingVolume by remember { mutableStateOf(false) }
    var volumeHudEventId by remember { mutableIntStateOf(0) }
    var volumePercent by remember {
        val initialVol = PlayerSessionState.savedVolumePercent
            ?: (originalDeviceVolume.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
        mutableFloatStateOf(initialVol)
    }

    var showBrightnessHud by remember { mutableStateOf(false) }
    var isDraggingBrightness by remember { mutableStateOf(false) }
    var brightnessHudEventId by remember { mutableIntStateOf(0) }
    var brightnessPercent by remember {
        val sysBrightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.5f).coerceIn(0.01f, 1.0f)
        val initialBright = PlayerSessionState.savedBrightnessPercent ?: sysBrightness
        mutableFloatStateOf(initialBright)
    }

    var unlockPillEventId by remember { mutableIntStateOf(0) }
    var stackedSeekAmount by remember { mutableIntStateOf(0) }
    var isForwardSeekPill by remember { mutableStateOf(true) }
    var showSeekPill by remember { mutableStateOf(false) }

    // Auto-hide controls timer (3.5 seconds like YouTube)
    // Does not hide while dragging the seek bar (or scrubbing/dialogs) and restarts timer after user lets go
    LaunchedEffect(
        areControlsVisible,
        isPlaying,
        isControlsLocked,
        isDraggingSeekBar,
        isScrubbing,
        showSettingsSheet,
        showDecoderDialog,
        showSpeedDialog,
        showOrientationDialog,
        controlsHideResetTick
    ) {
        if (
            areControlsVisible &&
            isPlaying &&
            !isControlsLocked &&
            !isDraggingSeekBar &&
            !isScrubbing &&
            !showSettingsSheet &&
            !showDecoderDialog &&
            !showSpeedDialog &&
            !showOrientationDialog
        ) {
            delay(3500L)
            areControlsVisible = false
        }
    }

    // Dismiss unlock pill after auto-hide timeout
    LaunchedEffect(isUnlockPillVisible, unlockPillEventId) {
        if (isUnlockPillVisible) {
            delay(Durations.playerAutoHideMs)
            isUnlockPillVisible = false
        }
    }

    // Dismiss volume/brightness HUD 1.5s after drag finishes or last adjustment
    LaunchedEffect(showVolumeHud, isDraggingVolume, volumeHudEventId) {
        if (showVolumeHud && !isDraggingVolume) {
            delay(1500L)
            showVolumeHud = false
        }
    }
    LaunchedEffect(showBrightnessHud, isDraggingBrightness, brightnessHudEventId) {
        if (showBrightnessHud && !isDraggingBrightness) {
            delay(1500L)
            showBrightnessHud = false
        }
    }

    // Immersive Fullscreen, session brightness/volume application, and clean revert on exit
    DisposableEffect(Unit) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Apply session-remembered player brightness if set in this session
        PlayerSessionState.savedBrightnessPercent?.let { savedBright ->
            brightnessPercent = savedBright
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = savedBright.coerceIn(0.01f, 1.0f)
                w.attributes = lp
            }
        }

        // Apply session-remembered player volume if set in this session
        PlayerSessionState.savedVolumePercent?.let { savedVol ->
            volumePercent = savedVol
            val targetVolInt = (savedVol * maxVolume).roundToInt().coerceIn(0, maxVolume)
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolInt, 0)
            }
        }

        onDispose {
            // Revert window brightness override to normal system brightness (-1.0f)
            window?.let { w ->
                val lp = w.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                w.attributes = lp
            }
            // Revert device media volume to original pre-player volume
            runCatching {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalDeviceVolume, 0)
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Lifecycle observer for ON_STOP / ON_RESUME so leaving the app also reverts brightness & volume
    DisposableEffect(lifecycleOwner) {
        val window = activity?.window
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    PlayerSessionState.savedBrightnessPercent?.let { savedBright ->
                        brightnessPercent = savedBright
                        window?.let { w ->
                            val lp = w.attributes
                            lp.screenBrightness = savedBright.coerceIn(0.01f, 1.0f)
                            w.attributes = lp
                        }
                    }
                    PlayerSessionState.savedVolumePercent?.let { savedVol ->
                        volumePercent = savedVol
                        val targetVolInt = (savedVol * maxVolume).roundToInt().coerceIn(0, maxVolume)
                        runCatching {
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolInt, 0)
                        }
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    controller.pause()
                    viewModel.onPauseOrStop()
                    // Revert brightness and volume when user backgrounds the app
                    window?.let { w ->
                        val lp = w.attributes
                        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                        w.attributes = lp
                    }
                    runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, originalDeviceVolume, 0)
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.pause()
            viewModel.onPauseOrStop()
        }
    }

    val sourceHost = remember(uiState.download?.referer, uiState.download?.url) {
        val raw = uiState.download?.referer?.takeIf { it.isNotBlank() } ?: uiState.download?.url ?: ""
        runCatching {
            URI(raw).host?.removePrefix("www.")?.takeIf { it.isNotBlank() } ?: ""
        }.getOrDefault("")
    }

    // Pointer Input Gesture Handling (YouTube double-tap to skip, hold-for-2x, VLC-style brightness/volume swipe)
    val gestureModifier = Modifier.pointerInput(
        isControlsLocked,
        uiState.skipDurationSec,
        uiState.defaultHoldSpeed,
        isFullScreen
    ) {
        var lastTapTime = 0L
        var lastTapPosition = Offset.Zero
        var singleTapJob: Job? = null
        var seekDismissJob: Job? = null

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed || isDraggingSeekBar) return@awaitEachGesture
            val downTime = System.currentTimeMillis()
            val startPos = down.position
            val screenWidth = size.width
            val screenHeight = size.height

            if (isControlsLocked) {
                var moved = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.pressed) {
                        val dx = change.position.x - startPos.x
                        val dy = change.position.y - startPos.y
                        if (abs(dx) > 15f || abs(dy) > 15f) moved = true
                    } else {
                        if (!moved && (System.currentTimeMillis() - downTime < 400L)) {
                            isUnlockPillVisible = !isUnlockPillVisible
                            unlockPillEventId++
                        }
                        break
                    }
                }
                return@awaitEachGesture
            }

            var isDragging = false
            var currentDragType = DragType.NONE
            var holdSpeedTriggered = false
            var holdSpeedValue = uiState.defaultHoldSpeed.coerceAtMost(controller.maxSupportedSpeed)
            var scrubBaselineSec = controller.positionSec.value
            var totalVerticalSwipeDy = 0f

            // VLC-style linear drag anchor values captured at drag start
            var dragAnchorY = startPos.y
            var dragAnchorX = startPos.x
            var dragStartBrightness = brightnessPercent
            var dragStartVolume = volumePercent

            val holdTimerJob = scope.launch {
                delay(420L)
                if (!isDragging && isActive) {
                    holdSpeedTriggered = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    controller.startHoldSpeed(holdSpeedValue)
                }
            }

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (isDraggingSeekBar) {
                        holdTimerJob.cancel()
                        break
                    }

                    if (change.pressed) {
                        val currentPos = change.position
                        val dx = currentPos.x - startPos.x
                        val dy = currentPos.y - startPos.y
                        totalVerticalSwipeDy = dy

                        // Touch slop threshold before starting a drag gesture (VLC-style clean activation)
                        if (!isDragging && (abs(dx) > 24f || abs(dy) > 24f)) {
                            isDragging = true
                            holdTimerJob.cancel()
                            dragAnchorY = currentPos.y
                            dragAnchorX = currentPos.x
                            dragStartBrightness = brightnessPercent
                            dragStartVolume = volumePercent

                            if (!holdSpeedTriggered) {
                                if (abs(dy) > abs(dx)) {
                                    when {
                                        startPos.x < screenWidth * 0.30f -> currentDragType = DragType.BRIGHTNESS
                                        startPos.x > screenWidth * 0.70f -> currentDragType = DragType.VOLUME
                                        else -> currentDragType = DragType.FULLSCREEN_SWIPE
                                    }
                                } else {
                                    if (startPos.x in (screenWidth * 0.15f)..(screenWidth * 0.85f)) {
                                        currentDragType = DragType.SCRUB
                                        isScrubbing = true
                                        scrubBaselineSec = controller.positionSec.value
                                    }
                                }
                            }
                        }

                        if (holdSpeedTriggered) {
                            val verticalDist = startPos.y - currentPos.y
                            val maxSpeed = controller.maxSupportedSpeed
                            val baseSpeed = uiState.defaultHoldSpeed.coerceAtMost(maxSpeed)
                            val newSpeed = when {
                                verticalDist > 160f -> maxSpeed
                                verticalDist > 60f -> maxOf(4.0f, baseSpeed).coerceAtMost(maxSpeed)
                                else -> baseSpeed
                            }
                            if (newSpeed != holdSpeedValue) {
                                holdSpeedValue = newSpeed
                                controller.updateHoldSpeed(newSpeed)
                            }
                            change.consume()
                        } else if (isDragging) {
                            // VLC Media Player linear 1:1 vertical sensitivity:
                            // Full 0% -> 100% range corresponds to ~1.25x screen height from the drag anchor point
                            val fullVerticalRangePx = (screenHeight * 1.25f).coerceAtLeast(300f)
                            val verticalDeltaRatio = (dragAnchorY - currentPos.y) / fullVerticalRangePx

                            when (currentDragType) {
                                DragType.BRIGHTNESS -> {
                                    val newBrightness = (dragStartBrightness + verticalDeltaRatio).coerceIn(0.01f, 1.0f)
                                    brightnessPercent = newBrightness
                                    PlayerSessionState.savedBrightnessPercent = newBrightness
                                    activity?.let { act ->
                                        val lp = act.window.attributes
                                        lp.screenBrightness = newBrightness
                                        act.window.attributes = lp
                                    }
                                    isDraggingBrightness = true
                                    showVolumeHud = false
                                    showBrightnessHud = true
                                    brightnessHudEventId++
                                    change.consume()
                                }
                                DragType.VOLUME -> {
                                    val newVol = (dragStartVolume + verticalDeltaRatio).coerceIn(0.0f, 1.0f)
                                    volumePercent = newVol
                                    PlayerSessionState.savedVolumePercent = newVol
                                    val targetVolInt = (newVol * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                    runCatching {
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolInt, 0)
                                    }
                                    isDraggingVolume = true
                                    showBrightnessHud = false
                                    showVolumeHud = true
                                    volumeHudEventId++
                                    change.consume()
                                }
                                DragType.SCRUB -> {
                                    // Fixed-time horizontal scrub: a full screen-width swipe equals 90 seconds (1m 30s)
                                    // so sensitivity stays predictable and gentle regardless of total video length.
                                    val scrubDeltaRatio = (currentPos.x - dragAnchorX) / screenWidth.toFloat().coerceAtLeast(1f)
                                    val deltaSec = scrubDeltaRatio * 90.0
                                    scrubOffsetSec = deltaSec
                                    scrubTargetSec = (scrubBaselineSec + deltaSec).coerceIn(0.0, effectiveDurationSec.coerceAtLeast(0.0))
                                    change.consume()
                                }
                                DragType.FULLSCREEN_SWIPE -> {
                                    change.consume()
                                }
                                DragType.NONE -> {}
                            }
                        }
                    } else {
                        // Pointer Up
                        holdTimerJob.cancel()
                        if (holdSpeedTriggered) {
                            holdSpeedTriggered = false
                            controller.stopHoldSpeed()
                        } else if (isDragging) {
                            when (currentDragType) {
                                DragType.SCRUB -> {
                                    isScrubbing = false
                                    controller.seekTo(scrubTargetSec)
                                }
                                DragType.FULLSCREEN_SWIPE -> {
                                    // YouTube gesture: swipe up in center to enter fullscreen, swipe down to exit fullscreen
                                    if (!isOrientationLocked) {
                                        if (totalVerticalSwipeDy < -90f && !isFullScreen) {
                                            toggleFullScreen()
                                        } else if (totalVerticalSwipeDy > 90f && isFullScreen) {
                                            toggleFullScreen()
                                        }
                                    }
                                }
                                else -> {}
                            }
                        } else {
                            // TAP detected
                            val tapTime = System.currentTimeMillis()
                            val isDoubleTap = (tapTime - lastTapTime < 350L) &&
                                    (abs(startPos.x - lastTapPosition.x) < 160f) &&
                                    (abs(startPos.y - lastTapPosition.y) < 160f)

                            val isLeftZone = startPos.x < screenWidth * 0.42f
                            val isRightZone = startPos.x > screenWidth * 0.58f

                            if (isDoubleTap && (isLeftZone || isRightZone)) {
                                singleTapJob?.cancel()
                                seekDismissJob?.cancel()
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                                if (isLeftZone) {
                                    if (stackedSeekAmount > 0) stackedSeekAmount = 0
                                    stackedSeekAmount -= uiState.skipDurationSec
                                    isForwardSeekPill = false
                                    showSeekPill = true
                                    controller.seekRelative(-uiState.skipDurationSec.toDouble())
                                } else {
                                    if (stackedSeekAmount < 0) stackedSeekAmount = 0
                                    stackedSeekAmount += uiState.skipDurationSec
                                    isForwardSeekPill = true
                                    showSeekPill = true
                                    controller.seekRelative(uiState.skipDurationSec.toDouble())
                                }

                                lastTapTime = tapTime
                                lastTapPosition = startPos

                                seekDismissJob = scope.launch {
                                    delay(850L)
                                    showSeekPill = false
                                    stackedSeekAmount = 0
                                }
                            } else {
                                // First tap or center tap
                                lastTapTime = tapTime
                                lastTapPosition = startPos
                                stackedSeekAmount = 0

                                singleTapJob?.cancel()
                                singleTapJob = scope.launch {
                                    delay(175L)
                                    areControlsVisible = !areControlsVisible
                                }
                            }
                        }
                        break
                    }
                }
            } finally {
                holdTimerJob.cancel()
                if (isDraggingVolume) {
                    isDraggingVolume = false
                    volumeHudEventId++
                }
                if (isDraggingBrightness) {
                    isDraggingBrightness = false
                    brightnessHudEventId++
                }
                if (holdSpeedTriggered) {
                    holdSpeedTriggered = false
                    controller.stopHoldSpeed()
                }
                isScrubbing = false
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(gestureModifier),
        contentAlignment = Alignment.Center
    ) {
        val containerWidthDp = maxWidth
        val containerHeightDp = maxHeight
        val reduceMotion = VidFlowTheme.reduceMotion

        // Compute proper video aspect ratio dimensions & zoom factor for SurfaceView
        val vWidth = videoWidth
        val vHeight = videoHeight
        val videoAspect = if (vWidth > 0 && vHeight > 0) {
            vWidth.toFloat() / vHeight.toFloat()
        } else {
            16f / 9f
        }
        val containerAspect = if (containerHeightDp.value > 0f) {
            containerWidthDp.value / containerHeightDp.value
        } else {
            16f / 9f
        }

        val (surfaceWidthDp, surfaceHeightDp, zoomScale) = remember(
            containerWidthDp,
            containerHeightDp,
            videoAspect,
            containerAspect,
            aspectRatio
        ) {
            when (aspectRatio) {
                AspectRatioMode.FILL -> {
                    Triple(containerWidthDp, containerHeightDp, 1f)
                }
                AspectRatioMode.FIT -> {
                    if (videoAspect > containerAspect) {
                        val fittedHeight = containerWidthDp / videoAspect
                        Triple(containerWidthDp, fittedHeight, 1f)
                    } else {
                        val fittedWidth = containerHeightDp * videoAspect
                        Triple(fittedWidth, containerHeightDp, 1f)
                    }
                }
                AspectRatioMode.ZOOM -> {
                    if (videoAspect > containerAspect) {
                        val fittedHeight = containerWidthDp / videoAspect
                        val scale = (containerHeightDp.value / fittedHeight.value.coerceAtLeast(1f)).coerceAtLeast(1f)
                        Triple(containerWidthDp, fittedHeight, scale)
                    } else {
                        val fittedWidth = containerHeightDp * videoAspect
                        val scale = (containerWidthDp.value / fittedWidth.value.coerceAtLeast(1f)).coerceAtLeast(1f)
                        Triple(fittedWidth, containerHeightDp, scale)
                    }
                }
            }
        }

        // Video Render Surface
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    controller.attachSurfaceView(this)
                }
            },
            update = { surfaceView ->
                controller.attachSurfaceView(surfaceView)
            },
            modifier = Modifier
                .size(width = surfaceWidthDp, height = surfaceHeightDp)
                .graphicsLayer(
                    scaleX = zoomScale,
                    scaleY = zoomScale
                )
        )

        // Accent that stays visible over dark video in both app themes
        val playerAccent = if (VidFlowTheme.colors.isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.inversePrimary


        // Loading Buffering Indicator
        androidx.compose.animation.AnimatedVisibility(
            visible = isBuffering || uiState.isLoading,
            enter = fadeIn(tween(Durations.short3, easing = Easings.standard)),
            exit = fadeOut(tween(Durations.short3, easing = Easings.standard))
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = VidFlowTheme.colors.videoOnScrim,
                    modifier = Modifier.size(Sizes.touchTarget)
                )
            }
        }

        // YouTube 2020–2023 Style Double-Tap Semi-Circle Arc Ripple Overlay (Left / Right)
        AnimatedVisibility(
            visible = showSeekPill,
            enter = fadeIn(tween(Durations.short3, easing = Easings.standard)),
            exit = fadeOut(tween(Durations.medium2, easing = Easings.standard))
        ) {
            val skipOverlayWidthDp = if (isFullScreen) {
                (containerWidthDp * 0.24f).coerceIn(160.dp, 210.dp)
            } else {
                (containerWidthDp * 0.48f).coerceIn(175.dp, 240.dp)
            }
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = if (isForwardSeekPill) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Surface(
                    shape = if (isForwardSeekPill) {
                        YouTubeRightSkipArcShape
                    } else {
                        YouTubeLeftSkipArcShape
                    },
                    color = VidFlowTheme.colors.videoOnScrim.copy(alpha = 0.20f),
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(skipOverlayWidthDp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = if (isForwardSeekPill) 24.dp else 12.dp,
                                end = if (!isForwardSeekPill) 24.dp else 12.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // YouTube double-chevron triangles ("▶▶" or "◀◀")
                        Text(
                            text = if (isForwardSeekPill) "▶▶" else "◀◀",
                            color = VidFlowTheme.colors.videoOnScrim,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp, // glyph size for chevrons
                            letterSpacing = 2.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${abs(stackedSeekAmount)} seconds",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TabularNumbers),
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // YouTube-Style Hold Speed Pill (Top Center, horizontally symmetric across full screen width)
        var lastHoldSpeed by remember { mutableFloatStateOf(activeHoldSpeed) }
        if (isHoldSpeedActive) {
            lastHoldSpeed = activeHoldSpeed
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = isHoldSpeedActive,
            enter = if (reduceMotion) {
                fadeIn(tween(Durations.short3, easing = Easings.standard))
            } else {
                fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                    scaleIn(initialScale = 0.88f, animationSpec = Springs.snappy())
            },
            exit = if (reduceMotion) {
                fadeOut(tween(Durations.short3, easing = Easings.standard))
            } else {
                fadeOut(tween(Durations.short3, easing = Easings.emphasizedAccelerate)) +
                    scaleOut(
                        targetScale = 0.92f,
                        animationSpec = tween(Durations.short3, easing = Easings.emphasizedAccelerate)
                    )
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 24.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Surface(
                    shape = AppShapes.full,
                    color = VidFlowTheme.colors.videoBadge
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "${String.format(Locale.US, "%.0fx", lastHoldSpeed)}",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TabularNumbers)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = null,
                            tint = VidFlowTheme.colors.videoOnScrim,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Volume HUD Pill
        AnimatedVisibility(
            visible = showVolumeHud,
            enter = fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)),
            exit = fadeOut(tween(Durations.short4, easing = Easings.emphasizedAccelerate))
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = AppShapes.large,
                    color = VidFlowTheme.colors.videoBadge,
                    modifier = Modifier.width(180.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (volumePercent <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = VidFlowTheme.colors.videoOnScrim,
                            modifier = Modifier.size(28.dp)
                        )
                        LinearProgressIndicator(
                            progress = { volumePercent },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(Spacing.s4)
                                .clip(AppShapes.full),
                            color = VidFlowTheme.colors.videoOnScrim,
                            trackColor = VidFlowTheme.colors.videoTrack
                        )
                        Text(
                            text = "${(volumePercent * 100).roundToInt()}%",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = VidFlowTheme.type.caption
                        )
                    }
                }
            }
        }

        // Brightness HUD Pill
        AnimatedVisibility(
            visible = showBrightnessHud,
            enter = fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)),
            exit = fadeOut(tween(Durations.short4, easing = Easings.emphasizedAccelerate))
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = AppShapes.large,
                    color = VidFlowTheme.colors.videoBadge,
                    modifier = Modifier.width(180.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Brightness6,
                            contentDescription = null,
                            tint = VidFlowTheme.colors.videoOnScrim,
                            modifier = Modifier.size(28.dp)
                        )
                        LinearProgressIndicator(
                            progress = { brightnessPercent },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(Spacing.s4)
                                .clip(AppShapes.full),
                            color = VidFlowTheme.colors.videoOnScrim,
                            trackColor = VidFlowTheme.colors.videoTrack
                        )
                        Text(
                            text = "${(brightnessPercent * 100).roundToInt()}%",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = VidFlowTheme.type.caption
                        )
                    }
                }
            }
        }

        // Scrubbing Preview HUD Pill
        var lastScrubTargetSec by remember { mutableDoubleStateOf(scrubTargetSec) }
        var lastScrubOffsetSec by remember { mutableDoubleStateOf(scrubOffsetSec) }
        if (isScrubbing) {
            lastScrubTargetSec = scrubTargetSec
            lastScrubOffsetSec = scrubOffsetSec
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = isScrubbing,
            enter = fadeIn(tween(Durations.short3, easing = Easings.standard)),
            exit = fadeOut(tween(Durations.short3, easing = Easings.standard))
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = AppShapes.large,
                    color = VidFlowTheme.colors.videoBadge
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${formatTime(lastScrubTargetSec)} / ${formatTime(effectiveDurationSec)}",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TabularNumbers)
                        )
                        val offsetSign = if (lastScrubOffsetSec >= 0) "+" else ""
                        Text(
                            text = "$offsetSign${formatTime(abs(lastScrubOffsetSec))}",
                            color = VidFlowTheme.colors.videoOnScrimSecondary,
                            style = VidFlowTheme.type.caption
                        )
                    }
                }
            }
        }

        // Unlock Controls Pill (when controls are locked)
        androidx.compose.animation.AnimatedVisibility(
            visible = isControlsLocked && isUnlockPillVisible,
            enter = if (reduceMotion) {
                fadeIn(tween(Durations.short3, easing = Easings.standard))
            } else {
                fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                    slideInVertically(tween(Durations.short4, easing = Easings.emphasizedDecelerate)) { it / 3 }
            },
            exit = if (reduceMotion) {
                fadeOut(tween(Durations.short4, easing = Easings.standard))
            } else {
                fadeOut(tween(Durations.short4, easing = Easings.emphasizedAccelerate)) +
                    slideOutVertically(tween(Durations.short4, easing = Easings.emphasizedAccelerate)) { it / 3 }
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 48.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Surface(
                    shape = AppShapes.full,
                    color = VidFlowTheme.colors.videoBadge,
                    modifier = Modifier
                        .pressScale(PressScale.button)
                        .clip(AppShapes.full)
                        .clickable {
                            isControlsLocked = false
                            areControlsVisible = true
                            isUnlockPillVisible = false
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = VidFlowTheme.colors.videoOnScrim,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Lock screen • Tap to unlock",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }

        // YouTube-Style Video Player Controls Overlay
        AnimatedVisibility(
            visible = areControlsVisible && !isControlsLocked,
            enter = fadeIn(tween(Durations.short4, easing = Easings.emphasizedDecelerate)),
            exit = fadeOut(tween(Durations.medium1, easing = Easings.emphasizedAccelerate))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.20f))
            ) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.30f).align(Alignment.TopCenter).background(VidFlowTheme.colors.videoScrimTop))
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.35f).align(Alignment.BottomCenter).background(VidFlowTheme.colors.videoScrimBottom))
                // Top Bar (YouTube layout: Down chevron, Video Title + Source Channel, Decoder button, Mute with red X, Gear Settings)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .displayCutoutPadding()
                        .statusBarsPadding()
                        .padding(start = Spacing.s4, end = Spacing.s4, top = Spacing.s8, bottom = Spacing.s8),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = handleExitPlayer) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Minimize / Back",
                            tint = VidFlowTheme.colors.videoOnScrim,
                            modifier = Modifier.size(Sizes.icon + Spacing.s4)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = Spacing.s4)
                    ) {
                        Text(
                            text = uiState.download?.fileName?.substringBeforeLast('.') ?: "Playing Video",
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (sourceHost.isNotBlank()) {
                            Text(
                                text = sourceHost,
                                color = VidFlowTheme.colors.videoOnScrimSecondary,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Decoder Mode Button (replaces Captions button)
                    IconButton(onClick = { showDecoderDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = "Video Decoder (${selectedDecoderMode.label})",
                            tint = VidFlowTheme.colors.videoOnScrim
                        )
                    }

                    // Mute quick toggle (shows speaker with red X / cross when muted)
                    IconButton(onClick = { controller.setMute(!isMuted) }) {
                        PlayerSpeakerMuteIcon(isMuted = isMuted)
                    }

                    // YouTube Gear Settings Button
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Player Settings",
                            tint = VidFlowTheme.colors.videoOnScrim
                        )
                    }
                }

                // Center Controls (YouTube style: circular dark translucent buttons for -10s, Play/Pause, +10s)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s48)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = VidFlowTheme.colors.videoControlBackdrop,
                        modifier = Modifier
                            .size(Sizes.fab)
                            .pressScale(PressScale.button)
                            .clip(CircleShape)
                            .clickable { controller.seekRelative(-uiState.skipDurationSec.toDouble()) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Rewind 10s",
                                tint = VidFlowTheme.colors.videoOnScrim,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = VidFlowTheme.colors.videoControlBackdrop,
                        modifier = Modifier
                            .size(72.dp)
                            .pressScale(PressScale.button)
                            .clip(CircleShape)
                            .clickable { controller.togglePlayPause() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    if (reduceMotion) {
                                        fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                                            fadeOut(tween(Durations.short2, easing = Easings.standard))
                                    } else {
                                        (fadeIn(tween(Durations.short2, easing = Easings.standard)) +
                                            scaleIn(initialScale = 0.8f, animationSpec = Springs.snappy())) togetherWith
                                            (fadeOut(tween(Durations.short2, easing = Easings.standard)) +
                                                scaleOut(
                                                    targetScale = 0.8f,
                                                    animationSpec = tween(Durations.short2, easing = Easings.standard)
                                                ))
                                    }
                                },
                                label = "playPauseIcon"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (playing) "Pause" else "Play",
                                    tint = VidFlowTheme.colors.videoOnScrim,
                                    modifier = Modifier.size(Sizes.fab)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = VidFlowTheme.colors.videoControlBackdrop,
                        modifier = Modifier
                            .size(Sizes.fab)
                            .pressScale(PressScale.button)
                            .clip(CircleShape)
                            .clickable { controller.seekRelative(uiState.skipDurationSec.toDouble()) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Forward 10s",
                                tint = VidFlowTheme.colors.videoOnScrim,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                }

                // Bottom Bar Controls (YouTube layout: Timestamp on left, Fullscreen button on right, thin Seekbar with circle thumb below)
                // Raised slightly in vertical/portrait mode to leave comfortable space for bottom system gestures
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 10.dp,
                            bottom = if (isFullScreen) 12.dp else 34.dp
                        )
                ) {
                    val positionSec by controller.positionSec.collectAsState()
                    // Row above Seekbar: Current Time / Total Duration on left, Speed chip & Fullscreen button on right
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatTime(positionSec),
                                color = VidFlowTheme.colors.videoOnScrim,
                                style = VidFlowTheme.type.timecode
                            )
                            Text(
                                text = " / ${formatTime(effectiveDurationSec)}",
                                color = VidFlowTheme.colors.videoOnScrimSecondary,
                                style = VidFlowTheme.type.timecode.copy(fontWeight = FontWeight.Medium)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (playbackSpeed != 1.0f) {
                                Surface(
                                    shape = AppShapes.extraSmall,
                                    color = VidFlowTheme.colors.videoOnScrim.copy(alpha = 0.20f),
                                    modifier = Modifier.clickable { showSpeedDialog = true }
                                ) {
                                    Text(
                                        text = "${playbackSpeed}x",
                                        color = VidFlowTheme.colors.videoOnScrim,
                                        style = VidFlowTheme.type.caption,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = AppShapes.extraSmall,
                                color = VidFlowTheme.colors.videoOnScrim.copy(alpha = 0.20f),
                                modifier = Modifier
                                    .pressScale(PressScale.button)
                                    .clip(AppShapes.extraSmall)
                                    .clickable(onClickLabel = "Cycle aspect ratio") {
                                        controller.cycleAspectRatio()
                                        controlsHideResetTick++
                                    }
                            ) {
                                AnimatedContent(
                                    targetState = aspectRatio.label,
                                    transitionSpec = {
                                        fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                                            fadeOut(tween(Durations.short2, easing = Easings.standard))
                                    },
                                    label = "aspectRatioLabel"
                                ) { label ->
                                    Text(
                                        text = label,
                                        color = VidFlowTheme.colors.videoOnScrim,
                                        style = VidFlowTheme.type.caption,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            // Lock Orientation Toggle Button (separate from Lock Screen)
                            IconButton(
                                onClick = toggleOrientationLock,
                                modifier = Modifier.size(Sizes.touchTarget)
                            ) {
                                Icon(
                                    imageVector = if (isOrientationLocked) Icons.Default.ScreenLockRotation else Icons.Default.ScreenRotation,
                                    contentDescription = if (isOrientationLocked) "Unlock Orientation" else "Lock Orientation",
                                    tint = VidFlowTheme.colors.videoOnScrim,
                                    modifier = Modifier.size(Sizes.icon)
                                )
                            }

                            // YouTube Fullscreen Toggle Button
                            IconButton(
                                onClick = toggleFullScreen,
                                modifier = Modifier.size(Sizes.touchTarget)
                            ) {
                                Icon(
                                    imageVector = if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                    contentDescription = if (isFullScreen) "Exit Fullscreen" else "Enter Fullscreen",
                                    tint = VidFlowTheme.colors.videoOnScrim,
                                    modifier = Modifier.size(Sizes.icon + Spacing.s4)
                                )
                            }
                        }
                    }

                    // Thin YouTube-Style Seekbar with Circular Thumb
                    YouTubeSeekBar(
                        progressFraction = if (effectiveDurationSec > 0.0) {
                            (positionSec / effectiveDurationSec).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                        onSeekFraction = { fraction ->
                            if (effectiveDurationSec > 0.0) {
                                controller.seekTo(fraction * effectiveDurationSec)
                            }
                        },
                        onDragStateChange = { dragging ->
                            isDraggingSeekBar = dragging
                            if (!dragging) {
                                controlsHideResetTick++
                            }
                        },
                        activeColor = playerAccent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                    )
                }
            }
        }
    }

    // Streamlined YouTube-Style Player Gear Settings Bottom Sheet
    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = sheetState,
            shape = AppShapes.sheet,
            containerColor = NeutralDarkContainerHigh,
            contentColor = VidFlowTheme.colors.videoOnScrim,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                // 1. Playback Speed
                YouTubeSettingsRow(
                    icon = Icons.Default.Speed,
                    title = "Playback speed",
                    value = if (playbackSpeed == 1.0f) "Normal" else "${playbackSpeed}x",
                    onClick = {
                        showSettingsSheet = false
                        showSpeedDialog = true
                    }
                )

                // 2. Lock Screen
                YouTubeSettingsRow(
                    icon = Icons.Default.LockOpen,
                    title = "Lock screen",
                    value = "Off",
                    onClick = {
                        showSettingsSheet = false
                        isControlsLocked = true
                        areControlsVisible = false
                        isUnlockPillVisible = true
                    }
                )

                // 3. Lock Orientation (Current Video Session)
                YouTubeSettingsRow(
                    icon = if (isOrientationLocked) Icons.Default.ScreenLockRotation else Icons.Default.ScreenRotation,
                    title = "Lock orientation",
                    value = if (isOrientationLocked) "On" else "Off",
                    onClick = {
                        toggleOrientationLock()
                        showSettingsSheet = false
                    }
                )

                // 4. Default Orientation Mode (Auto Media / Landscape / Portrait / System)
                YouTubeSettingsRow(
                    icon = Icons.Default.ScreenRotation,
                    title = "Orientation mode",
                    value = uiState.playerOrientation.shortLabel,
                    onClick = {
                        showSettingsSheet = false
                        showOrientationDialog = true
                    }
                )

                // 5. Loop Video
                YouTubeSettingsRow(
                    icon = Icons.Default.Repeat,
                    title = "Loop video",
                    value = if (isLooping) "On" else "Off",
                    onClick = {
                        controller.setLoop(!isLooping)
                        showSettingsSheet = false
                    }
                )

                // 6. Aspect Ratio (Fit / Fill / Zoom)
                YouTubeSettingsRow(
                    icon = Icons.Default.AspectRatio,
                    title = "Aspect ratio",
                    value = aspectRatio.label,
                    onClick = {
                        controller.cycleAspectRatio()
                    }
                )

                // 7. Video Decoder Mode
                YouTubeSettingsRow(
                    icon = Icons.Default.Memory,
                    title = "Video decoder",
                    value = selectedDecoderMode.label,
                    onClick = {
                        showSettingsSheet = false
                        showDecoderDialog = true
                    }
                )
            }
        }
    }

    // Orientation Mode Picker Dialog
    if (showOrientationDialog) {
        AlertDialog(
            onDismissRequest = { showOrientationDialog = false },
            title = { Text("Orientation Mode") },
            text = {
                Column {
                    PlayerOrientationPreference.entries.forEach { pref ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    hasAppliedInitialOrientation = false
                                    isOrientationLocked = false
                                    viewModel.setPlayerOrientation(pref)
                                    showOrientationDialog = false
                                }
                                .heightIn(min = Sizes.touchTarget).padding(vertical = Spacing.s12),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pref.label,
                                style = MaterialTheme.typography.bodyLarge, fontWeight = if (pref == uiState.playerOrientation) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (pref == uiState.playerOrientation) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOrientationDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Decoder Mode Picker Dialog
    if (showDecoderDialog) {
        AlertDialog(
            onDismissRequest = { showDecoderDialog = false },
            title = { Text("Decoder Mode") },
            text = {
                Column {
                    DecoderPreference.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setDecoderMode(mode)
                                    showDecoderDialog = false
                                }
                                .heightIn(min = Sizes.touchTarget).padding(vertical = Spacing.s12),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.bodyLarge, fontWeight = if (mode == selectedDecoderMode) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (mode == selectedDecoderMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDecoderDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Speed Selector Dialog
    if (showSpeedDialog) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Playback Speed") },
            text = {
                Column {
                    speeds.forEach { speed ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    controller.setSpeed(speed)
                                    showSpeedDialog = false
                                }
                                .heightIn(min = Sizes.touchTarget).padding(vertical = Spacing.s8),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (speed == 1.0f) "Normal (1.0x)" else "${speed}x",
                                style = MaterialTheme.typography.bodyLarge, fontWeight = if (speed == playbackSpeed) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (speed == playbackSpeed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

/**
 * Custom Speaker Mute Icon:
 * - Unmuted: White speaker with sound waves
 * - Muted: Red speaker with a bold X cross on the right side
 */
@Composable
private fun PlayerSpeakerMuteIcon(isMuted: Boolean) {
    Crossfade(
        targetState = isMuted,
        animationSpec = tween(Durations.short3, easing = Easings.standard),
        label = "muteIcon"
    ) { muted ->
        if (!muted) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Mute",
                tint = VidFlowTheme.colors.videoOnScrim,
                modifier = Modifier.size(Sizes.icon)
            )
        } else {
            val muteRed = ErrorDark
            Canvas(modifier = Modifier.size(24.dp)) {
                val w = size.width
                val h = size.height
                // Speaker cone path (left side)
                val speakerPath = Path().apply {
                    moveTo(w * 0.12f, h * 0.38f)
                    lineTo(w * 0.28f, h * 0.38f)
                    lineTo(w * 0.48f, h * 0.20f)
                    lineTo(w * 0.48f, h * 0.80f)
                    lineTo(w * 0.28f, h * 0.62f)
                    lineTo(w * 0.12f, h * 0.62f)
                    close()
                }
                drawPath(path = speakerPath, color = muteRed)

                // Bold X / Cross on the right of the speaker
                val strokeW = 2.4.dp.toPx()
                drawLine(
                    color = muteRed,
                    start = Offset(w * 0.60f, h * 0.34f),
                    end = Offset(w * 0.88f, h * 0.66f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = muteRed,
                    start = Offset(w * 0.88f, h * 0.34f),
                    end = Offset(w * 0.60f, h * 0.66f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * YouTube-style thin progress bar (3dp track) with a clean circular thumb (12dp circle, 16dp when dragging).
 */
@Composable
private fun YouTubeSeekBar(
    progressFraction: Float,
    onSeekFraction: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit = {},
    activeColor: Color,
    modifier: Modifier = Modifier
) {
    val currentOnSeekFraction by rememberUpdatedState(onSeekFraction)
    val currentOnDragStateChange by rememberUpdatedState(onDragStateChange)
    var isDraggingBar by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progressFraction) }
    val displayFraction = if (isDraggingBar) dragFraction else progressFraction.coerceIn(0f, 1f)

    DisposableEffect(Unit) {
        onDispose {
            if (isDraggingBar) {
                isDraggingBar = false
                currentOnDragStateChange(false)
            }
        }
    }

    val thumbRadius by androidx.compose.animation.core.animateDpAsState(

        targetValue = (if (isDraggingBar) Sizes.seekThumbActive else Sizes.seekThumb) / 2,

        animationSpec = Springs.snappy(),

        label = "seekThumb"

    )


    Canvas(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                isDraggingBar = true
                currentOnDragStateChange(true)
                try {
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    val initial = (down.position.x / widthPx).coerceIn(0f, 1f)
                    dragFraction = initial
                    currentOnSeekFraction(initial)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            val updated = (change.position.x / widthPx).coerceIn(0f, 1f)
                            dragFraction = updated
                            currentOnSeekFraction(updated)
                            change.consume()
                        } else {
                            change.consume()
                            break
                        }
                    }
                } finally {
                    isDraggingBar = false
                    currentOnDragStateChange(false)
                }
            }
        }
    ) {
        val trackHeightPx = Sizes.progressBar.toPx()
        val thumbRadiusPx = thumbRadius.toPx()
        val centerY = size.height / 2f
        val padX = thumbRadiusPx
        val usableWidth = (size.width - padX * 2f).coerceAtLeast(1f)
        val thumbX = padX + usableWidth * displayFraction

        // Inactive background track
        drawLine(
            color = Color.White.copy(alpha = 0.30f),
            start = Offset(padX, centerY),
            end = Offset(padX + usableWidth, centerY),
            strokeWidth = trackHeightPx,
            cap = StrokeCap.Round
        )

        // Active played track
        if (displayFraction > 0f) {
            drawLine(
                color = activeColor,
                start = Offset(padX, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = trackHeightPx,
                cap = StrokeCap.Round
            )
        }

        // Circular YouTube thumb
        drawCircle(
            color = activeColor,
            radius = thumbRadiusPx,
            center = Offset(thumbX, centerY)
        )
    }
}

@Composable
private fun YouTubeSettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = Sizes.rowMin).padding(horizontal = Spacing.sheet, vertical = Spacing.s12),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = VidFlowTheme.colors.videoOnScrim,
            modifier = Modifier.size(Sizes.icon)
        )
        Spacer(modifier = Modifier.width(Spacing.s16))
        Text(
            text = title,
            color = VidFlowTheme.colors.videoOnScrim,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = VidFlowTheme.colors.videoOnScrimSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private fun formatTime(seconds: Double): String {
    val totalSec = seconds.toLong().coerceAtLeast(0L)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
