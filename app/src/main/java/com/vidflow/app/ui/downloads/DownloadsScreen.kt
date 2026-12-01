package com.vidflow.app.ui.downloads

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.ThumbnailUtils
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.vidflow.app.data.local.DownloadEntity
import com.vidflow.app.data.local.DownloadStatus
import com.vidflow.app.ui.components.VidFlowIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.Locale
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FloatingActionButtonDefaults
import com.vidflow.app.ui.theme.AppShapes
import com.vidflow.app.ui.theme.Springs
import com.vidflow.app.ui.theme.Easings
import com.vidflow.app.ui.theme.Durations
import coil.request.ImageRequest
import com.vidflow.app.ui.components.pressScale
import com.vidflow.app.ui.theme.PressScale
import com.vidflow.app.ui.theme.Sizes
import com.vidflow.app.ui.theme.Spacing
import com.vidflow.app.ui.theme.TabularNumbers
import com.vidflow.app.ui.theme.VidFlowTheme

/**
 * Stateful downloads screen overload delegating to stateless [DownloadsScreenContent].
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    modifier: Modifier = Modifier,
    onPlayVideo: ((DownloadEntity) -> Unit)? = null
) {
    val uiState by viewModel.uiState.collectAsState()

    DownloadsScreenContent(
        uiState = uiState,
        onToggleSearch = { viewModel.setSearchActive(!uiState.isSearchActive) },
        onSearchQueryChange = { viewModel.setSearchQuery(it) },
        onSortOptionSelected = { viewModel.setSortOption(it) },
        onViewModeSelected = { viewModel.setViewMode(it) },
        onAddDownload = { url -> viewModel.addDownload(url) },
        onPause = { viewModel.pauseDownload(it) },
        onResume = { viewModel.resumeDownload(it) },
        onDelete = { viewModel.deleteDownload(it) },
        onRename = { id, newName -> viewModel.renameDownload(id, newName) },
        onClearError = { viewModel.clearError() },
        onUpdateThumbnail = { download, timeMs, capturedBitmap, onDone ->
            viewModel.updateVideoThumbnailFromFrame(download, timeMs, capturedBitmap, onDone)
        },
        initialListScrollIndex = viewModel.savedListScrollIndex,
        initialListScrollOffset = viewModel.savedListScrollOffset,
        initialGridScrollIndex = viewModel.savedGridScrollIndex,
        initialGridScrollOffset = viewModel.savedGridScrollOffset,
        onSaveScrollPosition = viewModel::saveScrollPosition,
        modifier = modifier,
        onPlayVideo = onPlayVideo
    )
}

/**
 * Reusable animated linear gradient shimmer brush for preloading / skeleton states.
 */
@Composable
fun rememberShimmerBrush(): Brush {
    val shimmerColors = listOf(
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    )
    val transition = rememberInfiniteTransition(label = "shimmerTransition")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTranslation"
    )
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(translateAnim - 500f, translateAnim - 500f),
        end = Offset(translateAnim, translateAnim)
    )
}

/**
 * Stateless downloads screen composable with state hoisting for all events and data.
 * Supports:
 * - 3 View Modes: Large YouTube cards, 2-column tiles, compact horizontal list
 * - Apple-styled Sort & View Mode switcher popups with checkmarks
 * - Full skeleton shimmer loading for initial load and decoding placeholders
 * - Auto + Manual frame thumbnail picker from the 3-dot bottom sheet
 * - Floating action button aligned to bottom-right (matching browser screen)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreenContent(
    uiState: DownloadsUiState,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortOptionSelected: (DownloadSortOption) -> Unit,
    onAddDownload: (String) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier,
    onViewModeSelected: (DownloadViewMode) -> Unit = {},
    onUpdateThumbnail: (DownloadEntity, Long, Bitmap?, () -> Unit) -> Unit = { _, _, _, _ -> },
    initialListScrollIndex: Int = 0,
    initialListScrollOffset: Int = 0,
    initialGridScrollIndex: Int = 0,
    initialGridScrollOffset: Int = 0,
    onSaveScrollPosition: (Int, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    onPlayVideo: ((DownloadEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialListScrollIndex,
        initialFirstVisibleItemScrollOffset = initialListScrollOffset
    )
    val lazyGridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialGridScrollIndex,
        initialFirstVisibleItemScrollOffset = initialGridScrollOffset
    )
    val reduceMotion = VidFlowTheme.reduceMotion
    val staticPlaceholderBrush = SolidColor(MaterialTheme.colorScheme.surfaceContainer)
    val shimmerBrush = if (uiState.isInitialLoading) rememberShimmerBrush() else staticPlaceholderBrush

    val currentOnSaveScrollPosition by rememberUpdatedState(onSaveScrollPosition)
    val handlePlayVideo: ((DownloadEntity) -> Unit)? = remember(onPlayVideo, lazyListState, lazyGridState) {
        onPlayVideo?.let { playCallback ->
            { download ->
                currentOnSaveScrollPosition(
                    lazyListState.firstVisibleItemIndex,
                    lazyListState.firstVisibleItemScrollOffset,
                    lazyGridState.firstVisibleItemIndex,
                    lazyGridState.firstVisibleItemScrollOffset
                )
                playCallback(download)
            }
        }
    }

    LaunchedEffect(lazyListState.isScrollInProgress, lazyGridState.isScrollInProgress) {
        if (!lazyListState.isScrollInProgress && !lazyGridState.isScrollInProgress) {
            currentOnSaveScrollPosition(
                lazyListState.firstVisibleItemIndex,
                lazyListState.firstVisibleItemScrollOffset,
                lazyGridState.firstVisibleItemIndex,
                lazyGridState.firstVisibleItemScrollOffset
            )
        }
    }

    DisposableEffect(lazyListState, lazyGridState) {
        onDispose {
            currentOnSaveScrollPosition(
                lazyListState.firstVisibleItemIndex,
                lazyListState.firstVisibleItemScrollOffset,
                lazyGridState.firstVisibleItemIndex,
                lazyGridState.firstVisibleItemScrollOffset
            )
        }
    }

    var showAddDialog by remember { mutableStateOf(false) }
    var itemToRename by remember { mutableStateOf<DownloadEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<DownloadEntity?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    var itemForThreeDotMenu by remember { mutableStateOf<DownloadEntity?>(null) }
    var itemForThumbnailPicker by remember { mutableStateOf<DownloadEntity?>(null) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }

    var isSpotifySearchRevealed by remember { mutableStateOf(false) }
    var isUserDraggingSearch by remember { mutableStateOf(false) }
    var searchRevealHeightPx by remember { mutableFloatStateOf(0f) }
    var lastNestedScrollTime by remember { mutableLongStateOf(0L) }

    val density = LocalDensity.current
    val maxSearchHeight = 52.dp
    val maxSearchHeightPx = with(density) { maxSearchHeight.toPx() }

    var lastAppliedSort by remember {
        mutableStateOf(uiState.sortOption to uiState.isSortAscending)
    }

    // Auto-scroll to top ONLY when sorting option or direction actually changes
    LaunchedEffect(uiState.sortOption, uiState.isSortAscending) {
        val currentSort = uiState.sortOption to uiState.isSortAscending
        if (lastAppliedSort != currentSort) {
            lastAppliedSort = currentSort
            if (uiState.downloads.isNotEmpty()) {
                lazyListState.scrollToItem(0)
                lazyGridState.scrollToItem(0)
            }
        }
    }

    // Clear selected IDs and delete confirmation targets that are no longer present in downloads
    LaunchedEffect(uiState.downloads) {
        val currentIds = uiState.downloads.map { it.id }.toSet()
        if (selectedIds.any { it !in currentIds }) {
            selectedIds = selectedIds.intersect(currentIds)
        }
        if (selectedIds.isEmpty()) {
            showBatchDeleteConfirm = false
        }
        if (itemToDelete != null && itemToDelete?.id !in currentIds) {
            itemToDelete = null
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { error ->
            snackbarHostState.showSnackbar(error)
            onClearError()
        }
    }

    val currentViewMode by rememberUpdatedState(uiState.viewMode)
    val currentDownloadsEmpty by rememberUpdatedState(uiState.downloads.isEmpty())
    val currentSearchQuery by rememberUpdatedState(uiState.searchQuery)

    fun checkIsAtTop(): Boolean {
        if (currentDownloadsEmpty) return true
        return when (currentViewMode) {
            DownloadViewMode.GRID_2 -> lazyGridState.firstVisibleItemIndex == 0 && lazyGridState.firstVisibleItemScrollOffset == 0
            else -> lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset == 0
        }
    }

    val searchPullNestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && searchRevealHeightPx > 0f && currentSearchQuery.isEmpty()) {
                    isUserDraggingSearch = true
                    lastNestedScrollTime = System.currentTimeMillis()
                    val delta = (available.y * 0.85f).coerceAtLeast(-searchRevealHeightPx)
                    searchRevealHeightPx = (searchRevealHeightPx + delta).coerceIn(0f, maxSearchHeightPx)
                    if (searchRevealHeightPx <= 1f) {
                        isSpotifySearchRevealed = false
                        searchRevealHeightPx = 0f
                    }
                    return Offset(0f, available.y) // consume upward scroll to collapse search bar first
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && checkIsAtTop()) {
                    isUserDraggingSearch = true
                    lastNestedScrollTime = System.currentTimeMillis()
                    val dampedDelta = available.y * 0.55f // responsive 1:1 pull-down resistance
                    searchRevealHeightPx = (searchRevealHeightPx + dampedDelta).coerceIn(0f, maxSearchHeightPx)
                    if (searchRevealHeightPx >= maxSearchHeightPx * 0.65f) {
                        isSpotifySearchRevealed = true
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                isUserDraggingSearch = false
                if (searchRevealHeightPx >= maxSearchHeightPx * 0.5f || isSpotifySearchRevealed || currentSearchQuery.isNotEmpty()) {
                    isSpotifySearchRevealed = true
                    searchRevealHeightPx = maxSearchHeightPx
                } else {
                    isSpotifySearchRevealed = false
                    searchRevealHeightPx = 0f
                }
                return Velocity.Zero
            }
        }
    }

    val snappedSearchHeightPx by animateFloatAsState(
        targetValue = if (isSpotifySearchRevealed || uiState.searchQuery.isNotEmpty()) maxSearchHeightPx else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "searchHeight"
    )
    val animatedSearchHeightPx = if (isUserDraggingSearch) {
        searchRevealHeightPx
    } else {
        snappedSearchHeightPx
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .nestedScroll(searchPullNestedScrollConnection)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                // Finger released: snap open or closed
                                isUserDraggingSearch = false
                                if (System.currentTimeMillis() - lastNestedScrollTime >= 100L) {
                                    if (searchRevealHeightPx >= maxSearchHeightPx * 0.5f || isSpotifySearchRevealed || currentSearchQuery.isNotEmpty()) {
                                        isSpotifySearchRevealed = true
                                        searchRevealHeightPx = maxSearchHeightPx
                                    } else {
                                        isSpotifySearchRevealed = false
                                        searchRevealHeightPx = 0f
                                    }
                                }
                                break
                            }
                            val dy = change.position.y - change.previousPosition.y
                            val dx = change.position.x - change.previousPosition.x
                            if (kotlin.math.abs(dy) > kotlin.math.abs(dx) && System.currentTimeMillis() - lastNestedScrollTime >= 100L) {
                                if (checkIsAtTop() && dy > 0f) {
                                    isUserDraggingSearch = true
                                    val dampedDelta = dy * 0.55f
                                    searchRevealHeightPx = (searchRevealHeightPx + dampedDelta).coerceIn(0f, maxSearchHeightPx)
                                    if (searchRevealHeightPx >= maxSearchHeightPx * 0.65f) {
                                        isSpotifySearchRevealed = true
                                    }
                                } else if (dy < 0f && searchRevealHeightPx > 0f && currentSearchQuery.isEmpty()) {
                                    isUserDraggingSearch = true
                                    val delta = (dy * 0.85f).coerceAtLeast(-searchRevealHeightPx)
                                    searchRevealHeightPx = (searchRevealHeightPx + delta).coerceIn(0f, maxSearchHeightPx)
                                    if (searchRevealHeightPx <= 1f) {
                                        isSpotifySearchRevealed = false
                                        searchRevealHeightPx = 0f
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            // Header Bar or Contextual Top Bar for multi-select
            AnimatedContent(
                targetState = selectedIds.isNotEmpty(),
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                            fadeOut(tween(Durations.short2, easing = Easings.standard))
                    } else {
                        (fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                            slideInVertically(tween(Durations.short4, easing = Easings.emphasizedDecelerate)) {
                                if (targetState) -it / 4 else it / 4
                            }) togetherWith
                            fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate))
                    }
                },
                label = "downloadsTopBar"
            ) { isSelectionActive ->
                if (isSelectionActive) {
                    ContextualSelectionTopBar(
                        selectedCount = selectedIds.size,
                        totalCount = uiState.downloads.size,
                        onSelectAll = {
                            selectedIds = if (selectedIds.size == uiState.downloads.size) {
                                emptySet()
                            } else {
                                uiState.downloads.map { it.id }.toSet()
                            }
                        },
                        onDeleteSelected = {
                            showBatchDeleteConfirm = true
                        },
                        onClose = { selectedIds = emptySet() }
                    )
                } else {
                    HeaderSection(
                        currentSortOption = uiState.sortOption,
                        isSortAscending = uiState.isSortAscending,
                        currentViewMode = uiState.viewMode,
                        onSortOptionSelected = onSortOptionSelected,
                        onViewModeSelected = onViewModeSelected
                    )
                }
            }

            // Spotify-Style Minimalist Single-Line Search Bar (revealed on pull-down or active query)
            if (animatedSearchHeightPx > 1f && selectedIds.isEmpty()) {
                val searchBorderColor by animateColorAsState(
                    targetValue = if (uiState.searchQuery.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                    label = "searchBorderColor"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { animatedSearchHeightPx.toDp() })
                        .clipToBounds()
                        .alpha((animatedSearchHeightPx / maxSearchHeightPx).coerceIn(0f, 1f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.screen, vertical = Spacing.s8)
                    ) {
                        // Pill search field — same style as the browser address bar (§6.4)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(Sizes.field)
                                .clip(AppShapes.full)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .then(
                                    if (searchBorderColor.alpha > 0.01f) {
                                        Modifier.border(1.5.dp, searchBorderColor, AppShapes.full)
                                    } else {
                                        Modifier
                                    }
                                )
                                .padding(start = Spacing.s16, end = Spacing.s4),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(Sizes.iconSmall)
                            )
                            Spacer(modifier = Modifier.width(Spacing.s8))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (uiState.searchQuery.isEmpty()) {
                                    Text(
                                        text = "Find video by Name or URL",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = VidFlowTheme.colors.textTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = uiState.searchQuery,
                                    onValueChange = { query ->
                                        if (!uiState.isSearchActive) {
                                            onToggleSearch()
                                        }
                                        onSearchQueryChange(query)
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onBackground
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = uiState.searchQuery.isNotEmpty(),
                                enter = if (reduceMotion) {
                                    fadeIn(tween(Durations.short2, easing = Easings.standard))
                                } else {
                                    fadeIn(tween(Durations.short2, easing = Easings.emphasizedDecelerate)) +
                                        scaleIn(initialScale = 0.75f, animationSpec = Springs.snappy())
                                },
                                exit = if (reduceMotion) {
                                    fadeOut(tween(Durations.short2, easing = Easings.standard))
                                } else {
                                    fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate)) +
                                        scaleOut(
                                            targetScale = 0.75f,
                                            animationSpec = tween(Durations.short2, easing = Easings.emphasizedAccelerate)
                                        )
                                }
                            ) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.size(Sizes.touchTarget - Spacing.s8)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Clear",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(Sizes.iconSmall)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Main Content Area (Skeleton Shimmer, Empty State, or Selected View Mode)
            if (uiState.isInitialLoading) {
                DownloadsSkeletonList(
                    viewMode = uiState.viewMode,
                    shimmerBrush = shimmerBrush,
                    modifier = Modifier.weight(1f)
                )
            } else if (uiState.downloads.isEmpty()) {
                EmptyDownloadsView(
                    isSearchActive = uiState.searchQuery.isNotBlank(),
                    onAddClick = { showAddDialog = true },
                    modifier = Modifier.weight(1f)
                )
            } else {
                when (uiState.viewMode) {
                    DownloadViewMode.LARGE -> {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 10.dp,
                                bottom = 100.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.cardGap)
                        ) {
                            items(
                                items = uiState.downloads,
                                key = { it.id }
                            ) { item ->
                                val isSelected = item.id in selectedIds
                                val isSelectionMode = selectedIds.isNotEmpty()

                                val itemFadeMs = if (reduceMotion) Durations.short3 else Durations.short4
                                Box(
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(itemFadeMs, easing = Easings.standard),
                                        placementSpec = if (reduceMotion) null else Springs.smooth(),
                                        fadeOutSpec = tween(itemFadeMs, easing = Easings.standard)
                                    )
                                ) {
                                    DownloadItemCard(
                                        download = item,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        shimmerBrush = shimmerBrush,
                                        onToggleSelect = {
                                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                        },
                                        onPause = { onPause(item.id) },
                                        onResume = { onResume(item.id) },
                                        onOpenMoreMenu = { itemForThreeDotMenu = item },
                                        onPlayVideo = handlePlayVideo
                                    )
                                }
                            }
                        }
                    }
                    DownloadViewMode.GRID_2 -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = lazyGridState,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 10.dp,
                                bottom = 100.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
                            verticalArrangement = Arrangement.spacedBy(Spacing.s16)
                        ) {
                            items(
                                items = uiState.downloads,
                                key = { it.id }
                            ) { item ->
                                val isSelected = item.id in selectedIds
                                val isSelectionMode = selectedIds.isNotEmpty()

                                val itemFadeMs = if (reduceMotion) Durations.short3 else Durations.short4
                                Box(
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(itemFadeMs, easing = Easings.standard),
                                        placementSpec = if (reduceMotion) null else Springs.smooth(),
                                        fadeOutSpec = tween(itemFadeMs, easing = Easings.standard)
                                    )
                                ) {
                                    DownloadGridItemCard(
                                        download = item,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        shimmerBrush = shimmerBrush,
                                        onToggleSelect = {
                                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                        },
                                        onPause = { onPause(item.id) },
                                        onResume = { onResume(item.id) },
                                        onOpenMoreMenu = { itemForThreeDotMenu = item },
                                        onPlayVideo = handlePlayVideo
                                    )
                                }
                            }
                        }
                    }
                    DownloadViewMode.LIST -> {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 10.dp,
                                bottom = 100.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(Spacing.s12)
                        ) {
                            items(
                                items = uiState.downloads,
                                key = { it.id }
                            ) { item ->
                                val isSelected = item.id in selectedIds
                                val isSelectionMode = selectedIds.isNotEmpty()

                                val itemFadeMs = if (reduceMotion) Durations.short3 else Durations.short4
                                Box(
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(itemFadeMs, easing = Easings.standard),
                                        placementSpec = if (reduceMotion) null else Springs.smooth(),
                                        fadeOutSpec = tween(itemFadeMs, easing = Easings.standard)
                                    )
                                ) {
                                    DownloadListItemCard(
                                        download = item,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        shimmerBrush = shimmerBrush,
                                        onToggleSelect = {
                                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                        },
                                        onPause = { onPause(item.id) },
                                        onResume = { onResume(item.id) },
                                        onOpenMoreMenu = { itemForThreeDotMenu = item },
                                        onPlayVideo = handlePlayVideo
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Action Button (+ Add Download): Aligned bottom right matching BrowserScreen
        androidx.compose.animation.AnimatedVisibility(
            visible = selectedIds.isEmpty(),
            enter = if (reduceMotion) {
                fadeIn(tween(Durations.short3, easing = Easings.standard))
            } else {
                fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                    scaleIn(initialScale = 0.8f, animationSpec = Springs.gentle(reduceMotion = false))
            },
            exit = if (reduceMotion) {
                fadeOut(tween(Durations.short2, easing = Easings.standard))
            } else {
                fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate)) +
                    scaleOut(
                        targetScale = 0.8f,
                        animationSpec = tween(Durations.short2, easing = Easings.emphasizedAccelerate)
                    )
            },
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow,
                    pressedElevation = if (VidFlowTheme.colors.isDark) 0.dp else Sizes.floatingShadow
                ),
                shape = AppShapes.full,
                modifier = Modifier
                    .padding(end = Spacing.screen, bottom = Spacing.s16)
                    .size(Sizes.fab)
                    .pressScale(PressScale.button)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Download",
                    modifier = Modifier.size(Sizes.icon)
                )
            }
        }

        // Snackbar Host
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
        )

        // Three-Dot Bottom Sheet Menu (Edit Title, Choose Thumbnail, Share, Delete)
        itemForThreeDotMenu?.let { menuDownload ->
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { itemForThreeDotMenu = null },
                sheetState = sheetState,
                shape = AppShapes.sheet,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                scrimColor = Color.Black.copy(alpha = if (VidFlowTheme.colors.isDark) 0.6f else 0.4f),
                dragHandle = {
                    Box(
                        modifier = Modifier
                            .padding(top = Spacing.s12, bottom = Spacing.s8)
                            .size(width = Sizes.dragHandleWidth, height = Sizes.dragHandleHeight)
                            .clip(AppShapes.full)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp)
                ) {
                    // Header with video filename
                    Text(
                        text = menuDownload.fileName.substringBeforeLast('.'),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )

                    // 1. Edit (Rename)
                    YouTubeThreeDotMenuRow(
                        icon = Icons.Default.Edit,
                        label = "Edit title",
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = {
                            itemForThreeDotMenu = null
                            itemToRename = menuDownload
                        }
                    )

                    // 2. Choose Thumbnail from Video Frame (for completed downloads)
                    if (menuDownload.status == DownloadStatus.COMPLETED && File(menuDownload.filePath).exists()) {
                        YouTubeThreeDotMenuRow(
                            icon = Icons.Default.Image,
                            label = "Choose thumbnail",
                            tint = MaterialTheme.colorScheme.onSurface,
                            onClick = {
                                itemForThreeDotMenu = null
                                itemForThumbnailPicker = menuDownload
                            }
                        )
                    }

                    // 3. Share
                    YouTubeThreeDotMenuRow(
                        icon = Icons.Default.Share,
                        label = "Share",
                        tint = MaterialTheme.colorScheme.onSurface,
                        onClick = {
                            itemForThreeDotMenu = null
                            shareDownload(context, menuDownload)
                        }
                    )

                    // 4. Delete
                    YouTubeThreeDotMenuRow(
                        icon = Icons.Default.Delete,
                        label = "Delete",
                        tint = MaterialTheme.colorScheme.error,
                        onClick = {
                            itemForThreeDotMenu = null
                            itemToDelete = menuDownload
                        }
                    )
                }
            }
        }

        // Add URL Dialog
        if (showAddDialog) {
            AddDownloadDialog(
                onDismiss = { showAddDialog = false },
                onConfirm = { url ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onAddDownload(url)
                    showAddDialog = false
                }
            )
        }

        // Rename Dialog
        itemToRename?.let { download ->
            RenameDownloadDialog(
                download = download,
                onDismiss = { itemToRename = null },
                onConfirm = { newName ->
                    onRename(download.id, newName)
                    itemToRename = null
                }
            )
        }

        // Choose Video Frame Thumbnail Dialog
        itemForThumbnailPicker?.let { download ->
            ChooseThumbnailDialog(
                download = download,
                onDismiss = { itemForThumbnailPicker = null },
                onSave = { timeMs, capturedBitmap ->
                    onUpdateThumbnail(download, timeMs, capturedBitmap) {
                        itemForThumbnailPicker = null
                    }
                }
            )
        }

        // Single-Item Delete Confirmation Dialog
        itemToDelete?.let { download ->
            val displayTitle = download.fileName.substringBeforeLast('.').ifBlank { download.fileName }
            DeleteConfirmationDialog(
                title = "Delete Video?",
                message = "Are you sure you want to delete \"$displayTitle\"? This will permanently remove the file from your device.",
                onDismiss = { itemToDelete = null },
                onConfirm = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDelete(download.id)
                    itemToDelete = null
                }
            )
        }

        // Batch Delete Confirmation Dialog
        if (showBatchDeleteConfirm && selectedIds.isNotEmpty()) {
            val selectedCount = selectedIds.size
            val (title, message) = if (selectedCount == 1) {
                val singleDownload = uiState.downloads.firstOrNull { it.id in selectedIds }
                val displayTitle = singleDownload?.fileName
                    ?.substringBeforeLast('.')
                    ?.ifBlank { singleDownload.fileName }
                    ?: "this video"
                "Delete Video?" to "Are you sure you want to delete \"$displayTitle\"? This will permanently remove the file from your device."
            } else {
                "Delete $selectedCount Videos?" to "Are you sure you want to delete $selectedCount selected videos? This will permanently remove them from your device."
            }
            DeleteConfirmationDialog(
                title = title,
                message = message,
                onDismiss = { showBatchDeleteConfirm = false },
                onConfirm = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val idsToDelete = selectedIds.toList()
                    selectedIds = emptySet()
                    showBatchDeleteConfirm = false
                    idsToDelete.forEach { onDelete(it) }
                }
            )
        }
    }
}

/**
 * Skeleton shimmer loading representation for all 3 view modes.
 */
@Composable
private fun DownloadsSkeletonList(
    viewMode: DownloadViewMode,
    shimmerBrush: Brush,
    modifier: Modifier = Modifier
) {
    when (viewMode) {
        DownloadViewMode.LARGE -> {
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.cardGap)
            ) {
                items(4) {
                    Card(
                        shape = AppShapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .background(shimmerBrush)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.85f)
                                            .height(14.dp)
                                            .clip(AppShapes.extraSmall)
                                            .background(shimmerBrush)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.50f)
                                            .height(10.dp)
                                            .clip(AppShapes.extraSmall)
                                            .background(shimmerBrush)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        DownloadViewMode.GRID_2 -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = modifier,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 100.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s12),
                verticalArrangement = Arrangement.spacedBy(Spacing.s16)
            ) {
                items(6) {
                    Card(
                        shape = AppShapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .background(shimmerBrush)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height(12.dp)
                                    .clip(AppShapes.extraSmall)
                                    .padding(horizontal = 8.dp)
                                    .background(shimmerBrush)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(9.dp)
                                    .clip(AppShapes.extraSmall)
                                    .padding(horizontal = 8.dp)
                                    .background(shimmerBrush)
                            )
                        }
                    }
                }
            }
        }
        DownloadViewMode.LIST -> {
            LazyColumn(
                modifier = modifier,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.s12)
            ) {
                items(6) {
                    Card(
                        shape = AppShapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(128.dp)
                                    .height(72.dp)
                                    .clip(AppShapes.medium)
                                    .background(shimmerBrush)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.85f)
                                        .height(14.dp)
                                        .clip(AppShapes.extraSmall)
                                        .background(shimmerBrush)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.50f)
                                        .height(10.dp)
                                        .clip(AppShapes.extraSmall)
                                        .background(shimmerBrush)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeThreeDotMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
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
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(Spacing.s16))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}

@Composable
private fun HeaderSection(
    currentSortOption: DownloadSortOption,
    isSortAscending: Boolean,
    currentViewMode: DownloadViewMode,
    onSortOptionSelected: (DownloadSortOption) -> Unit,
    onViewModeSelected: (DownloadViewMode) -> Unit
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var showViewModeMenu by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            .height(48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Downloads",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Sort Options",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(22.dp)
                    )
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.width(185.dp),
                    shape = AppShapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    DownloadSortOption.entries.forEach { option ->
                        val isSelected = option == currentSortOption
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.displayName,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            },
                            trailingIcon = {
                                Box(
                                    modifier = Modifier.size(20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = if (isSortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                                            contentDescription = if (isSortAscending) "Ascending" else "Descending",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                onSortOptionSelected(option)
                                showSortMenu = false
                            }
                        )
                    }
                }
            }

            Box {
                IconButton(onClick = { showViewModeMenu = true }) {
                    Crossfade(
                        targetState = currentViewMode,
                        animationSpec = tween(Durations.short3, easing = Easings.standard),
                        label = "viewModeIcon"
                    ) { mode ->
                        val viewModeIcon = when (mode) {
                            DownloadViewMode.LARGE -> Icons.Default.ViewAgenda
                            DownloadViewMode.GRID_2 -> Icons.Default.GridView
                            DownloadViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                        }
                        Icon(
                            imageVector = viewModeIcon,
                            contentDescription = "View Mode: ${mode.label}",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showViewModeMenu,
                    onDismissRequest = { showViewModeMenu = false },
                    modifier = Modifier.width(185.dp),
                    shape = AppShapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    DownloadViewMode.entries.forEach { mode ->
                        val isSelected = mode == currentViewMode
                        val modeIcon = when (mode) {
                            DownloadViewMode.LARGE -> Icons.Default.ViewAgenda
                            DownloadViewMode.GRID_2 -> Icons.Default.GridView
                            DownloadViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                        }
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = modeIcon,
                                    contentDescription = null,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            text = {
                                Text(
                                    text = mode.label,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            },
                            trailingIcon = {
                                Box(
                                    modifier = Modifier.size(20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                onViewModeSelected(mode)
                                showViewModeMenu = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextualSelectionTopBar(
    selectedCount: Int,
    totalCount: Int,
    onSelectAll: () -> Unit,
    onDeleteSelected: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            .height(48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close selection",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "$selectedCount selected",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onSelectAll) {
                Text(
                    text = if (selectedCount == totalCount) "Deselect All" else "Select All",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(onClick = onDeleteSelected) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete Selected",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun EmptyDownloadsView(
    isSearchActive: Boolean,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = VidFlowIcons.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = if (isSearchActive) "No Matching Downloads" else "No Downloads Yet",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (isSearchActive) {
                    "Try searching for another keyword or clear the search filter."
                } else {
                    "Tap + to download a video directly or browse websites using the built-in browser."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (!isSearchActive) {
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onAddClick,
                    shape = AppShapes.large,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.pressScale(PressScale.button)
                ) {
                    Text("Add Video Link", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimary))
                }
            }
        }
    }
}

private suspend fun extractLocalFallbackBitmap(filePath: String): Bitmap? = withContext(Dispatchers.IO) {
    val videoFile = File(filePath)
    if (!videoFile.exists() || videoFile.length() <= 0L) return@withContext null

    runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val targetTimeUs = if (durMs > 10_000L) {
                (durMs * 0.15).toLong() * 1000L
            } else {
                1_000_000L
            }
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                    ?: retriever.getScaledFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST, 480, 270)
            } else null)
                ?: retriever.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull() ?: runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ThumbnailUtils.createVideoThumbnail(videoFile, Size(480, 270), null)
        } else {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(videoFile.absolutePath, MediaStore.Images.Thumbnails.MINI_KIND)
        }
    }.getOrNull()
}

/**
 * Large View (YouTube-style full-width card with 16:9 thumbnail)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadItemCard(
    download: DownloadEntity,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    shimmerBrush: Brush,
    onToggleSelect: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    onPlayVideo: ((DownloadEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val creatorWebsite = remember(download.referer, download.url) {
        val rawSource = download.referer?.takeIf { it.isNotBlank() } ?: download.url
        runCatching {
            val uri = URI(rawSource)
            uri.host?.removePrefix("www.")?.ifBlank { rawSource } ?: rawSource
        }.getOrDefault(rawSource)
    }

    val displayTitle = remember(download.fileName) {
        download.fileName.substringBeforeLast('.', download.fileName).replace('_', ' ')
    }

    var isThumbnailLoaded by remember(download.thumbnailPath) { mutableStateOf(false) }
    var thumbLoadError by remember(download.thumbnailPath) { mutableStateOf(false) }

    val needsFallbackThumb = download.status == DownloadStatus.COMPLETED &&
        (download.thumbnailPath.isNullOrBlank() || thumbLoadError)
    var fallbackBitmap by remember(download.id, download.filePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(download.id, download.filePath, needsFallbackThumb) {
        if (needsFallbackThumb && download.filePath.isNotBlank()) {
            fallbackBitmap = extractLocalFallbackBitmap(download.filePath)
        }
    }

    val reduceMotion = VidFlowTheme.reduceMotion
    val cardContainerColor by animateColorAsState(
        targetValue = if (isSelected) VidFlowTheme.colors.selectedContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "itemCardContainer"
    )
    val selBorderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "itemCardBorder"
    )
    val animatedDownloadProgress by animateFloatAsState(
        targetValue = download.progress,
        animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
        label = "itemDownloadProgress"
    )
    val rawBottomBarProgress = when {
        download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.PAUSED -> download.progress
        download.status == DownloadStatus.COMPLETED && download.durationMs > 0L && download.lastPositionMs > 0L -> {
            (download.lastPositionMs.toFloat() / download.durationMs.toFloat()).coerceIn(0f, 1f)
        }
        else -> 0f
    }
    var lastVisibleBottomProgress by remember(download.id) { mutableFloatStateOf(rawBottomBarProgress) }
    if (rawBottomBarProgress > 0.01f) {
        lastVisibleBottomProgress = rawBottomBarProgress
    }
    val bottomBarProgress by animateFloatAsState(
        targetValue = lastVisibleBottomProgress,
        animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
        label = "itemBottomProgress"
    )
    var lastActiveStatus by remember(download.id) { mutableStateOf(download.status) }
    if (download.status != DownloadStatus.COMPLETED) {
        lastActiveStatus = download.status
    }

    Card(
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = if (selBorderColor.alpha > 0.01f) BorderStroke(2.dp, selBorderColor) else null,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale()
            .clip(AppShapes.large)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else {
                        handleDownloadItemClick(download, context, onPause, onResume, onPlayVideo)
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleSelect()
                }
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // YouTube-Style Large 16:9 Thumbnail with Bottom-Right Duration Badge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                if (!isThumbnailLoaded && !download.thumbnailPath.isNullOrBlank() && fallbackBitmap == null) {
                    Box(modifier = Modifier.fillMaxSize().background(shimmerBrush))
                }

                if (!download.thumbnailPath.isNullOrBlank() && !thumbLoadError) {
                    AsyncImage(
                        model = remember(download.thumbnailPath) { ImageRequest.Builder(context).data(File(download.thumbnailPath)).crossfade(Durations.thumbnailCrossfade).build() },
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        onSuccess = { isThumbnailLoaded = true },
                        onError = { thumbLoadError = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (fallbackBitmap != null) {
                    Image(
                        bitmap = fallbackBitmap!!.asImageBitmap(),
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                // Active / Paused / Failed Overlay on Thumbnail
                androidx.compose.animation.AnimatedVisibility(
                    visible = download.status != DownloadStatus.COMPLETED,
                    enter = fadeIn(tween(Durations.short3, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.48f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = AppShapes.full,
                            color = Color.Black.copy(alpha = 0.75f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                when (lastActiveStatus) {
                                    DownloadStatus.DOWNLOADING -> {
                                        CircularProgressIndicator(
                                            progress = { animatedDownloadProgress },
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.5.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Downloading ${download.progressPercent}%",
                                            color = VidFlowTheme.colors.videoOnScrim,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Pause,
                                            contentDescription = "Pause",
                                            tint = VidFlowTheme.colors.videoOnScrim,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    DownloadStatus.PAUSED -> {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Resume",
                                            tint = VidFlowTheme.colors.warning,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Paused (${download.progressPercent}%) • Tap to Resume",
                                            color = VidFlowTheme.colors.videoOnScrim,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers)
                                        )
                                    }
                                    DownloadStatus.PENDING -> {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Waiting in queue...",
                                            color = VidFlowTheme.colors.videoOnScrim,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TabularNumbers)
                                        )
                                    }
                                    DownloadStatus.FAILED -> {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Retry",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Download failed • Tap to Retry",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                    DownloadStatus.COMPLETED -> {}
                                }
                            }
                        }
                    }
                }

                // Bottom-Right Duration Badge (YouTube style)
                if (download.durationMs > 0L) {
                    Surface(
                        shape = AppShapes.extraSmall,
                        color = VidFlowTheme.colors.videoBadge,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = if (rawBottomBarProgress > 0.01f) 10.dp else 6.dp)
                    ) {
                        Text(
                            text = formatDurationBadge(download.durationMs),
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = VidFlowTheme.type.caption,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = rawBottomBarProgress > 0.01f,
                    enter = fadeIn(tween(Durations.short2, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    LinearProgressIndicator(
                        progress = { bottomBarProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Sizes.progressBar),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = VidFlowTheme.colors.videoTrack,
                        strokeCap = StrokeCap.Butt
                    )
                }
            }

            // YouTube-Style Metadata Row Below Thumbnail: Title & Website Subtitle + Three-Dot Menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.s16, end = Spacing.s4, top = Spacing.s12, bottom = Spacing.s16),
                verticalAlignment = Alignment.Top
            ) {
                // Title & Source Website + File Size
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(3.dp))

                    val subtitleMeta = when (download.status) {
                        DownloadStatus.COMPLETED -> "$creatorWebsite • ${download.formattedTotalSize}"
                        DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> {
                            "$creatorWebsite • ${download.formattedDownloadedSize} / ${download.formattedTotalSize}"
                        }
                        DownloadStatus.PENDING -> "$creatorWebsite • Queued"
                        DownloadStatus.FAILED -> "$creatorWebsite • Failed"
                    }

                    Text(
                        text = subtitleMeta,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Three-Dot Menu Button
                IconButton(
                    onClick = onOpenMoreMenu,
                    modifier = Modifier.size(Sizes.touchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tiles View (2 videos per row grid)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadGridItemCard(
    download: DownloadEntity,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    shimmerBrush: Brush,
    onToggleSelect: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    onPlayVideo: ((DownloadEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val creatorWebsite = remember(download.referer, download.url) {
        val rawSource = download.referer?.takeIf { it.isNotBlank() } ?: download.url
        runCatching {
            val uri = URI(rawSource)
            uri.host?.removePrefix("www.")?.ifBlank { rawSource } ?: rawSource
        }.getOrDefault(rawSource)
    }

    val displayTitle = remember(download.fileName) {
        download.fileName.substringBeforeLast('.', download.fileName).replace('_', ' ')
    }

    var isThumbnailLoaded by remember(download.thumbnailPath) { mutableStateOf(false) }
    var thumbLoadError by remember(download.thumbnailPath) { mutableStateOf(false) }

    val needsFallbackThumb = download.status == DownloadStatus.COMPLETED &&
        (download.thumbnailPath.isNullOrBlank() || thumbLoadError)
    var fallbackBitmap by remember(download.id, download.filePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(download.id, download.filePath, needsFallbackThumb) {
        if (needsFallbackThumb && download.filePath.isNotBlank()) {
            fallbackBitmap = extractLocalFallbackBitmap(download.filePath)
        }
    }

    val reduceMotion = VidFlowTheme.reduceMotion
    val cardContainerColor by animateColorAsState(
        targetValue = if (isSelected) VidFlowTheme.colors.selectedContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "gridCardContainer"
    )
    val selBorderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "gridCardBorder"
    )
    val animatedDownloadProgress by animateFloatAsState(
        targetValue = download.progress,
        animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
        label = "gridDownloadProgress"
    )
    val rawBottomBarProgress = when {
        download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.PAUSED -> download.progress
        download.status == DownloadStatus.COMPLETED && download.durationMs > 0L && download.lastPositionMs > 0L -> {
            (download.lastPositionMs.toFloat() / download.durationMs.toFloat()).coerceIn(0f, 1f)
        }
        else -> 0f
    }
    var lastVisibleBottomProgress by remember(download.id) { mutableFloatStateOf(rawBottomBarProgress) }
    if (rawBottomBarProgress > 0.01f) {
        lastVisibleBottomProgress = rawBottomBarProgress
    }
    val bottomBarProgress by animateFloatAsState(
        targetValue = lastVisibleBottomProgress,
        animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
        label = "gridBottomProgress"
    )
    var lastActiveStatus by remember(download.id) { mutableStateOf(download.status) }
    if (download.status != DownloadStatus.COMPLETED) {
        lastActiveStatus = download.status
    }

    Card(
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = if (selBorderColor.alpha > 0.01f) BorderStroke(2.dp, selBorderColor) else null,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale()
            .clip(AppShapes.large)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else {
                        handleDownloadItemClick(download, context, onPause, onResume, onPlayVideo)
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleSelect()
                }
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            // 16:9 Thumbnail Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(AppShapes.thumbnailInCard)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                if (!isThumbnailLoaded && !download.thumbnailPath.isNullOrBlank() && fallbackBitmap == null) {
                    Box(modifier = Modifier.fillMaxSize().background(shimmerBrush))
                }

                if (!download.thumbnailPath.isNullOrBlank() && !thumbLoadError) {
                    AsyncImage(
                        model = remember(download.thumbnailPath) { ImageRequest.Builder(context).data(File(download.thumbnailPath)).crossfade(Durations.thumbnailCrossfade).build() },
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        onSuccess = { isThumbnailLoaded = true },
                        onError = { thumbLoadError = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (fallbackBitmap != null) {
                    Image(
                        bitmap = fallbackBitmap!!.asImageBitmap(),
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Download status overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = download.status != DownloadStatus.COMPLETED,
                    enter = fadeIn(tween(Durations.short3, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center
                    ) {
                        when (lastActiveStatus) {
                            DownloadStatus.DOWNLOADING -> {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        progress = { animatedDownloadProgress },
                                        modifier = Modifier.size(24.dp),
                                        strokeWidth = 2.5.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${download.progressPercent}%",
                                        color = VidFlowTheme.colors.videoOnScrim,
                                        style = VidFlowTheme.type.caption
                                    )
                                }
                            }
                            DownloadStatus.PAUSED -> {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Resume",
                                    tint = VidFlowTheme.colors.warning,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            DownloadStatus.PENDING -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            DownloadStatus.FAILED -> {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Retry",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            DownloadStatus.COMPLETED -> {}
                        }
                    }
                }

                // Duration badge in bottom-right corner
                if (download.durationMs > 0L) {
                    Surface(
                        shape = AppShapes.extraSmall,
                        color = VidFlowTheme.colors.videoBadge,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 6.dp, bottom = if (rawBottomBarProgress > 0.01f) 8.dp else 5.dp)
                    ) {
                        Text(
                            text = formatDurationBadge(download.durationMs),
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = VidFlowTheme.type.captionSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = rawBottomBarProgress > 0.01f,
                    enter = fadeIn(tween(Durations.short2, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    LinearProgressIndicator(
                        progress = { bottomBarProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = VidFlowTheme.colors.videoTrack,
                        strokeCap = StrokeCap.Butt
                    )
                }
            }

            // Title + 3-Dot Menu Row
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onOpenMoreMenu,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(3.dp))
            val subtitleMeta = when (download.status) {
                DownloadStatus.COMPLETED -> "$creatorWebsite • ${download.formattedTotalSize}"
                DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> "${download.formattedDownloadedSize} / ${download.formattedTotalSize}"
                DownloadStatus.PENDING -> "Queued"
                DownloadStatus.FAILED -> "Failed"
            }
            Text(
                text = subtitleMeta,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

/**
 * List View (Compact horizontal row card with 128x72dp thumbnail on the left)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadListItemCard(
    download: DownloadEntity,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    shimmerBrush: Brush,
    onToggleSelect: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpenMoreMenu: () -> Unit,
    onPlayVideo: ((DownloadEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val creatorWebsite = remember(download.referer, download.url) {
        val rawSource = download.referer?.takeIf { it.isNotBlank() } ?: download.url
        runCatching {
            val uri = URI(rawSource)
            uri.host?.removePrefix("www.")?.ifBlank { rawSource } ?: rawSource
        }.getOrDefault(rawSource)
    }

    val displayTitle = remember(download.fileName) {
        download.fileName.substringBeforeLast('.', download.fileName).replace('_', ' ')
    }

    var isThumbnailLoaded by remember(download.thumbnailPath) { mutableStateOf(false) }
    var thumbLoadError by remember(download.thumbnailPath) { mutableStateOf(false) }

    val needsFallbackThumb = download.status == DownloadStatus.COMPLETED &&
        (download.thumbnailPath.isNullOrBlank() || thumbLoadError)
    var fallbackBitmap by remember(download.id, download.filePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(download.id, download.filePath, needsFallbackThumb) {
        if (needsFallbackThumb && download.filePath.isNotBlank()) {
            fallbackBitmap = extractLocalFallbackBitmap(download.filePath)
        }
    }

    val reduceMotion = VidFlowTheme.reduceMotion
    val cardContainerColor by animateColorAsState(
        targetValue = if (isSelected) VidFlowTheme.colors.selectedContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "listCardContainer"
    )
    val selBorderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "listCardBorder"
    )
    val animatedDownloadProgress by animateFloatAsState(
        targetValue = download.progress,
        animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
        label = "listDownloadProgress"
    )
    val rawBottomBarProgress = when {
        download.status == DownloadStatus.DOWNLOADING || download.status == DownloadStatus.PAUSED -> download.progress
        download.status == DownloadStatus.COMPLETED && download.durationMs > 0L && download.lastPositionMs > 0L -> {
            (download.lastPositionMs.toFloat() / download.durationMs.toFloat()).coerceIn(0f, 1f)
        }
        else -> 0f
    }
    var lastVisibleBottomProgress by remember(download.id) { mutableFloatStateOf(rawBottomBarProgress) }
    if (rawBottomBarProgress > 0.01f) {
        lastVisibleBottomProgress = rawBottomBarProgress
    }
    val bottomBarProgress by animateFloatAsState(
        targetValue = lastVisibleBottomProgress,
        animationSpec = if (reduceMotion) tween(Durations.short3, easing = Easings.standard) else Springs.smooth(),
        label = "listBottomProgress"
    )
    var lastActiveStatus by remember(download.id) { mutableStateOf(download.status) }
    if (download.status != DownloadStatus.COMPLETED) {
        lastActiveStatus = download.status
    }

    Card(
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = if (selBorderColor.alpha > 0.01f) BorderStroke(2.dp, selBorderColor) else null,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale()
            .clip(AppShapes.large)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    } else {
                        handleDownloadItemClick(download, context, onPause, onResume, onPlayVideo)
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleSelect()
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 128.dp x 72.dp rounded thumbnail container on the left
            Box(
                modifier = Modifier
                    .width(128.dp)
                    .height(72.dp)
                    .clip(AppShapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                if (!isThumbnailLoaded && !download.thumbnailPath.isNullOrBlank() && fallbackBitmap == null) {
                    Box(modifier = Modifier.fillMaxSize().background(shimmerBrush))
                }

                if (!download.thumbnailPath.isNullOrBlank() && !thumbLoadError) {
                    AsyncImage(
                        model = remember(download.thumbnailPath) { ImageRequest.Builder(context).data(File(download.thumbnailPath)).crossfade(Durations.thumbnailCrossfade).build() },
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        onSuccess = { isThumbnailLoaded = true },
                        onError = { thumbLoadError = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (fallbackBitmap != null) {
                    Image(
                        bitmap = fallbackBitmap!!.asImageBitmap(),
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Download status overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = download.status != DownloadStatus.COMPLETED,
                    enter = fadeIn(tween(Durations.short3, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.52f)),
                        contentAlignment = Alignment.Center
                    ) {
                        when (lastActiveStatus) {
                            DownloadStatus.DOWNLOADING -> {
                                CircularProgressIndicator(
                                    progress = { animatedDownloadProgress },
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            DownloadStatus.PAUSED -> {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Resume",
                                    tint = VidFlowTheme.colors.warning,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DownloadStatus.PENDING -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            DownloadStatus.FAILED -> {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Retry",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DownloadStatus.COMPLETED -> {}
                        }
                    }
                }

                // Duration badge
                if (download.durationMs > 0L) {
                    Surface(
                        shape = AppShapes.extraSmall,
                        color = VidFlowTheme.colors.videoBadge,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 4.dp, bottom = if (rawBottomBarProgress > 0.01f) 8.dp else 5.dp)
                    ) {
                        Text(
                            text = formatDurationBadge(download.durationMs),
                            color = VidFlowTheme.colors.videoOnScrim,
                            style = VidFlowTheme.type.captionSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = rawBottomBarProgress > 0.01f,
                    enter = fadeIn(tween(Durations.short2, easing = Easings.standard)),
                    exit = fadeOut(tween(Durations.short4, easing = Easings.standard)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    LinearProgressIndicator(
                        progress = { bottomBarProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = VidFlowTheme.colors.videoTrack,
                        strokeCap = StrokeCap.Butt
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Metadata middle
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                val subtitleMeta = when (download.status) {
                    DownloadStatus.COMPLETED -> "$creatorWebsite • ${download.formattedTotalSize}"
                    DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> {
                        "${download.progressPercent}% • ${download.formattedDownloadedSize} / ${download.formattedTotalSize}"
                    }
                    DownloadStatus.PENDING -> "$creatorWebsite • Queued"
                    DownloadStatus.FAILED -> "$creatorWebsite • Failed"
                }

                Text(
                    text = subtitleMeta,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TabularNumbers),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Right 3-dot menu button
            IconButton(
                onClick = onOpenMoreMenu,
                modifier = Modifier.size(Sizes.touchTarget)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun handleDownloadItemClick(
    download: DownloadEntity,
    context: Context,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onPlayVideo: ((DownloadEntity) -> Unit)?
) {
    when (download.status) {
        DownloadStatus.DOWNLOADING -> onPause()
        DownloadStatus.PAUSED, DownloadStatus.FAILED -> onResume()
        DownloadStatus.COMPLETED -> {
            if (onPlayVideo != null) {
                onPlayVideo(download)
            } else {
                runCatching {
                    val file = File(download.filePath)
                    if (file.exists()) {
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, download.mimeType)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(intent)
                    }
                }
            }
        }
        DownloadStatus.PENDING -> {}
    }
}

private fun formatDurationBadge(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%d:%02d", m, s)
    }
}

/**
 * Dialog enabling the user to scrub video frames and choose a custom thumbnail.
 */
@Composable
private fun ChooseThumbnailDialog(
    download: DownloadEntity,
    onDismiss: () -> Unit,
    onSave: (Long, Bitmap?) -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var resolvedDurationMs by remember(download.id, download.durationMs) {
        mutableLongStateOf(download.durationMs.coerceAtLeast(1000L))
    }
    var currentSliderMs by remember { mutableFloatStateOf(0f) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    var isPlayerReady by remember { mutableStateOf(false) }
    var useBitmapFallback by remember { mutableStateOf(false) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }
    val mediaPlayer = remember(download.filePath) { MediaPlayer() }

    DisposableEffect(mediaPlayer) {
        onDispose {
            runCatching { mediaPlayer.setOnSeekCompleteListener(null) }
            runCatching { mediaPlayer.setSurface(null) }
            runCatching { mediaPlayer.stop() }
            runCatching { mediaPlayer.release() }
            runCatching { activeSurface?.release() }
        }
    }

    // Hardware accelerated live seek loop synchronized with OnSeekCompleteListener
    LaunchedEffect(isPlayerReady, useBitmapFallback) {
        if (isPlayerReady && !useBitmapFallback) {
            var lastTargetMs = -1L
            snapshotFlow { currentSliderMs }
                .conflate()
                .collect { sliderVal ->
                    val targetMs = sliderVal.toLong().coerceIn(0L, resolvedDurationMs)
                    if (targetMs == lastTargetMs) return@collect
                    lastTargetMs = targetMs

                    // Fast hardware keyframe seek while scrubbing
                    val syncAck = CompletableDeferred<Unit>()
                    mediaPlayer.setOnSeekCompleteListener {
                        syncAck.complete(Unit)
                    }
                    val seekStarted = runCatching {
                        mediaPlayer.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST_SYNC)
                        true
                    }.getOrDefault(false)

                    if (seekStarted) {
                        withTimeoutOrNull(75L) { syncAck.await() }
                    }

                    // If user paused/settled on this slider position, refine to exact frame
                    if (kotlin.math.abs(currentSliderMs - sliderVal) < 1f) {
                        delay(40L)
                        if (kotlin.math.abs(currentSliderMs - sliderVal) < 1f) {
                            val exactAck = CompletableDeferred<Unit>()
                            mediaPlayer.setOnSeekCompleteListener {
                                exactAck.complete(Unit)
                            }
                            runCatching {
                                mediaPlayer.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST)
                            }
                            withTimeoutOrNull(140L) { exactAck.await() }
                        }
                    }
                }
        }
    }

    // Software fallback loop if MediaPlayer cannot decode or is rejected
    if (useBitmapFallback) {
        LaunchedEffect(download.filePath) {
            val retriever = MediaMetadataRetriever()
            try {
                runCatching {
                    retriever.setDataSource(download.filePath)
                    val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    if (dur != null && dur > 0L) {
                        resolvedDurationMs = dur
                    }
                }
                snapshotFlow { currentSliderMs }
                    .conflate()
                    .collect { sliderVal ->
                        val targetUs = (sliderVal.toLong() * 1000L).coerceAtLeast(0L)
                        val frame = withContext(Dispatchers.IO) {
                            runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                    retriever.getScaledFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                                        ?: retriever.getScaledFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST, 480, 270)
                                } else {
                                    null
                                } ?: retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                  ?: retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST)
                                  ?: retriever.frameAtTime
                            }.getOrNull()
                        }
                        if (frame != null) {
                            previewBitmap = frame
                        }
                    }
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = "Choose Thumbnail",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = download.fileName.substringBeforeLast('.'),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 16:9 Frame Preview Box (constrained height in landscape)
                Box(
                    modifier = (if (isLandscape) {
                        Modifier.height(135.dp).aspectRatio(16f / 9f)
                    } else {
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    })
                        .clip(AppShapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (!useBitmapFallback) {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    isOpaque = false
                                    textureViewRef = this

                                    fun bindSurfaceTexture(st: SurfaceTexture) {
                                        runCatching {
                                            activeSurface?.release()
                                            val surf = Surface(st)
                                            activeSurface = surf
                                            mediaPlayer.reset()
                                            mediaPlayer.setDataSource(download.filePath)
                                            mediaPlayer.setSurface(surf)
                                            mediaPlayer.setVolume(0f, 0f)
                                            mediaPlayer.setOnPreparedListener { mp ->
                                                val dur = mp.duration.toLong()
                                                if (dur > 0L) {
                                                    resolvedDurationMs = dur
                                                }
                                                isPlayerReady = true
                                                runCatching {
                                                    mp.seekTo(currentSliderMs.toLong(), MediaPlayer.SEEK_CLOSEST)
                                                }
                                            }
                                            mediaPlayer.setOnErrorListener { _, _, _ ->
                                                useBitmapFallback = true
                                                true
                                            }
                                            mediaPlayer.prepareAsync()
                                        }.onFailure {
                                            useBitmapFallback = true
                                        }
                                    }

                                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                            bindSurfaceTexture(surface)
                                        }

                                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}

                                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                            isPlayerReady = false
                                            runCatching { mediaPlayer.setSurface(null) }
                                            runCatching { activeSurface?.release() }
                                            activeSurface = null
                                            return true
                                        }

                                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                                    }

                                    if (isAvailable) {
                                        surfaceTexture?.let { bindSurfaceTexture(it) }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (!isPlayerReady) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    } else {
                        val bmp = previewBitmap
                        if (bmp != null && !bmp.isRecycled) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Selected Frame Preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Clean row above Slider showing Current Time on left and Total Duration on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationBadge(currentSliderMs.toLong()),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = formatDurationBadge(resolvedDurationMs),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Frame Scrubber Slider
                Slider(
                    value = currentSliderMs.coerceIn(0f, resolvedDurationMs.toFloat()),
                    onValueChange = { currentSliderMs = it },
                    valueRange = 0f..resolvedDurationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Drag the slider to select any frame in the video",
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TabularNumbers),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSaving = true
                    // Capture the exact rendered GPU frame directly from TextureView (or fallback bitmap) for instant save!
                    val capturedFrame = runCatching {
                        if (!useBitmapFallback) {
                            textureViewRef?.getBitmap(640, 360) ?: textureViewRef?.bitmap
                        } else {
                            previewBitmap
                        }
                    }.getOrNull()
                    onSave(currentSliderMs.toLong(), capturedFrame)
                },
                enabled = !isSaving,
                shape = AppShapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Saving...", color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text("Save", color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving
            ) {
                Text("Cancel", style = MaterialTheme.typography.bodyLarge)
            }
        },
        shape = AppShapes.dialog,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

@Composable
private fun AddDownloadDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var urlText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Add Video Download", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Enter a direct MP4 or HLS (.m3u8) video link:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    placeholder = { Text("https://example.com/video.mp4", style = MaterialTheme.typography.bodyLarge) },
                    singleLine = true,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(urlText) },
                enabled = urlText.isNotBlank(),
                shape = AppShapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Download", color = MaterialTheme.colorScheme.onPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.bodyLarge)
            }
        },
        shape = AppShapes.dialog,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

@Composable
private fun RenameDownloadDialog(
    download: DownloadEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var fileName by remember(download.fileName) { mutableStateOf(download.fileName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Rename Video", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File Name") },
                    singleLine = true,
                    shape = AppShapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = fileName.trim()
                    if (trimmed.isNotBlank()) {
                        onConfirm(trimmed)
                    }
                },
                enabled = fileName.isNotBlank(),
                shape = AppShapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Save", color = MaterialTheme.colorScheme.onPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.bodyLarge)
            }
        },
        shape = AppShapes.dialog,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

@Composable
private fun DeleteConfirmationDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = AppShapes.medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.bodyLarge)
            }
        },
        shape = AppShapes.dialog,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    )
}

private fun shareDownload(context: Context, download: DownloadEntity) {
    runCatching {
        val file = File(download.filePath)
        if (file.exists()) {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = download.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Video"))
        }
    }
}
