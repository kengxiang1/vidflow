package com.vidflow.app.ui.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.vidflow.app.data.preferences.DecoderPreference
import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Aspect ratio presentation modes for MPV playback.
 */
enum class AspectRatioMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom")
}

/**
 * Representation of an audio or subtitle track.
 */
data class TrackInfo(
    val id: Int,
    val name: String,
    val language: String? = null,
    val isSelected: Boolean = false
)

/**
 * Bridge interface abstracting MPVLib native calls.
 * Enables deterministic JVM unit testing without native shared library dependencies.
 */
interface MpvNativeBridge {
    fun create(context: Context)
    fun init()
    fun destroy()
    fun attachSurface(surface: Surface)
    fun detachSurface()
    fun command(vararg cmd: String)
    fun setOptionString(name: String, value: String): Int
    fun setPropertyString(name: String, value: String)
    fun getPropertyString(name: String): String?
    fun setPropertyInt(name: String, value: Int)
    fun getPropertyInt(name: String): Int?
    fun setPropertyDouble(name: String, value: Double)
    fun getPropertyDouble(name: String): Double?
    fun setPropertyBoolean(name: String, value: Boolean)
    fun getPropertyBoolean(name: String): Boolean?
    fun addObserver(observer: MPVLib.EventObserver)
    fun removeObserver(observer: MPVLib.EventObserver)
    fun observeProperty(property: String, format: Int)
}

/**
 * Production implementation forwarding directly to [MPVLib].
 */
class DefaultMpvNativeBridge : MpvNativeBridge {
    override fun create(context: Context) = MPVLib.create(context)
    override fun init() = MPVLib.init()
    override fun destroy() = MPVLib.destroy()
    override fun attachSurface(surface: Surface) = MPVLib.attachSurface(surface)
    override fun detachSurface() = MPVLib.detachSurface()
    override fun command(vararg cmd: String) = MPVLib.command(*cmd)
    override fun setOptionString(name: String, value: String): Int = MPVLib.setOptionString(name, value)
    override fun setPropertyString(name: String, value: String) = MPVLib.setPropertyString(name, value)
    override fun getPropertyString(name: String): String? = MPVLib.getPropertyString(name)
    override fun setPropertyInt(name: String, value: Int) = MPVLib.setPropertyInt(name, value)
    override fun getPropertyInt(name: String): Int? = MPVLib.getPropertyInt(name)
    override fun setPropertyDouble(name: String, value: Double) = MPVLib.setPropertyDouble(name, value)
    override fun getPropertyDouble(name: String): Double? = MPVLib.getPropertyDouble(name)
    override fun setPropertyBoolean(name: String, value: Boolean) = MPVLib.setPropertyBoolean(name, value)
    override fun getPropertyBoolean(name: String): Boolean? = MPVLib.getPropertyBoolean(name)
    override fun addObserver(observer: MPVLib.EventObserver) = MPVLib.addObserver(observer)
    override fun removeObserver(observer: MPVLib.EventObserver) = MPVLib.removeObserver(observer)
    override fun observeProperty(property: String, format: Int) = MPVLib.observeProperty(property, format)
}

/**
 * Controller orchestrating video playback, state management, and automatic decoder fallback.
 * On physical Android devices ([isRealNativeBridge] == true), uses Android's hardware MediaCodec
 * via [MediaPlayer] on the clean [SurfaceView] [SurfaceHolder] first so local MP4/MKV/WebM videos
 * always render reliably without EGL/GPU surface conflicts, and falls back to libmpv if needed.
 */
class MpvPlayerController(
    private val context: Context,
    private val bridge: MpvNativeBridge = DefaultMpvNativeBridge()
) {
    private val isRealNativeBridge: Boolean = bridge is DefaultMpvNativeBridge
    private val controllerScope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var pollingJob: Job? = null

    companion object {
        private val releaseScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    // Playback StateFlows
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionSec = MutableStateFlow(0.0)
    val positionSec: StateFlow<Double> = _positionSec.asStateFlow()

    private val _durationSec = MutableStateFlow(0.0)
    val durationSec: StateFlow<Double> = _durationSec.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _isHoldSpeedActive = MutableStateFlow(false)
    val isHoldSpeedActive: StateFlow<Boolean> = _isHoldSpeedActive.asStateFlow()

    private val _activeHoldSpeed = MutableStateFlow(1.0f)
    val activeHoldSpeed: StateFlow<Float> = _activeHoldSpeed.asStateFlow()

    private val _isLooping = MutableStateFlow(false)
    val isLooping: StateFlow<Boolean> = _isLooping.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _aspectRatio = MutableStateFlow(AspectRatioMode.FIT)
    val aspectRatio: StateFlow<AspectRatioMode> = _aspectRatio.asStateFlow()

    private val _selectedDecoderMode = MutableStateFlow(DecoderPreference.AUTO)
    val selectedDecoderMode: StateFlow<DecoderPreference> = _selectedDecoderMode.asStateFlow()

    private val _activeDecoderHardware = MutableStateFlow("HW (mediacodec)")
    val activeDecoderHardware: StateFlow<String> = _activeDecoderHardware.asStateFlow()

    private val _videoWidthFlow = MutableStateFlow(0)
    val videoWidthFlow: StateFlow<Int> = _videoWidthFlow.asStateFlow()

    private val _videoHeightFlow = MutableStateFlow(0)
    val videoHeightFlow: StateFlow<Int> = _videoHeightFlow.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    val audioTracks: StateFlow<List<TrackInfo>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<TrackInfo>>(emptyList())
    val subtitleTracks: StateFlow<List<TrackInfo>> = _subtitleTracks.asStateFlow()

    // Internal state
    private var isInitialized = false
    private var isMpvBridgeInitialized = false
    private var isSurfaceAttached = false
    private var pendingLoadFilePath: String? = null
    private var currentFilePath: String? = null
    private var pendingSeekAfterLoad: Double? = null
    private var speedBeforeHold = 1.0f
    private var fallbackKnownDurationSec: Double = 0.0

    // Android Native Hardware MediaPlayer (primary on physical devices so SurfaceHolder is never locked by MPV EGL)
    private var nativeMediaPlayer: MediaPlayer? = null
    private var isNativePlayerPrepared = false
    private var pendingStartOnSurfaceReady = false
    private var usingNativeMediaPlayerFallback = false

    val maxSupportedSpeed: Float
        get() = if (usingNativeMediaPlayerFallback) 4.0f else 8.0f

    // Auto fallback stages: 0 = HW (mediacodec), 1 = HW+ (mediacodec-copy), 2 = SW (no)
    private var autoFallbackStage = 0
    private var lastDropCheckTime = 0L
    private var lastDropCount = 0L
    private var videoWidth = 0
    private var videoHeight = 0
    private var surfaceWidth = 0
    private var surfaceHeight = 0

    private var attachedSurfaceView: SurfaceView? = null

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            if (!isInitialized) return
            isSurfaceAttached = true
            if (usingNativeMediaPlayerFallback) {
                val pathToLoad = pendingLoadFilePath ?: currentFilePath
                if (nativeMediaPlayer == null && pathToLoad != null) {
                    pendingLoadFilePath = null
                    startNativeMediaPlayer(pathToLoad, holder)
                } else {
                    val mp = nativeMediaPlayer
                    if (mp != null && isNativePlayerPrepared && pendingStartOnSurfaceReady) {
                        startPreparedNativePlayer(mp, holder)
                    } else {
                        runCatching { mp?.setDisplay(holder) }
                    }
                }
                return
            }
            ensureMpvBridgeInitialized()
            bridge.attachSurface(holder.surface)
            bridge.setOptionString("force-window", "yes")
            val pathToLoad = pendingLoadFilePath
            if (pathToLoad != null) {
                pendingLoadFilePath = null
                loadFileIntoMpv(pathToLoad)
            } else {
                bridge.setPropertyString("vo", "gpu")
            }
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            surfaceWidth = width
            surfaceHeight = height
            if (usingNativeMediaPlayerFallback) {
                return
            }
            if (isInitialized && width > 0 && height > 0) {
                isSurfaceAttached = true
                ensureMpvBridgeInitialized()
                bridge.setPropertyString("android-surface-size", "${width}x${height}")
                applyAspectRatio(_aspectRatio.value)

                val pathToLoad = pendingLoadFilePath
                if (pathToLoad != null) {
                    pendingLoadFilePath = null
                    loadFileIntoMpv(pathToLoad)
                }
            }
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            isSurfaceAttached = false
            if (usingNativeMediaPlayerFallback) {
                runCatching { nativeMediaPlayer?.setDisplay(null) }
                return
            }
            detachSurfaceInternal()
        }
    }

    private val eventObserver = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {
            when (property) {
                "track-list" -> refreshTracks()
            }
        }

        override fun eventProperty(property: String, value: Long) {
            when (property) {
                "time-pos" -> {
                    if (value >= 0L) {
                        _positionSec.value = value.toDouble()
                    }
                }
                "duration" -> {
                    if (value > 0L) {
                        _durationSec.value = value.toDouble()
                    }
                }
                "width", "dwidth" -> {
                    if (value > 0) {
                        videoWidth = value.toInt()
                        updateResolution()
                    }
                }
                "height", "dheight" -> {
                    if (value > 0) {
                        videoHeight = value.toInt()
                        updateResolution()
                    }
                }
                "frame-drop-count", "decoder-frame-drop-count" -> {
                    checkFrameDropSpike(value)
                }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            when (property) {
                "pause" -> _isPlaying.value = !value
                "paused-for-cache" -> _isBuffering.value = value
                "mute" -> _isMuted.value = value
            }
        }

        override fun eventProperty(property: String, value: String) {
            when (property) {
                "loop-file" -> _isLooping.value = (value == "inf")
                "hwdec-current" -> handleHwdecCurrentChange(value)
            }
        }

        override fun eventProperty(property: String, value: Double) {
            when (property) {
                "time-pos" -> {
                    if (value >= 0.0) {
                        _positionSec.value = value
                    }
                }
                "duration" -> {
                    if (value > 0.0) {
                        _durationSec.value = value
                    }
                }
                "speed" -> {
                    if (!_isHoldSpeedActive.value) {
                        _playbackSpeed.value = value.toFloat()
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: MPVNode) {}

        override fun event(eventId: Int) {
            when (eventId) {
                MPVLib.mpvEventId.MPV_EVENT_FILE_LOADED -> {
                    if (isSurfaceAttached) {
                        val currentVid = bridge.getPropertyString("vid")
                        if (currentVid == "no" || currentVid == "false" || currentVid.isNullOrBlank()) {
                            bridge.setPropertyString("vid", "auto")
                        }
                    }
                    bridge.setPropertyBoolean("pause", false)
                    _isPlaying.value = true

                    val queriedDur = bridge.getPropertyDouble("duration")
                    if (queriedDur != null && queriedDur > 0.0) {
                        _durationSec.value = queriedDur
                    } else if (fallbackKnownDurationSec > 0.0 && _durationSec.value <= 0.0) {
                        _durationSec.value = fallbackKnownDurationSec
                    }

                    pendingSeekAfterLoad?.let { targetSec ->
                        seekTo(targetSec)
                        pendingSeekAfterLoad = null
                    }
                    refreshTracks()
                }
                MPVLib.mpvEventId.MPV_EVENT_END_FILE -> {
                    if (_selectedDecoderMode.value == DecoderPreference.AUTO && autoFallbackStage < 2) {
                        val currentPos = _positionSec.value
                        val duration = _durationSec.value
                        if (duration > 5.0 && currentPos < (duration - 2.0)) {
                            triggerAutoFallback("Premature EOF / decode error", reloadNeeded = true)
                        }
                    }
                }
            }
        }
    }

    /**
     * Sets an initial known duration (e.g. from Room database or MediaMetadataRetriever)
     * so the UI never displays 00:00 while demuxing or playing streams.
     */
    fun setInitialDurationSec(durationSec: Double) {
        if (durationSec > 0.0) {
            fallbackKnownDurationSec = durationSec
            if (_durationSec.value <= 0.0) {
                _durationSec.value = durationSec
            }
        }
    }

    /**
     * Sets pre-cached video dimensions so [PlayerScreen] can apply the target orientation
     * on frame 0 without waiting for asynchronous file metadata probing.
     */
    fun setInitialVideoDimensions(width: Int, height: Int) {
        if (width > 0 && height > 0 && videoWidth <= 0) {
            videoWidth = width
            videoHeight = height
            updateResolution()
        }
    }

    /**
     * Initializes the player instance with documented defaults and initial decoder mode.
     */
    fun initialize(initialDecoder: DecoderPreference = DecoderPreference.AUTO) {
        if (isInitialized) return

        _selectedDecoderMode.value = initialDecoder
        val (_, label) = mapDecoderSetting(initialDecoder)
        _activeDecoderHardware.value = label

        if (isRealNativeBridge) {
            // Use native hardware MediaPlayer for AUTO/HW (zero-copy MediaCodec straight to SurfaceView).
            // Honor explicit HW+ (mediacodec-copy) or SW (FFmpeg software) by routing directly to libmpv.
            usingNativeMediaPlayerFallback = (initialDecoder == DecoderPreference.AUTO || initialDecoder == DecoderPreference.HW)
            if (!usingNativeMediaPlayerFallback) {
                ensureMpvBridgeInitialized(initialDecoder)
            }
            isInitialized = true
            startPositionAndDurationPolling()
            return
        }

        ensureMpvBridgeInitialized(initialDecoder)
        isInitialized = true
    }

    private fun ensureMpvBridgeInitialized(initialDecoder: DecoderPreference = _selectedDecoderMode.value) {
        if (isMpvBridgeInitialized) return
        val appCtx = runCatching { context.applicationContext }.getOrDefault(context)
        bridge.create(appCtx)

        val configDir = runCatching { context.filesDir.path }.getOrDefault("")
        val cacheDir = runCatching { context.cacheDir.path }.getOrDefault("")
        if (configDir.isNotBlank()) {
            bridge.setOptionString("config", "yes")
            bridge.setOptionString("config-dir", configDir)
        }
        if (cacheDir.isNotBlank()) {
            bridge.setOptionString("gpu-shader-cache-dir", cacheDir)
            bridge.setOptionString("icc-cache-dir", cacheDir)
        }

        // Documented defaults per Spec §5 & §9.3 + fast cold-open / seeking tuning
        bridge.setOptionString("vo", "gpu")
        bridge.setOptionString("gpu-context", "android")
        bridge.setOptionString("opengl-es", "yes")
        bridge.setOptionString("video-sync", "audio")
        bridge.setOptionString("framedrop", "vo")
        bridge.setOptionString("keep-open", "yes")
        bridge.setOptionString("hwdec-codecs", "all")
        bridge.setOptionString("demuxer-fast-seek", "yes")
        bridge.setOptionString("hr-seek", "no")
        bridge.setOptionString("vd-lavc-threads", "0")
        bridge.setOptionString("vd-lavc-fast", "yes")

        val (hwdecOption, label) = mapDecoderSetting(initialDecoder)
        bridge.setOptionString("hwdec", hwdecOption)
        _activeDecoderHardware.value = label

        bridge.init()

        bridge.setOptionString("force-window", "no")
        bridge.setOptionString("idle", "yes")

        setupObservers()
        isMpvBridgeInitialized = true
    }

    private fun setupObservers() {
        bridge.addObserver(eventObserver)
        bridge.observeProperty("time-pos", MPVLib.mpvFormat.MPV_FORMAT_DOUBLE)
        bridge.observeProperty("duration", MPVLib.mpvFormat.MPV_FORMAT_DOUBLE)
        bridge.observeProperty("pause", MPVLib.mpvFormat.MPV_FORMAT_FLAG)
        bridge.observeProperty("paused-for-cache", MPVLib.mpvFormat.MPV_FORMAT_FLAG)
        bridge.observeProperty("speed", MPVLib.mpvFormat.MPV_FORMAT_DOUBLE)
        bridge.observeProperty("loop-file", MPVLib.mpvFormat.MPV_FORMAT_STRING)
        bridge.observeProperty("mute", MPVLib.mpvFormat.MPV_FORMAT_FLAG)
        bridge.observeProperty("hwdec", MPVLib.mpvFormat.MPV_FORMAT_STRING)
        bridge.observeProperty("hwdec-current", MPVLib.mpvFormat.MPV_FORMAT_STRING)
        bridge.observeProperty("width", MPVLib.mpvFormat.MPV_FORMAT_INT64)
        bridge.observeProperty("height", MPVLib.mpvFormat.MPV_FORMAT_INT64)
        bridge.observeProperty("frame-drop-count", MPVLib.mpvFormat.MPV_FORMAT_INT64)
        bridge.observeProperty("decoder-frame-drop-count", MPVLib.mpvFormat.MPV_FORMAT_INT64)
        bridge.observeProperty("track-list", MPVLib.mpvFormat.MPV_FORMAT_NONE)
    }

    private fun startPositionAndDurationPolling() {
        pollingJob?.cancel()
        pollingJob = controllerScope.launch {
            while (isActive) {
                delay(if (_isPlaying.value) 250L else 500L)
                if (!isInitialized) continue

                if (usingNativeMediaPlayerFallback) {
                    val mp = nativeMediaPlayer
                    if (mp != null && isNativePlayerPrepared) {
                        runCatching {
                            val playing = mp.isPlaying
                            _isPlaying.value = playing
                            val posMs = mp.currentPosition
                            if (posMs >= 0) {
                                _positionSec.value = posMs / 1000.0
                            }
                            if (_durationSec.value <= 0.0) {
                                val durMs = mp.duration
                                if (durMs > 0) {
                                    _durationSec.value = durMs / 1000.0
                                } else if (fallbackKnownDurationSec > 0.0) {
                                    _durationSec.value = fallbackKnownDurationSec
                                }
                            }
                            if (videoWidth <= 0 || videoHeight <= 0) {
                                val w = mp.videoWidth
                                val h = mp.videoHeight
                                if (w > 0 && h > 0) {
                                    videoWidth = w
                                    videoHeight = h
                                    updateResolution()
                                }
                            }
                        }
                    }
                    continue
                }

                if (currentFilePath != null && isSurfaceAttached && isMpvBridgeInitialized) {
                    runCatching {
                        val pos = bridge.getPropertyDouble("time-pos")
                        if (pos != null && pos >= 0.0) {
                            _positionSec.value = pos
                        }
                        val dur = bridge.getPropertyDouble("duration")
                        if (dur != null && dur > 0.0) {
                            _durationSec.value = dur
                        } else if (fallbackKnownDurationSec > 0.0 && _durationSec.value <= 0.0) {
                            _durationSec.value = fallbackKnownDurationSec
                        }
                        val paused = bridge.getPropertyBoolean("pause")
                        if (paused != null) {
                            _isPlaying.value = !paused
                        }
                        val w = bridge.getPropertyInt("width") ?: 0
                        val h = bridge.getPropertyInt("height") ?: 0
                        if (w > 0 && h > 0 && (w != videoWidth || h != videoHeight)) {
                            videoWidth = w
                            videoHeight = h
                            updateResolution()
                        }
                    }
                }
            }
        }
    }

    /**
     * Probes metadata asynchronously on Dispatchers.IO so player open never blocks the UI thread.
     */
    private fun probeMetadataFromFileAsync(filePath: String) {
        controllerScope.launch(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(filePath)
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (durMs > 0L) {
                        setInitialDurationSec(durMs / 1000.0)
                    }
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (w > 0 && h > 0 && videoWidth <= 0) {
                        if (rot == 90 || rot == 270) {
                            videoWidth = h
                            videoHeight = w
                        } else {
                            videoWidth = w
                            videoHeight = h
                        }
                        updateResolution()
                    }
                } finally {
                    runCatching { retriever.release() }
                }
            }
        }
    }

    private fun releaseMediaPlayerSafely(mp: MediaPlayer, wasPrepared: Boolean, isAsync: Boolean) {
        runCatching { mp.setOnPreparedListener(null) }
        runCatching { mp.setOnErrorListener(null) }
        runCatching { mp.setOnCompletionListener(null) }
        runCatching { mp.setOnVideoSizeChangedListener(null) }
        runCatching { mp.setDisplay(null) }
        val doRelease = {
            if (wasPrepared) {
                runCatching { mp.stop() }
            }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        if (isAsync) {
            releaseScope.launch { doRelease() }
        } else {
            doRelease()
        }
    }

    private fun startPreparedNativePlayer(mp: MediaPlayer, holder: SurfaceHolder) {
        pendingStartOnSurfaceReady = false
        runCatching {
            mp.setDisplay(holder)
            mp.start()
            val activeSpeed = if (_isHoldSpeedActive.value) _activeHoldSpeed.value else _playbackSpeed.value
            if (activeSpeed != 1.0f) {
                runCatching {
                    mp.playbackParams = PlaybackParams().setSpeed(activeSpeed.coerceIn(0.25f, maxSupportedSpeed))
                }
            }
            _isPlaying.value = true
        }.onFailure {
            pendingStartOnSurfaceReady = true
            _isPlaying.value = false
        }
    }

    private fun startNativeMediaPlayer(filePath: String, holder: SurfaceHolder?) {
        val oldMp = nativeMediaPlayer
        val wasPrepared = isNativePlayerPrepared
        nativeMediaPlayer = null
        isNativePlayerPrepared = false
        pendingStartOnSurfaceReady = false
        if (oldMp != null) {
            releaseMediaPlayerSafely(oldMp, wasPrepared = wasPrepared, isAsync = isRealNativeBridge)
        }
        _isBuffering.value = true

        runCatching {
            val mp = MediaPlayer()
            nativeMediaPlayer = mp
            mp.setDataSource(filePath)
            if (holder != null && holder.surface?.isValid == true) {
                mp.setDisplay(holder)
            }
            mp.setScreenOnWhilePlaying(true)
            mp.isLooping = _isLooping.value
            val vol = if (_isMuted.value) 0f else 1f
            mp.setVolume(vol, vol)

            mp.setOnVideoSizeChangedListener { player, w, h ->
                if (nativeMediaPlayer !== player || !isInitialized) return@setOnVideoSizeChangedListener
                if (w > 0 && h > 0) {
                    videoWidth = w
                    videoHeight = h
                    updateResolution()
                }
            }

            mp.setOnPreparedListener { player ->
                if (nativeMediaPlayer !== player || !isInitialized) return@setOnPreparedListener
                isNativePlayerPrepared = true
                _isBuffering.value = false
                val w = player.videoWidth
                val h = player.videoHeight
                if (w > 0 && h > 0) {
                    videoWidth = w
                    videoHeight = h
                    updateResolution()
                }
                val durMs = player.duration
                if (durMs > 0) {
                    _durationSec.value = durMs / 1000.0
                } else if (fallbackKnownDurationSec > 0.0) {
                    _durationSec.value = fallbackKnownDurationSec
                }
                pendingSeekAfterLoad?.let { targetSec ->
                    if (targetSec > 0.0) {
                        player.seekTo((targetSec * 1000).toLong(), MediaPlayer.SEEK_CLOSEST_SYNC)
                    }
                    pendingSeekAfterLoad = null
                }

                val validHolder = attachedSurfaceView?.holder?.takeIf { it.surface?.isValid == true }
                if (validHolder != null) {
                    startPreparedNativePlayer(player, validHolder)
                } else {
                    pendingStartOnSurfaceReady = true
                    _isPlaying.value = false
                }

                // Probe metadata asynchronously only if duration or resolution was missing, avoiding disk I/O contention
                if (_durationSec.value <= 0.0 || videoWidth <= 0 || videoHeight <= 0) {
                    probeMetadataFromFileAsync(filePath)
                }
            }

            mp.setOnCompletionListener { player ->
                if (nativeMediaPlayer !== player || !isInitialized) return@setOnCompletionListener
                if (!_isLooping.value) {
                    _isPlaying.value = false
                }
            }

            mp.setOnErrorListener { player, _, _ ->
                if (nativeMediaPlayer !== player || !isInitialized) return@setOnErrorListener true
                isNativePlayerPrepared = false
                pendingStartOnSurfaceReady = false
                _isBuffering.value = false
                fallbackFromNativeToMpv(filePath)
                true
            }

            mp.prepareAsync()
        }.onFailure {
            _isBuffering.value = false
            fallbackFromNativeToMpv(filePath)
        }
    }

    private fun fallbackFromNativeToMpv(filePath: String) {
        val oldMp = nativeMediaPlayer
        val wasPrepared = isNativePlayerPrepared
        nativeMediaPlayer = null
        isNativePlayerPrepared = false
        pendingStartOnSurfaceReady = false
        usingNativeMediaPlayerFallback = false
        if (oldMp != null) {
            releaseMediaPlayerSafely(oldMp, wasPrepared = wasPrepared, isAsync = isRealNativeBridge)
        }

        ensureMpvBridgeInitialized(_selectedDecoderMode.value)
        val holder = attachedSurfaceView?.holder
        if (holder != null && holder.surface?.isValid == true) {
            isSurfaceAttached = true
            bridge.attachSurface(holder.surface)
            bridge.setOptionString("force-window", "yes")
            if (surfaceWidth > 0 && surfaceHeight > 0) {
                bridge.setPropertyString("android-surface-size", "${surfaceWidth}x${surfaceHeight}")
            }
            loadFileIntoMpv(filePath)
        } else {
            pendingLoadFilePath = filePath
        }
    }

    private fun loadFileIntoMpv(pathToLoad: String) {
        if (isRealNativeBridge) {
            probeMetadataFromFileAsync(pathToLoad)
        }
        if (_positionSec.value > 0.0 && pendingSeekAfterLoad == null) {
            pendingSeekAfterLoad = _positionSec.value
        }
        bridge.setPropertyString("vo", "gpu")
        bridge.setPropertyString("vid", "auto")
        bridge.setPropertyBoolean("pause", false)
        bridge.command("loadfile", pathToLoad)
    }

    /**
     * Attaches a [SurfaceView] to the active video rendering engine.
     */
    fun attachSurfaceView(surfaceView: SurfaceView) {
        if (attachedSurfaceView == surfaceView) return
        if (attachedSurfaceView != null) {
            attachedSurfaceView?.holder?.removeCallback(surfaceCallback)
            if (usingNativeMediaPlayerFallback) {
                runCatching { nativeMediaPlayer?.setDisplay(null) }
            } else {
                detachSurfaceInternal()
            }
        }
        attachedSurfaceView = surfaceView
        surfaceView.holder.addCallback(surfaceCallback)
        val holder = surfaceView.holder
        if (holder.surface?.isValid == true) {
            isSurfaceAttached = true
            val w = if (surfaceView.width > 0) surfaceView.width else holder.surfaceFrame?.width() ?: 0
            val h = if (surfaceView.height > 0) surfaceView.height else holder.surfaceFrame?.height() ?: 0
            if (w > 0 && h > 0) {
                surfaceWidth = w
                surfaceHeight = h
            }
            if (usingNativeMediaPlayerFallback) {
                val pathToLoad = pendingLoadFilePath ?: currentFilePath
                if (nativeMediaPlayer == null && pathToLoad != null) {
                    pendingLoadFilePath = null
                    startNativeMediaPlayer(pathToLoad, holder)
                } else {
                    val mp = nativeMediaPlayer
                    if (mp != null && isNativePlayerPrepared && pendingStartOnSurfaceReady) {
                        startPreparedNativePlayer(mp, holder)
                    } else {
                        runCatching { mp?.setDisplay(holder) }
                    }
                }
                return
            }
            ensureMpvBridgeInitialized()
            bridge.attachSurface(holder.surface)
            bridge.setOptionString("force-window", "yes")
            if (surfaceWidth > 0 && surfaceHeight > 0) {
                bridge.setPropertyString("android-surface-size", "${surfaceWidth}x${surfaceHeight}")
            }
            val pathToLoad = pendingLoadFilePath ?: currentFilePath
            if (pathToLoad != null) {
                pendingLoadFilePath = null
                loadFileIntoMpv(pathToLoad)
            } else {
                bridge.setPropertyString("vo", "gpu")
            }
        }
    }

    private fun detachSurfaceInternal() {
        if (!isInitialized || !isMpvBridgeInitialized || !isSurfaceAttached) return
        isSurfaceAttached = false
        bridge.setPropertyString("vo", "null")
        bridge.setPropertyString("force-window", "no")
        bridge.detachSurface()
    }

    /**
     * Loads a media file for playback.
     */
    fun loadFile(filePath: String, startPositionSec: Double = 0.0) {
        if (!isInitialized) {
            initialize()
        }
        currentFilePath = filePath
        if (startPositionSec > 0.0) {
            pendingSeekAfterLoad = startPositionSec
            _positionSec.value = startPositionSec
        }
        if (isRealNativeBridge) {
            if (usingNativeMediaPlayerFallback) {
                // Start MediaPlayer.prepareAsync() IMMEDIATELY without waiting for SurfaceView creation!
                // On cold-disk files (e.g. videos last played yesterday), file demuxing & MediaCodec init
                // now overlap in parallel with SurfaceView creation and orientation rotation.
                val holder = attachedSurfaceView?.holder?.takeIf { it.surface?.isValid == true }
                startNativeMediaPlayer(filePath, holder)
                return
            }
            if (!isSurfaceAttached) {
                pendingLoadFilePath = filePath
                return
            }
            loadFileIntoMpv(filePath)
        } else {
            bridge.command("loadfile", filePath)
        }
    }

    fun play() {
        if (!isInitialized) return
        if (usingNativeMediaPlayerFallback) {
            runCatching {
                val mp = nativeMediaPlayer
                if (mp != null && isNativePlayerPrepared) {
                    val validHolder = attachedSurfaceView?.holder?.takeIf { it.surface?.isValid == true }
                    if (validHolder != null) {
                        if (pendingStartOnSurfaceReady) {
                            startPreparedNativePlayer(mp, validHolder)
                        } else {
                            mp.start()
                            _isPlaying.value = true
                        }
                    } else {
                        pendingStartOnSurfaceReady = true
                    }
                }
            }
            return
        }
        bridge.setPropertyBoolean("pause", false)
        _isPlaying.value = true
    }

    fun pause() {
        if (!isInitialized) return
        if (usingNativeMediaPlayerFallback) {
            pendingStartOnSurfaceReady = false
            runCatching {
                if (isNativePlayerPrepared && nativeMediaPlayer?.isPlaying == true) {
                    nativeMediaPlayer?.pause()
                }
                _isPlaying.value = false
            }
            return
        }
        bridge.setPropertyBoolean("pause", true)
        _isPlaying.value = false
    }

    fun togglePlayPause() {
        if (_isPlaying.value) {
            pause()
        } else {
            play()
        }
    }

    fun seekTo(positionSec: Double, exact: Boolean = false) {
        if (!isInitialized) return
        val maxDur = _durationSec.value.coerceAtLeast(fallbackKnownDurationSec)
        val clamped = if (maxDur > 0.0) positionSec.coerceIn(0.0, maxDur) else positionSec.coerceAtLeast(0.0)
        if (usingNativeMediaPlayerFallback) {
            runCatching {
                if (isNativePlayerPrepared) {
                    val seekMode = if (exact) MediaPlayer.SEEK_CLOSEST else MediaPlayer.SEEK_CLOSEST_SYNC
                    nativeMediaPlayer?.seekTo((clamped * 1000).toLong(), seekMode)
                } else {
                    pendingSeekAfterLoad = clamped
                }
                _positionSec.value = clamped
            }
            return
        }
        bridge.command("seek", clamped.toString(), "absolute")
        _positionSec.value = clamped
    }

    fun seekRelative(offsetSec: Double) {
        if (!isInitialized) return
        if (usingNativeMediaPlayerFallback) {
            seekTo(_positionSec.value + offsetSec, exact = false)
            return
        }
        bridge.command("seek", offsetSec.toString(), "relative")
        val maxDur = _durationSec.value.coerceAtLeast(fallbackKnownDurationSec)
        val nextPos = (_positionSec.value + offsetSec).coerceAtLeast(0.0)
        _positionSec.value = if (maxDur > 0.0) nextPos.coerceAtMost(maxDur) else nextPos
    }

    fun setSpeed(speed: Float) {
        if (!isInitialized) return
        val clamped = speed.coerceIn(0.25f, maxSupportedSpeed)
        _playbackSpeed.value = clamped
        if (!_isHoldSpeedActive.value) {
            applySpeedInternal(clamped)
        }
    }

    fun startHoldSpeed(speed: Float) {
        if (!isInitialized) return
        if (!_isHoldSpeedActive.value) {
            speedBeforeHold = _playbackSpeed.value
        }
        val clamped = speed.coerceIn(0.25f, maxSupportedSpeed)
        _isHoldSpeedActive.value = true
        _activeHoldSpeed.value = clamped
        applySpeedInternal(clamped)
    }

    fun updateHoldSpeed(speed: Float) {
        if (!isInitialized || !_isHoldSpeedActive.value) return
        val clamped = speed.coerceIn(0.25f, maxSupportedSpeed)
        _activeHoldSpeed.value = clamped
        applySpeedInternal(clamped)
    }

    fun stopHoldSpeed() {
        if (!isInitialized || !_isHoldSpeedActive.value) return
        _isHoldSpeedActive.value = false
        _activeHoldSpeed.value = speedBeforeHold
        applySpeedInternal(speedBeforeHold)
    }

    private fun applySpeedInternal(speed: Float) {
        if (usingNativeMediaPlayerFallback) {
            if (isNativePlayerPrepared) {
                runCatching {
                    val wasPlaying = _isPlaying.value
                    nativeMediaPlayer?.playbackParams = PlaybackParams().setSpeed(speed.coerceIn(0.25f, maxSupportedSpeed))
                    if (!wasPlaying) {
                        nativeMediaPlayer?.pause()
                    }
                }
            }
            return
        }
        bridge.setPropertyDouble("speed", speed.toDouble())
    }

    fun setLoop(loop: Boolean) {
        if (!isInitialized) return
        _isLooping.value = loop
        if (usingNativeMediaPlayerFallback) {
            runCatching { nativeMediaPlayer?.isLooping = loop }
            return
        }
        bridge.setPropertyString("loop-file", if (loop) "inf" else "no")
    }

    fun setMute(mute: Boolean) {
        if (!isInitialized) return
        _isMuted.value = mute
        if (usingNativeMediaPlayerFallback) {
            runCatching {
                val vol = if (mute) 0f else 1f
                nativeMediaPlayer?.setVolume(vol, vol)
            }
            return
        }
        bridge.setPropertyString("mute", if (mute) "yes" else "no")
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        _aspectRatio.value = mode
        applyAspectRatio(mode)
    }

    fun cycleAspectRatio() {
        val next = when (_aspectRatio.value) {
            AspectRatioMode.FIT -> AspectRatioMode.FILL
            AspectRatioMode.FILL -> AspectRatioMode.ZOOM
            AspectRatioMode.ZOOM -> AspectRatioMode.FIT
        }
        setAspectRatio(next)
    }

    private fun applyAspectRatio(mode: AspectRatioMode) {
        if (!isInitialized || usingNativeMediaPlayerFallback || !isMpvBridgeInitialized) return
        when (mode) {
            AspectRatioMode.FIT -> {
                bridge.setPropertyDouble("panscan", 0.0)
                bridge.setPropertyString("video-aspect-override", "-1")
            }
            AspectRatioMode.FILL -> {
                bridge.setPropertyDouble("panscan", 0.0)
                if (surfaceWidth > 0 && surfaceHeight > 0) {
                    val ratio = surfaceWidth.toDouble() / surfaceHeight.toDouble()
                    bridge.setPropertyString("video-aspect-override", String.format(Locale.US, "%.4f", ratio))
                } else {
                    bridge.setPropertyString("video-aspect-override", "-1")
                }
            }
            AspectRatioMode.ZOOM -> {
                bridge.setPropertyDouble("panscan", 1.0)
                bridge.setPropertyString("video-aspect-override", "-1")
            }
        }
    }

    fun setDecoderMode(mode: DecoderPreference) {
        _selectedDecoderMode.value = mode
        autoFallbackStage = 0 // Reset auto fallback stage whenever mode is changed explicitly

        val (hwdecOption, label) = mapDecoderSetting(mode)
        _activeDecoderHardware.value = label

        if (isRealNativeBridge) {
            val shouldUseNative = (mode == DecoderPreference.AUTO || mode == DecoderPreference.HW)
            val path = currentFilePath
            if (!shouldUseNative && usingNativeMediaPlayerFallback && path != null) {
                // Switch live from Native MediaPlayer to libmpv with HW+ or SW
                pendingSeekAfterLoad = _positionSec.value
                fallbackFromNativeToMpv(path)
                return
            } else if (shouldUseNative && !usingNativeMediaPlayerFallback && path != null) {
                // Switch live from libmpv back to zero-copy Native HW MediaPlayer
                pendingSeekAfterLoad = _positionSec.value
                if (isMpvBridgeInitialized) {
                    runCatching {
                        bridge.removeObserver(eventObserver)
                        detachSurfaceInternal()
                        releaseScope.launch { runCatching { bridge.destroy() } }
                    }
                    isMpvBridgeInitialized = false
                }
                usingNativeMediaPlayerFallback = true
                _playbackSpeed.value = _playbackSpeed.value.coerceAtMost(maxSupportedSpeed)
                if (_isHoldSpeedActive.value) {
                    _activeHoldSpeed.value = _activeHoldSpeed.value.coerceAtMost(maxSupportedSpeed)
                }
                val holder = attachedSurfaceView?.holder?.takeIf { it.surface?.isValid == true }
                startNativeMediaPlayer(path, holder)
                return
            }
        }

        if (!usingNativeMediaPlayerFallback && isMpvBridgeInitialized) {
            bridge.setPropertyString("hwdec", hwdecOption)
        }
    }

    private fun mapDecoderSetting(mode: DecoderPreference): Pair<String, String> {
        return when (mode) {
            DecoderPreference.HW -> "mediacodec" to "HW (mediacodec)"
            DecoderPreference.HW_PLUS -> "mediacodec-copy" to "HW+ (mediacodec-copy)"
            DecoderPreference.SW -> "no" to "SW (software)"
            DecoderPreference.AUTO -> {
                when (autoFallbackStage) {
                    0 -> "mediacodec" to "HW (mediacodec)"
                    1 -> "mediacodec-copy" to "HW+ (mediacodec-copy) [Auto]"
                    else -> "no" to "SW (software) [Auto Fallback]"
                }
            }
        }
    }

    private fun handleHwdecCurrentChange(currentHwdec: String) {
        if (_selectedDecoderMode.value == DecoderPreference.AUTO && autoFallbackStage == 0) {
            if ((currentHwdec == "no" || currentHwdec.isBlank()) && _isPlaying.value && !_isBuffering.value) {
                triggerAutoFallback("hwdec-current fallback to software", reloadNeeded = false)
            }
        }
    }

    private fun checkFrameDropSpike(totalDropped: Long) {
        if (_selectedDecoderMode.value != DecoderPreference.AUTO || autoFallbackStage >= 2) return

        val now = System.currentTimeMillis()
        if (now - lastDropCheckTime > 3000L) {
            lastDropCheckTime = now
            lastDropCount = totalDropped
        } else {
            val spike = totalDropped - lastDropCount
            if (spike > 25) {
                lastDropCheckTime = now
                lastDropCount = totalDropped
                triggerAutoFallback("Dropped $spike frames within 3s", reloadNeeded = false)
            }
        }
    }

    /**
     * Executes automatic fallback: HW (mediacodec) -> HW+ (mediacodec-copy) -> SW (no)
     */
    fun triggerAutoFallback(reason: String, reloadNeeded: Boolean = false) {
        if (_selectedDecoderMode.value != DecoderPreference.AUTO || autoFallbackStage >= 2) return

        autoFallbackStage++
        val (nextHwdec, label) = mapDecoderSetting(DecoderPreference.AUTO)
        _activeDecoderHardware.value = label

        if (usingNativeMediaPlayerFallback) return

        val currentPos = _positionSec.value
        bridge.setPropertyString("hwdec", nextHwdec)

        if (reloadNeeded && currentFilePath != null) {
            pendingSeekAfterLoad = currentPos
            bridge.command("loadfile", currentFilePath!!)
        } else if (currentPos > 0.0) {
            bridge.command("seek", currentPos.toString(), "absolute")
        }
    }

    fun setAudioTrack(trackId: Int) {
        if (!isInitialized || usingNativeMediaPlayerFallback) return
        bridge.setPropertyString("aid", trackId.toString())
        refreshTracks()
    }

    fun setSubtitleTrack(trackId: Int?) {
        if (!isInitialized || usingNativeMediaPlayerFallback) return
        bridge.setPropertyString("sid", trackId?.toString() ?: "no")
        refreshTracks()
    }

    fun loadExternalSubtitle(externalSubPath: String) {
        if (!isInitialized || usingNativeMediaPlayerFallback) return
        bridge.command("sub-add", externalSubPath, "select")
        refreshTracks()
    }

    fun refreshTracks() {
        if (!isInitialized || usingNativeMediaPlayerFallback || !isMpvBridgeInitialized) return
        val count = bridge.getPropertyInt("track-list/count") ?: 0
        val audio = mutableListOf<TrackInfo>()
        val subs = mutableListOf<TrackInfo>()

        for (i in 0 until count) {
            val type = bridge.getPropertyString("track-list/$i/type") ?: continue
            val id = bridge.getPropertyInt("track-list/$i/id") ?: (i + 1)
            val title = bridge.getPropertyString("track-list/$i/title")
            val lang = bridge.getPropertyString("track-list/$i/lang")
            val selected = bridge.getPropertyBoolean("track-list/$i/selected") ?: false

            val displayName = when {
                !title.isNullOrBlank() -> title
                !lang.isNullOrBlank() -> "Track $id ($lang)"
                else -> "Track $id"
            }
            val info = TrackInfo(id = id, name = displayName, language = lang, isSelected = selected)
            when (type) {
                "audio" -> audio.add(info)
                "sub" -> subs.add(info)
            }
        }
        _audioTracks.value = audio
        _subtitleTracks.value = subs
    }

    private fun updateResolution() {
        if (videoWidth > 0 && videoHeight > 0) {
            _videoWidthFlow.value = videoWidth
            _videoHeightFlow.value = videoHeight
        }
    }

    fun release() {
        if (!isInitialized) return
        pollingJob?.cancel()
        controllerScope.cancel()
        attachedSurfaceView?.holder?.removeCallback(surfaceCallback)
        attachedSurfaceView = null

        val mpToRelease = nativeMediaPlayer
        val wasPrepared = isNativePlayerPrepared
        nativeMediaPlayer = null
        isNativePlayerPrepared = false
        pendingStartOnSurfaceReady = false
        usingNativeMediaPlayerFallback = false

        if (mpToRelease != null) {
            // Detach listeners/surface immediately, then stop/release asynchronously so UI navigation never stalls
            releaseMediaPlayerSafely(mpToRelease, wasPrepared = wasPrepared, isAsync = isRealNativeBridge)
        }

        if (isMpvBridgeInitialized) {
            runCatching {
                bridge.removeObserver(eventObserver)
                detachSurfaceInternal()
                if (isRealNativeBridge) {
                    releaseScope.launch {
                        runCatching { bridge.destroy() }
                    }
                } else {
                    bridge.destroy()
                }
            }
            isMpvBridgeInitialized = false
        }
        isInitialized = false
    }
}
