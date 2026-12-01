package com.vidflow.app.ui.player

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.preferences.DecoderPreference
import com.vidflow.app.data.preferences.PlayerOrientationPreference
import com.vidflow.app.data.preferences.UserPreferences
import com.vidflow.app.data.preferences.UserPreferencesRepository
import com.vidflow.app.data.repository.DownloadRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlayerUiState(
    val download: DownloadEntity? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val skipDurationSec: Int = 10,
    val defaultHoldSpeed: Float = 2.0f,
    val playerOrientation: PlayerOrientationPreference = PlayerOrientationPreference.AUTO_MEDIA
)

/**
 * In-memory launch cache so tapping a video card in [DownloadsScreen] provides the [DownloadEntity]
 * and its known video dimensions to [PlayerViewModel] and [PlayerScreen] synchronously on frame 0
 * (0ms Room DB wait and immediate orientation decision).
 */
object PlayerLaunchCache {
    @Volatile
    var preloadedDownload: DownloadEntity? = null

    private val dimensionsCache = java.util.concurrent.ConcurrentHashMap<Long, Pair<Int, Int>>()

    fun cacheDimensions(downloadId: Long, width: Int, height: Int) {
        if (downloadId > 0L && width > 0 && height > 0) {
            dimensionsCache[downloadId] = width to height
        }
    }

    fun getCachedDimensions(downloadId: Long): Pair<Int, Int>? = dimensionsCache[downloadId]
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val downloadRepository: DownloadRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    companion object {
        private val persistenceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    }

    val downloadId: Long = savedStateHandle.get<Long>("downloadId")
        ?: savedStateHandle.get<String>("downloadId")?.toLongOrNull()
        ?: 0L

    var playerController: MpvPlayerController = MpvPlayerController(context)
        internal set

    var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        internal set

    private var isTestInstance = false

    // Secondary constructor for JVM unit testing with a mock controller
    internal constructor(
        savedStateHandle: SavedStateHandle,
        downloadRepository: DownloadRepository,
        userPreferencesRepository: UserPreferencesRepository,
        context: Context,
        testController: MpvPlayerController
    ) : this(savedStateHandle, downloadRepository, userPreferencesRepository, context) {
        this.playerController = testController
        this.isTestInstance = true
    }

    private var currentPreferences: UserPreferences = userPreferencesRepository.getCachedInitialPreferences()
    private val initialCachedDownload: DownloadEntity? =
        PlayerLaunchCache.preloadedDownload?.takeIf { it.id == downloadId }

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            download = initialCachedDownload,
            isLoading = initialCachedDownload == null,
            skipDurationSec = currentPreferences.skipDuration.seconds,
            defaultHoldSpeed = currentPreferences.holdSpeed.speed,
            playerOrientation = currentPreferences.playerOrientation
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var hasLoadedVideo = false
    private var periodicSaveJob: Job? = null

    init {
        loadDownloadAndPreferences()
    }

    private fun startPlaybackForEntity(download: DownloadEntity) {
        if (hasLoadedVideo) return
        hasLoadedVideo = true
        val initialDecoder = download.decoderOverride?.let { overrideName ->
            runCatching { DecoderPreference.valueOf(overrideName) }.getOrNull()
        } ?: currentPreferences.decoder

        PlayerLaunchCache.getCachedDimensions(download.id)?.let { (w, h) ->
            playerController.setInitialVideoDimensions(w, h)
        }
        playerController.initialize(initialDecoder)
        if (download.durationMs > 0L) {
            playerController.setInitialDurationSec(download.durationMs / 1000.0)
        }
        val startSec = (download.lastPositionMs.toDouble() / 1000.0).coerceAtLeast(0.0)
        playerController.loadFile(download.filePath, startPositionSec = startSec)
        startPeriodicPositionSave()
    }

    private fun loadDownloadAndPreferences() {
        if (downloadId <= 0L) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "Invalid download ID") }
            return
        }

        // Start playback synchronously on frame 0 if preloaded in PlayerLaunchCache!
        initialCachedDownload?.let { cached ->
            startPlaybackForEntity(cached)
        }

        // Keep skip duration and hold speed updated in background without blocking player open
        viewModelScope.launch {
            userPreferencesRepository.userPreferencesFlow.collectLatest { prefs ->
                currentPreferences = prefs
                _uiState.update {
                    it.copy(
                        skipDurationSec = prefs.skipDuration.seconds,
                        defaultHoldSpeed = prefs.holdSpeed.speed,
                        playerOrientation = prefs.playerOrientation
                    )
                }
            }
        }

        // Direct Room observation for live updates (or fallback when not in PlayerLaunchCache)
        viewModelScope.launch {
            downloadRepository.getDownloadById(downloadId).collectLatest { download ->
                if (download != null) {
                    _uiState.update {
                        it.copy(
                            download = download,
                            isLoading = false
                        )
                    }
                    startPlaybackForEntity(download)
                } else if (initialCachedDownload == null) {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = "Video not found")
                    }
                }
            }
        }
    }

    private fun startPeriodicPositionSave() {
        periodicSaveJob?.cancel()
        periodicSaveJob = viewModelScope.launch {
            while (isActive) {
                delay(2000L)
                savePlaybackPosition()
            }
        }
    }

    /**
     * Persists last playback position and duration in milliseconds to Room database.
     */
    fun savePlaybackPosition() {
        val posMs = (playerController.positionSec.value * 1000).toLong()
        val durMs = (playerController.durationSec.value * 1000).toLong()
        if (downloadId > 0 && (posMs > 0 || durMs > 0)) {
            val targetScope = if (isTestInstance) viewModelScope else persistenceScope
            targetScope.launch(ioDispatcher) {
                downloadRepository.updatePlaybackPosition(downloadId, posMs, durMs)
            }
        }
    }

    /**
     * Updates decoder mode and persists per-video decoder override in Room.
     */
    fun setDecoderMode(mode: DecoderPreference) {
        playerController.setDecoderMode(mode)
        viewModelScope.launch(ioDispatcher) {
            downloadRepository.updateDecoderOverride(downloadId, mode.name)
        }
    }

    fun setPlayerOrientation(orientation: PlayerOrientationPreference) {
        viewModelScope.launch {
            userPreferencesRepository.setPlayerOrientation(orientation)
        }
    }

    fun onPauseOrStop() {
        savePlaybackPosition()
    }

    public override fun onCleared() {
        super.onCleared()
        if (PlayerLaunchCache.preloadedDownload?.id == downloadId) {
            PlayerLaunchCache.preloadedDownload = null
        }
        periodicSaveJob?.cancel()
        savePlaybackPosition()
        playerController.release()
    }
}
