package com.vidflow.app.ui.player

import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.local.DownloadStatus
import com.vidflow.app.data.preferences.DecoderPreference
import com.vidflow.app.data.preferences.HoldSpeedPreference
import com.vidflow.app.data.preferences.SkipDurationPreference
import com.vidflow.app.data.preferences.UserPreferences
import com.vidflow.app.data.preferences.UserPreferencesRepository
import com.vidflow.app.data.repository.DownloadRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import java.io.File

class FakeDownloadRepository : DownloadRepository {
    val downloads = mutableMapOf<Long, DownloadEntity>()
    var updatedPositionId: Long? = null
    var updatedPositionMs: Long? = null
    var updatedDurationMs: Long? = null
    var updatedDecoderOverride: String? = null

    override val allDownloads: Flow<List<DownloadEntity>> = flowOf(emptyList())
    override fun getDownloadById(id: Long): Flow<DownloadEntity?> = flowOf(downloads[id])
    override suspend fun enqueueDownload(url: String, fileName: String?, cookies: String?, referer: String?, userAgent: String?): Result<Long> = Result.success(1L)
    override suspend fun pauseDownload(id: Long) {}
    override suspend fun resumeDownload(id: Long) {}
    override suspend fun deleteDownload(id: Long, deleteLocalFile: Boolean) {}
    override suspend fun renameDownload(id: Long, newName: String): Result<Unit> = Result.success(Unit)
    override suspend fun updateProgress(id: Long, downloadedBytes: Long, totalBytes: Long) {}
    override suspend fun markCompleted(id: Long, filePath: String, totalBytes: Long) {}
    override suspend fun markFailed(id: Long) {}
    override suspend fun updateThumbnail(id: Long, thumbnailPath: String) {}
    override suspend fun updateStatus(id: Long, status: DownloadStatus) {}
    override suspend fun requeueInterrupted() {}
    override suspend fun clearStoredCookies() {}

    override suspend fun updatePlaybackPosition(id: Long, positionMs: Long, durationMs: Long) {
        updatedPositionId = id
        updatedPositionMs = positionMs
        updatedDurationMs = durationMs
    }

    override suspend fun updateDecoderOverride(id: Long, decoderOverride: String?) {
        updatedDecoderOverride = decoderOverride
    }
}

class FakeUserPreferencesRepository(
    context: Context,
    val preferencesFlow: MutableStateFlow<UserPreferences> = MutableStateFlow(UserPreferences())
) : UserPreferencesRepository(context) {
    override val userPreferencesFlow: Flow<UserPreferences>
        get() = preferencesFlow

    override fun getCachedInitialPreferences(): UserPreferences = preferencesFlow.value
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var downloadRepository: FakeDownloadRepository
    private lateinit var userPreferencesRepository: FakeUserPreferencesRepository
    private lateinit var fakeContext: Context
    private lateinit var fakeBridge: FakeMpvNativeBridge
    private lateinit var fakeController: MpvPlayerController

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)

        fakeContext = TestContext()
        fakeBridge = FakeMpvNativeBridge()
        fakeController = MpvPlayerController(fakeContext, fakeBridge)

        downloadRepository = FakeDownloadRepository()
        userPreferencesRepository = FakeUserPreferencesRepository(fakeContext)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads download by id, restores lastPositionMs, and applies global decoder`() = runTest(testDispatcher) {
        val testEntity = DownloadEntity(
            id = 42L,
            url = "https://example.com/video.mp4",
            fileName = "video.mp4",
            filePath = "/storage/video.mp4",
            lastPositionMs = 25000L,
            durationMs = 60000L,
            decoderOverride = null
        )
        downloadRepository.downloads[42L] = testEntity
        userPreferencesRepository.preferencesFlow.value = UserPreferences(
            decoder = DecoderPreference.HW,
            holdSpeed = HoldSpeedPreference.SPEED_4X,
            skipDuration = SkipDurationPreference.SKIP_15
        )

        val savedStateHandle = SavedStateHandle(mapOf("downloadId" to 42L))
        val viewModel = PlayerViewModel(
            savedStateHandle = savedStateHandle,
            downloadRepository = downloadRepository,
            userPreferencesRepository = userPreferencesRepository,
            context = fakeContext,
            testController = fakeController
        ).apply {
            ioDispatcher = testDispatcher
        }

        testScheduler.runCurrent()

        val uiState = viewModel.uiState.value
        assertFalse(uiState.isLoading)
        assertEquals(testEntity, uiState.download)
        assertEquals(15, uiState.skipDurationSec)
        assertEquals(4.0f, uiState.defaultHoldSpeed)

        // Global decoder HW applied
        assertEquals(DecoderPreference.HW, fakeController.selectedDecoderMode.value)

        // Loadfile called with filePath
        val loadCmd = fakeBridge.executedCommands.firstOrNull { it.firstOrNull() == "loadfile" }
        assertEquals(listOf("loadfile", "/storage/video.mp4"), loadCmd)

        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `per-video decoderOverride overrides global decoder preference`() = runTest(testDispatcher) {
        val testEntity = DownloadEntity(
            id = 99L,
            url = "https://example.com/movie.mkv",
            fileName = "movie.mkv",
            filePath = "/storage/movie.mkv",
            lastPositionMs = 0L,
            durationMs = 120000L,
            decoderOverride = "SW" // Per-video override SW
        )
        downloadRepository.downloads[99L] = testEntity
        userPreferencesRepository.preferencesFlow.value = UserPreferences(
            decoder = DecoderPreference.AUTO // Global is AUTO
        )

        val savedStateHandle = SavedStateHandle(mapOf("downloadId" to 99L))
        val viewModel = PlayerViewModel(
            savedStateHandle = savedStateHandle,
            downloadRepository = downloadRepository,
            userPreferencesRepository = userPreferencesRepository,
            context = fakeContext,
            testController = fakeController
        ).apply {
            ioDispatcher = testDispatcher
        }

        testScheduler.runCurrent()

        // Per-video override SW applied
        assertEquals(DecoderPreference.SW, fakeController.selectedDecoderMode.value)

        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `savePlaybackPosition updates database with current position and duration`() = runTest(testDispatcher) {
        val testEntity = DownloadEntity(
            id = 10L,
            url = "https://example.com/clip.mp4",
            fileName = "clip.mp4",
            filePath = "/storage/clip.mp4"
        )
        downloadRepository.downloads[10L] = testEntity

        val savedStateHandle = SavedStateHandle(mapOf("downloadId" to 10L))
        val viewModel = PlayerViewModel(
            savedStateHandle = savedStateHandle,
            downloadRepository = downloadRepository,
            userPreferencesRepository = userPreferencesRepository,
            context = fakeContext,
            testController = fakeController
        ).apply {
            ioDispatcher = testDispatcher
        }

        testScheduler.runCurrent()

        // Simulate position progression in player
        fakeBridge.notifyProperty("time-pos", 35.5)
        fakeBridge.notifyProperty("duration", 100.0)

        viewModel.savePlaybackPosition()
        testScheduler.runCurrent()

        assertEquals(10L, downloadRepository.updatedPositionId)
        assertEquals(35500L, downloadRepository.updatedPositionMs)
        assertEquals(100000L, downloadRepository.updatedDurationMs)

        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `setDecoderMode updates player and persists decoder override`() = runTest(testDispatcher) {
        val testEntity = DownloadEntity(
            id = 15L,
            url = "https://example.com/test.mp4",
            fileName = "test.mp4",
            filePath = "/storage/test.mp4"
        )
        downloadRepository.downloads[15L] = testEntity

        val savedStateHandle = SavedStateHandle(mapOf("downloadId" to 15L))
        val viewModel = PlayerViewModel(
            savedStateHandle = savedStateHandle,
            downloadRepository = downloadRepository,
            userPreferencesRepository = userPreferencesRepository,
            context = fakeContext,
            testController = fakeController
        ).apply {
            ioDispatcher = testDispatcher
        }

        testScheduler.runCurrent()

        viewModel.setDecoderMode(DecoderPreference.HW_PLUS)
        testScheduler.runCurrent()

        assertEquals(DecoderPreference.HW_PLUS, fakeController.selectedDecoderMode.value)
        assertEquals("HW_PLUS", downloadRepository.updatedDecoderOverride)

        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `frame-0 PlayerLaunchCache launch honors cached decoder, holdSpeed, and skipDuration immediately`() = runTest(testDispatcher) {
        val testEntity = DownloadEntity(
            id = 77L,
            url = "https://example.com/cached.mp4",
            fileName = "cached.mp4",
            filePath = "/storage/cached.mp4",
            lastPositionMs = 5000L,
            durationMs = 90000L,
            decoderOverride = null
        )
        downloadRepository.downloads[77L] = testEntity
        userPreferencesRepository.preferencesFlow.value = UserPreferences(
            decoder = DecoderPreference.HW_PLUS,
            holdSpeed = HoldSpeedPreference.SPEED_8X,
            skipDuration = SkipDurationPreference.SKIP_30
        )

        PlayerLaunchCache.preloadedDownload = testEntity
        val viewModel: PlayerViewModel
        try {
            viewModel = PlayerViewModel(
                savedStateHandle = SavedStateHandle(mapOf("downloadId" to 77L)),
                downloadRepository = downloadRepository,
                userPreferencesRepository = userPreferencesRepository,
                context = fakeContext,
                testController = fakeController
            ).apply {
                ioDispatcher = testDispatcher
            }
        } finally {
            PlayerLaunchCache.preloadedDownload = null
        }

        // Assert synchronously BEFORE advancing coroutines (frame 0)
        assertEquals(DecoderPreference.HW_PLUS, fakeController.selectedDecoderMode.value)
        assertEquals(30, viewModel.uiState.value.skipDurationSec)
        assertEquals(8.0f, viewModel.uiState.value.defaultHoldSpeed)

        viewModel.viewModelScope.cancel()
    }
}
