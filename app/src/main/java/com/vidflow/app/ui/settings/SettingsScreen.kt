package com.vidflow.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.vidflow.app.BuildConfig
import com.vidflow.app.data.preferences.AccentColorPreference
import com.vidflow.app.data.preferences.DecoderPreference
import com.vidflow.app.data.preferences.HoldSpeedPreference
import com.vidflow.app.data.preferences.PlayerOrientationPreference
import com.vidflow.app.data.preferences.SkipDurationPreference
import com.vidflow.app.data.preferences.ThemePreference
import com.vidflow.app.ui.components.VidFlowIcons
import com.vidflow.app.ui.components.pressScale
import com.vidflow.app.ui.theme.SwatchBlue
import com.vidflow.app.ui.theme.SwatchChampagne
import com.vidflow.app.ui.theme.SwatchEmerald
import com.vidflow.app.ui.theme.SwatchIndigo
import com.vidflow.app.ui.theme.SwatchMonochrome
import com.vidflow.app.ui.theme.SwatchOrange
import androidx.compose.foundation.layout.heightIn
import com.vidflow.app.ui.theme.AppShapes
import com.vidflow.app.ui.theme.PressScale
import com.vidflow.app.ui.theme.Sizes
import com.vidflow.app.ui.theme.Spacing
import com.vidflow.app.ui.theme.Springs
import com.vidflow.app.ui.theme.Durations
import com.vidflow.app.ui.theme.Easings
import com.vidflow.app.ui.theme.TabularNumbers
import com.vidflow.app.ui.theme.VidFlowTheme
import com.vidflow.app.ui.theme.NeutralLightBackground
import com.vidflow.app.ui.theme.NeutralLightContainer
import com.vidflow.app.ui.theme.NeutralLightOutline
import com.vidflow.app.ui.theme.NeutralDarkBackground
import com.vidflow.app.ui.theme.NeutralDarkContainerHigh
import com.vidflow.app.ui.theme.NeutralDarkOutline
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// Switch "on" uses the accent (MaterialTheme.colorScheme.primary)
// Destructive rows use MaterialTheme.colorScheme.error

/**
 * Settings screen redesigned to follow Apple's iOS Settings app conventions:
 * collapsing large title, inset grouped lists, solid colored glyph tiles, chevrons,
 * inline segmented controls, pull-down menus, stepper, section footers, and a destructive row.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val filterRulesCount by viewModel.filterRulesCount.collectAsState()
    val isUpdatingFilters by viewModel.isUpdatingFilters.collectAsState()
    val haptic = LocalHapticFeedback.current

    var activeDialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val listState = rememberLazyListState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.s8, bottom = 110.dp)
            ) {
                // App identity card (like the Apple ID header)
                item {
                InsetGroup {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isMonochrome = uiState.accentColor == AccentColorPreference.MONOCHROME
                        val badgeStartColor by animateColorAsState(
                            targetValue = if (isMonochrome) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            },
                            animationSpec = tween(Durations.short4, easing = Easings.standard),
                            label = "badgeStartColor"
                        )
                        val badgeMidColor by animateColorAsState(
                            targetValue = if (isMonochrome) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            animationSpec = tween(Durations.short4, easing = Easings.standard),
                            label = "badgeMidColor"
                        )
                        val badgeEndColor by animateColorAsState(
                            targetValue = if (isMonochrome) {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            } else {
                                MaterialTheme.colorScheme.secondary
                            },
                            animationSpec = tween(Durations.short4, easing = Easings.standard),
                            label = "badgeEndColor"
                        )
                        val badgeIconTint by animateColorAsState(
                            targetValue = if (isMonochrome) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onPrimary
                            },
                            animationSpec = tween(Durations.short4, easing = Easings.standard),
                            label = "badgeIconTint"
                        )
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(AppShapes.large)
                                .background(
                                    Brush.linearGradient(
                                        listOf(badgeStartColor, badgeMidColor, badgeEndColor)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = VidFlowIcons.DownloadFilled,
                                contentDescription = null,
                                tint = badgeIconTint,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "VidFlow",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Version ${BuildConfig.VERSION_NAME} · Private & on-device",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                SectionSpacer()
            }

            // Appearance
            item {
                SectionHeader("Appearance")
                InsetGroup {
                    ThemePicker(
                        selected = uiState.theme,
                        onSelect = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setTheme(it)
                        }
                    )
                    RowDivider()
                    AccentColorPickerRow(
                        selected = uiState.accentColor,
                        onSelect = {
                            viewModel.setAccentColor(it)
                        }
                    )
                }
                SectionSpacer()
            }

            // Playback
            item {
                SectionHeader("Playback")
                InsetGroup {
                    PullDownRow(
                        icon = Icons.Default.Memory,
                        title = "Decoder",
                        value = decoderShortLabel(uiState.decoder),
                        options = DecoderPreference.entries.map { it to it.label },
                        selected = uiState.decoder,
                        onSelect = { viewModel.setDecoder(it) }
                    )
                    RowDivider()
                    SegmentedRow(
                        icon = Icons.Default.Speed,
                        title = "Hold to Speed Up",
                        options = HoldSpeedPreference.entries.map { it to it.label },
                        selected = uiState.holdSpeed,
                        onSelect = { viewModel.setHoldSpeed(it) }
                    )
                    RowDivider()
                    SegmentedRow(
                        icon = Icons.Default.Forward10,
                        title = "Double-Tap to Seek",
                        options = SkipDurationPreference.entries.map { it to "${it.seconds}s" },
                        selected = uiState.skipDuration,
                        onSelect = { viewModel.setSkipDuration(it) }
                    )
                    RowDivider()
                    PullDownRow(
                        icon = Icons.Default.ScreenRotation,
                        title = "Player Orientation",
                        value = uiState.playerOrientation.shortLabel,
                        options = PlayerOrientationPreference.entries.map { it to it.label },
                        selected = uiState.playerOrientation,
                        onSelect = { viewModel.setPlayerOrientation(it) }
                    )
                }
                SectionFooter("Auto tries hardware decoding first and falls back automatically if a video can't be played.")
                SectionSpacer()
            }

            // Downloads
            item {
                SectionHeader("Downloads")
                InsetGroup {
                    StepperRow(
                        icon = Icons.Default.Layers,
                        title = "Simultaneous Downloads",
                        value = uiState.concurrentDownloads,
                        range = 1..5,
                        onValueChange = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.setConcurrentDownloads(it)
                        }
                    )
                    RowDivider()
                    ToggleRow(
                        icon = Icons.Default.Wifi,
                        title = "Wi-Fi Only",
                        checked = uiState.wifiOnlyDownloads,
                        onCheckedChange = { viewModel.setWifiOnly(it) }
                    )
                    RowDivider()
                    ValueRow(
                        icon = Icons.Default.Folder,
                        title = "Save Location",
                        value = "Download/VidFlow"
                    )
                }
                SectionFooter("Videos are saved to your phone's Download/VidFlow folder so other apps can open them.")
                SectionSpacer()
            }

            // Browser
            item {
                SectionHeader("Browser")
                InsetGroup {
                    ToggleRow(
                        icon = Icons.Default.Shield,
                        title = "Block Ads & Trackers",
                        checked = uiState.adBlockingEnabled,
                        onCheckedChange = { viewModel.setAdBlocking(it) }
                    )
                    RowDivider()
                    ToggleRow(
                        icon = Icons.Default.Tab,
                        title = "Block Pop-ups",
                        checked = uiState.popupBlockingEnabled,
                        onCheckedChange = { viewModel.setPopupBlocking(it) }
                    )
                    RowDivider()
                    ToggleRow(
                        icon = Icons.Default.Dns,
                        title = "1.1.1.1 Secure DNS",
                        checked = uiState.secureDnsEnabled,
                        onCheckedChange = { viewModel.setSecureDns(it) }
                    )
                    RowDivider()
                    NavigationRow(
                        icon = Icons.Default.Refresh,
                        title = "Update Filter Lists",
                        value = if (isUpdatingFilters) null else "%,d rules".format(filterRulesCount),
                        showSpinner = isUpdatingFilters,
                        showChevron = false,
                        onClick = { if (!isUpdatingFilters) viewModel.updateFilterLists() }
                    )
                    if (uiState.disabledShieldDomains.isNotEmpty()) {
                        RowDivider()
                        val count = uiState.disabledShieldDomains.size
                        NavigationRow(
                            icon = Icons.Default.Public,
                            title = "Shield Exceptions",
                            value = if (count == 1) "1 site" else "$count sites",
                            onClick = { activeDialog = SettingsDialog.ShieldExceptions }
                        )
                    }
                }
                SectionFooter("Filters use EasyList and EasyPrivacy. 1.1.1.1 Secure DNS encrypts browser and download lookups via Cloudflare DoH.")
                SectionSpacer()
            }

            // Destructive action group
            item {
                InsetGroup {
                    DestructiveRow(
                        title = "Clear Browsing Data",
                        onClick = { activeDialog = SettingsDialog.ClearData }
                    )
                }
                SectionFooter("Removes cookies, cache and site storage. Downloaded videos are kept.")
                SectionSpacer()
            }

            // About
            item {
                SectionHeader("About")
                InsetGroup {
                    NavigationRow(
                        icon = Icons.Default.Description,
                        title = "Terms of Use",
                        onClick = { activeDialog = SettingsDialog.Terms }
                    )
                    RowDivider()
                    NavigationRow(
                        icon = Icons.Default.PrivacyTip,
                        title = "Privacy Policy",
                        onClick = { activeDialog = SettingsDialog.Privacy }
                    )
                    RowDivider()
                    NavigationRow(
                        icon = Icons.Default.Copyright,
                        title = "Copyright & Takedown",
                        onClick = { activeDialog = SettingsDialog.Takedown }
                    )
                }
            }

            item {
                Text(
                    text = "VidFlow ${BuildConfig.VERSION_NAME}\nOnly download content you have the right to save.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp)
                )
            }
        }
    }

        activeDialog?.let { dialog ->
            when (dialog) {
                SettingsDialog.Terms -> InformationalDialog(
                    title = "Terms of Use",
                    content = "VidFlow is a local personal media utility designed solely for offline viewing of content you have lawful rights or permission to store. Users remain strictly liable for compliance with intellectual property and copyright laws.",
                    onDismiss = { activeDialog = null }
                )
                SettingsDialog.Privacy -> InformationalDialog(
                    title = "Privacy Policy",
                    content = "VidFlow values your privacy. No personal media browsing history or download data is tracked or transmitted to remote servers. All downloads and cache data remain on your local device.",
                    onDismiss = { activeDialog = null }
                )
                SettingsDialog.Takedown -> InformationalDialog(
                    title = "Copyright & Takedown",
                    content = "For DMCA notifications or copyright inquiries, contact dmca@vidflow.app with URL details and rights documentation.",
                    onDismiss = { activeDialog = null }
                )
                SettingsDialog.ClearData -> AlertDialog(
                    onDismissRequest = { activeDialog = null },
                    title = {
                        Text(
                            "Clear Browsing Data?",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    text = {
                        Text(
                            "Cookies, cache and website storage will be removed. Your downloaded videos will not be deleted.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.clearBrowsingAndAppData()
                            activeDialog = null
                        }) {
                            Text("Clear", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { activeDialog = null }) {
                            Text("Cancel", color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    shape = AppShapes.dialog,
                    containerColor = MaterialTheme.colorScheme.surface
                )
                SettingsDialog.ShieldExceptions -> {
                    val sortedDomains = remember(uiState.disabledShieldDomains) {
                        uiState.disabledShieldDomains.sorted()
                    }
                    AlertDialog(
                        onDismissRequest = { activeDialog = null },
                        title = {
                            Text(
                                "Shield Exceptions",
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        text = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 280.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(Spacing.s8)
                            ) {
                                Text(
                                    text = "Ad & Tracker Shield is currently turned off on these sites:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                sortedDomains.forEach { domain ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppShapes.medium)
                                            .background(MaterialTheme.colorScheme.surfaceContainer)
                                            .padding(start = Spacing.s12, end = Spacing.s4, top = Spacing.s4, bottom = Spacing.s4),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = domain,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                viewModel.removeDisabledShieldDomain(domain)
                                                if (sortedDomains.size <= 1) {
                                                    activeDialog = null
                                                }
                                            },
                                            modifier = Modifier.size(Sizes.touchTarget)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Re-enable shield for $domain",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(Sizes.iconSmall)
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            if (sortedDomains.isNotEmpty()) {
                                TextButton(onClick = {
                                    viewModel.clearDisabledShieldDomains()
                                    activeDialog = null
                                }) {
                                    Text("Re-enable All", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { activeDialog = null }) {
                                Text("Done", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        shape = AppShapes.dialog,
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                }
            }
        }
    }
}

private sealed interface SettingsDialog {
    object Terms : SettingsDialog
    object Privacy : SettingsDialog
    object Takedown : SettingsDialog
    object ClearData : SettingsDialog
    object ShieldExceptions : SettingsDialog
}

private fun decoderShortLabel(d: DecoderPreference): String = when (d) {
    DecoderPreference.AUTO -> "Auto"
    DecoderPreference.HW -> "Hardware"
    DecoderPreference.HW_PLUS -> "Hardware+"
    DecoderPreference.SW -> "Software"
}

private fun accentSwatchColor(pref: AccentColorPreference): Color = when (pref) {
    AccentColorPreference.MONOCHROME -> SwatchMonochrome
    AccentColorPreference.CHAMPAGNE -> SwatchChampagne
    AccentColorPreference.BLUE -> SwatchBlue
    AccentColorPreference.INDIGO -> SwatchIndigo
    AccentColorPreference.EMERALD -> SwatchEmerald
    AccentColorPreference.ORANGE -> SwatchOrange
}

// ───────────────────────── Building blocks ─────────────────────────

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Spacing.s16, bottom = Spacing.s8)
    )
}

@Composable
private fun SectionFooter(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = Spacing.s16, end = Spacing.s16, top = Spacing.s8)
    )
}

@Composable
private fun SectionSpacer() = Spacer(Modifier.height(Spacing.sectionGap))

@Composable
private fun InsetGroup(content: @Composable () -> Unit) {
    Surface(
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

/** iOS separator: inset to align with the row title, past the icon tile. */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        thickness = Dp.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(start = Spacing.s16 + Sizes.iconTile + Spacing.s16)
    )
}

/** Solid-filled rounded tile with a white glyph, exactly like iOS Settings icons. */
@Composable
private fun IconTile(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(Sizes.iconTile)
            .clip(AppShapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(Sizes.iconSmall))
    }
}

@Composable
private fun RowScaffold(
    icon: ImageVector,
    title: String,
    onClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    minHeight: Dp = Sizes.rowMin,
    trailing: @Composable () -> Unit
) {
    val clickModifier = when {
        onClick == null -> Modifier
        interactionSource != null -> Modifier.clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            onClick = onClick
        )
        else -> Modifier.clickable(onClick = onClick)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(clickModifier)
            .padding(start = Spacing.s16, end = Spacing.s16)
            .heightIn(min = minHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon)
        Spacer(Modifier.width(Spacing.s16))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

@Composable
private fun Chevron() {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = VidFlowTheme.colors.textTertiary,
        modifier = Modifier.size(Sizes.iconSmall)
    )
}

@Composable
private fun NavigationRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    showSpinner: Boolean = false,
    showChevron: Boolean = true,
    onClick: () -> Unit
) {
    RowScaffold(icon, title, onClick = onClick) {
        AnimatedContent(
            targetState = showSpinner to value,
            transitionSpec = {
                fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                    fadeOut(tween(Durations.short2, easing = Easings.standard))
            },
            label = "navRowTrailing"
        ) { (spinnerVisible, displayValue) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (spinnerVisible) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    if (!displayValue.isNullOrBlank()) {
                        Spacer(Modifier.width(6.dp))
                    }
                }
                if (!displayValue.isNullOrBlank()) {
                    Text(
                        displayValue,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (showChevron) Chevron()
    }
}

@Composable
private fun ValueRow(icon: ImageVector, title: String, value: String) {
    RowScaffold(icon, title) {
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Sleek iOS-proportioned compact toggle switch with reduced thickness (46dp x 26dp). */
@Composable
private fun IosCompactSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isPressed: Boolean = false
) {
    val reduceMotion = VidFlowTheme.reduceMotion
    val switchInteractionSource = remember { MutableInteractionSource() }
    val switchPressed by switchInteractionSource.collectIsPressedAsState()
    val effectivePressed = isPressed || switchPressed

    val thumbWidth by animateDpAsState(
        targetValue = if (effectivePressed && !reduceMotion) 26.dp else 22.dp,
        animationSpec = Springs.snappy(),
        label = "switchThumbWidth"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 42.dp - thumbWidth else 0.dp,
        animationSpec = if (reduceMotion) {
            tween(Durations.short3, easing = Easings.standard)
        } else {
            Springs.snappy()
        },
        label = "switchThumbOffset"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "switchTrackColor"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimary else Color.White,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "switchThumbColor"
    )

    Box(
        modifier = modifier
            .width(46.dp)
            .height(26.dp)
            .clip(AppShapes.full)
            .background(trackColor)
            .clickable(
                interactionSource = switchInteractionSource,
                indication = null,
                role = Role.Switch
            ) { onCheckedChange(!checked) }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .width(thumbWidth)
                .height(22.dp)
                .shadow(elevation = 1.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val toggle: (Boolean) -> Unit = { newValue ->
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onCheckedChange(newValue)
    }
    RowScaffold(
        icon = icon,
        title = title,
        onClick = { toggle(!checked) },
        interactionSource = interactionSource
    ) {
        IosCompactSwitch(
            checked = checked,
            onCheckedChange = toggle,
            isPressed = isPressed
        )
    }
}

/** iOS pull-down menu row: value + up/down glyph, opens a compact menu anchored to the row. */
@Composable
private fun <T> PullDownRow(
    icon: ImageVector,
    title: String,
    value: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val iconTint by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.primary else VidFlowTheme.colors.textTertiary,
        animationSpec = tween(Durations.short3, easing = Easings.standard),
        label = "pullDownIconTint"
    )
    Box {
        RowScaffold(icon, title, onClick = { expanded = true }) {
            AnimatedContent(
                targetState = value,
                transitionSpec = {
                    fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                        fadeOut(tween(Durations.short2, easing = Easings.standard))
                },
                label = "pullDownValue"
            ) { animatedValue ->
                Text(
                    animatedValue,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(2.dp))
            Icon(
                Icons.Default.UnfoldMore,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(Sizes.iconSmall)
            )
        }
        Box(Modifier.align(Alignment.TopEnd)) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = AppShapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                options.forEachIndexed { i, (opt, label) ->
                    DropdownMenuItem(
                        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                        leadingIcon = {
                            Box(Modifier.size(18.dp)) {
                                if (opt == selected) {
                                    Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        },
                        onClick = {
                            onSelect(opt)
                            expanded = false
                        }
                    )
                    if (i < options.lastIndex) {
                        HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

/** Title row with a full-width iOS segmented control beneath it. */
@Composable
private fun <T> SegmentedRow(
    icon: ImageVector,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        RowScaffold(icon, title) {}
        SegmentedControl(
            options = options,
            selected = selected,
            onSelect = onSelect,
            modifier = Modifier.padding(start = Spacing.s16 + Sizes.iconTile + Spacing.s16, end = Spacing.s16)
        )
    }
}

@Composable
private fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return

    val reduceMotion = VidFlowTheme.reduceMotion
    val haptic = LocalHapticFeedback.current
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)

    if (reduceMotion) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(AppShapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(Spacing.s4)
        ) {
            options.forEach { (opt, label) ->
                val isSel = opt == selected
                val bg by animateColorAsState(
                    targetValue = if (isSel) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                    label = "segReducedBg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                    label = "segReducedTextColor"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(AppShapes.small)
                        .background(bg)
                        .semantics { this.selected = isSel }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton
                        ) {
                            if (opt != selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(opt)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(AppShapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(Spacing.s4)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val segmentCount = options.size
            val segmentWidth = maxWidth / segmentCount
            val density = LocalDensity.current
            val layoutDirection = LocalLayoutDirection.current
            val segmentWidthPx = with(density) { segmentWidth.toPx() }
            val trackInnerWidthPx = with(density) { maxWidth.toPx() }

            val thumbPosition = remember { Animatable(selectedIndex.toFloat()) }
            var isDragging by remember { mutableStateOf(false) }
            var isThumbPressed by remember { mutableStateOf(false) }
            val coroutineScope = rememberCoroutineScope()

            val currentSelectedIndex by rememberUpdatedState(selectedIndex)
            val currentOptions by rememberUpdatedState(options)
            val currentOnSelect by rememberUpdatedState(onSelect)

            LaunchedEffect(selectedIndex) {
                if (!isDragging) {
                    thumbPosition.animateTo(
                        targetValue = selectedIndex.toFloat(),
                        animationSpec = Springs.gentle(reduceMotion = false)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(segmentCount, segmentWidthPx, trackInnerWidthPx, layoutDirection) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val logicalX = if (layoutDirection == LayoutDirection.Rtl) {
                                trackInnerWidthPx - down.position.x
                            } else {
                                down.position.x
                            }
                            val thumbStart = thumbPosition.value * segmentWidthPx
                            val thumbEnd = thumbStart + segmentWidthPx
                            if (segmentWidthPx > 0f && logicalX in thumbStart..thumbEnd) {
                                isThumbPressed = true
                            }
                            try {
                                waitForUpOrCancellation(pass = PointerEventPass.Final)
                            } finally {
                                isThumbPressed = false
                            }
                        }
                    }
                    .pointerInput(segmentCount, segmentWidthPx, trackInnerWidthPx, layoutDirection) {
                        var grabOffsetPx = 0f
                        var lastHapticIndex = -1
                        detectHorizontalDragGestures(
                            onDragStart = { startOffset ->
                                if (segmentWidthPx <= 0f) return@detectHorizontalDragGestures
                                val logicalStartX = if (layoutDirection == LayoutDirection.Rtl) {
                                    trackInnerWidthPx - startOffset.x
                                } else {
                                    startOffset.x
                                }
                                val thumbStart = thumbPosition.value * segmentWidthPx
                                val thumbEnd = thumbStart + segmentWidthPx
                                grabOffsetPx = if (logicalStartX in thumbStart..thumbEnd) {
                                    logicalStartX - thumbStart
                                } else {
                                    segmentWidthPx / 2f
                                }
                                isDragging = true
                                isThumbPressed = true
                                lastHapticIndex = thumbPosition.value.roundToInt().coerceIn(0, segmentCount - 1)
                            },
                            onHorizontalDrag = { change, _ ->
                                if (segmentWidthPx <= 0f) return@detectHorizontalDragGestures
                                change.consume()
                                val logicalX = if (layoutDirection == LayoutDirection.Rtl) {
                                    trackInnerWidthPx - change.position.x
                                } else {
                                    change.position.x
                                }
                                val clampedIndex = ((logicalX - grabOffsetPx) / segmentWidthPx)
                                    .coerceIn(0f, (segmentCount - 1).toFloat())
                                coroutineScope.launch {
                                    thumbPosition.snapTo(clampedIndex)
                                }
                                val hoveredIndex = clampedIndex.roundToInt().coerceIn(0, segmentCount - 1)
                                if (hoveredIndex != lastHapticIndex) {
                                    lastHapticIndex = hoveredIndex
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                isThumbPressed = false
                                val targetIndex = thumbPosition.value.roundToInt().coerceIn(0, segmentCount - 1)
                                if (targetIndex != currentSelectedIndex) {
                                    currentOnSelect(currentOptions[targetIndex].first)
                                }
                                coroutineScope.launch {
                                    thumbPosition.animateTo(
                                        targetValue = targetIndex.toFloat(),
                                        animationSpec = Springs.gentle(reduceMotion = false)
                                    )
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                isThumbPressed = false
                                coroutineScope.launch {
                                    thumbPosition.animateTo(
                                        targetValue = currentSelectedIndex.toFloat(),
                                        animationSpec = Springs.gentle(reduceMotion = false)
                                    )
                                }
                            }
                        )
                    }
            ) {
                // Layer 1: continuous sliding thumb pill
                val thumbScale by animateFloatAsState(
                    targetValue = if (isDragging || isThumbPressed) 0.96f else 1f,
                    animationSpec = Springs.snappy(),
                    label = "segmentedThumbScale"
                )
                val thumbElevation = if (!VidFlowTheme.colors.isDark) 1.dp else 0.dp
                Box(
                    modifier = Modifier
                        .offset { IntOffset((thumbPosition.value * segmentWidthPx).roundToInt(), 0) }
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = thumbScale
                            scaleY = thumbScale
                        }
                        .shadow(thumbElevation, AppShapes.small, clip = false)
                        .clip(AppShapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )

                // Layer 2: equal-width clickable labels
                val activeVisualIndex = thumbPosition.value.roundToInt().coerceIn(0, segmentCount - 1)
                Row(modifier = Modifier.fillMaxSize()) {
                    options.forEachIndexed { index, (opt, label) ->
                        val isVisuallyActive = index == activeVisualIndex
                        val isSel = index == selectedIndex
                        val textColor by animateColorAsState(
                            targetValue = if (isVisuallyActive) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(Durations.short4, easing = Easings.standard),
                            label = "segTextColor"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(AppShapes.small)
                                .semantics { this.selected = isSel }
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.RadioButton
                                ) {
                                    if (opt != selected) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(opt)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isVisuallyActive) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = textColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/** iOS stepper: value label + joined − | + capsule. */
@Composable
private fun StepperRow(
    icon: ImageVector,
    title: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit
) {
    val reduceMotion = VidFlowTheme.reduceMotion
    RowScaffold(icon, title) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                        fadeOut(tween(Durations.short3, easing = Easings.standard))
                } else {
                    val forward = targetState > initialState
                    (slideInVertically(
                        animationSpec = tween(Durations.short4, easing = Easings.emphasizedDecelerate),
                        initialOffsetY = { if (forward) it / 2 else -it / 2 }
                    ) + fadeIn(tween(Durations.short4, easing = Easings.emphasizedDecelerate))) togetherWith
                        (slideOutVertically(
                            animationSpec = tween(Durations.short3, easing = Easings.emphasizedAccelerate),
                            targetOffsetY = { if (forward) -it / 2 else it / 2 }
                        ) + fadeOut(tween(Durations.short3, easing = Easings.emphasizedAccelerate)))
                }.using(SizeTransform(clip = false))
            },
            contentAlignment = Alignment.CenterEnd,
            modifier = Modifier
                .padding(end = 10.dp)
                .widthIn(min = 16.dp),
            label = "stepperValue"
        ) { targetValue ->
            Text(
                "$targetValue",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TabularNumbers
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            modifier = Modifier
                .height(40.dp)
                .clip(AppShapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StepperButton(Icons.Default.Remove, enabled = value > range.first) { onValueChange(value - 1) }
            Box(
                Modifier
                    .width(0.5.dp)
                    .height(18.dp)
                    .background(MaterialTheme.colorScheme.outline)
            )
            StepperButton(Icons.Default.Add, enabled = value < range.last) { onValueChange(value + 1) }
        }
    }
}

@Composable
private fun StepperButton(icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val iconAlpha by animateFloatAsState(
        targetValue = if (enabled) 0.9f else 0.25f,
        animationSpec = tween(Durations.short3, easing = Easings.standard),
        label = "stepperIconAlpha"
    )
    Box(
        modifier = Modifier
            .width(Sizes.touchTarget)
            .fillMaxSize()
            .then(if (enabled) Modifier.pressScale(PressScale.button) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = iconAlpha),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun DestructiveRow(title: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .height(Sizes.rowMin),
        contentAlignment = Alignment.Center
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
    }
}

/** Display & Brightness–style theme picker with miniature phone previews. */
@Composable
private fun ThemePicker(selected: ThemePreference, onSelect: (ThemePreference) -> Unit) {
    val reduceMotion = VidFlowTheme.reduceMotion
    val items = listOf(
        ThemePreference.SYSTEM to "Automatic",
        ThemePreference.LIGHT to "Light",
        ThemePreference.OLED_DARK to "Dark"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        items.forEach { (pref, label) ->
            val isSel = pref == selected ||
                (pref == ThemePreference.OLED_DARK && selected == ThemePreference.DARK)
            val radioFill by animateColorAsState(
                targetValue = if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent,
                animationSpec = tween(Durations.short4, easing = Easings.standard),
                label = "themeRadioFill"
            )
            val radioBorder by animateColorAsState(
                targetValue = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                animationSpec = tween(Durations.short4, easing = Easings.standard),
                label = "themeRadioBorder"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .pressScale(PressScale.button)
                    .semantics { this.selected = isSel }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton
                    ) { onSelect(pref) }
            ) {
                ThemePreview(pref = pref, isSelected = isSel)
                Spacer(Modifier.height(8.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(radioFill)
                        .border(1.5.dp, radioBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSel,
                        enter = if (reduceMotion) {
                            fadeIn(tween(Durations.short3, easing = Easings.standard))
                        } else {
                            fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                                scaleIn(initialScale = 0.5f, animationSpec = Springs.gentle(reduceMotion = false))
                        },
                        exit = if (reduceMotion) {
                            fadeOut(tween(Durations.short2, easing = Easings.standard))
                        } else {
                            fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate)) +
                                scaleOut(
                                    targetScale = 0.5f,
                                    animationSpec = tween(Durations.short2, easing = Easings.emphasizedAccelerate)
                                )
                        }
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/** iOS Apple-style Accent Color Swatch Picker Row. */
@Composable
private fun AccentColorPickerRow(
    selected: AccentColorPreference,
    onSelect: (AccentColorPreference) -> Unit
) {
    val reduceMotion = VidFlowTheme.reduceMotion
    val haptic = LocalHapticFeedback.current
    Column(modifier = Modifier.fillMaxWidth()) {
        RowScaffold(
            icon = VidFlowIcons.Palette,
            title = "Accent Color"
        ) {
            AnimatedContent(
                targetState = selected.label,
                transitionSpec = {
                    fadeIn(tween(Durations.short3, easing = Easings.standard)) togetherWith
                        fadeOut(tween(Durations.short2, easing = Easings.standard))
                },
                label = "accentColorLabel"
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.s16, end = Spacing.s16, bottom = Spacing.s16, top = Spacing.s4),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AccentColorPreference.entries.forEach { pref ->
                val isSel = pref == selected
                val swatchColor = accentSwatchColor(pref)
                val ringScale by animateFloatAsState(
                    targetValue = if (isSel) 1f else 0.78f,
                    animationSpec = if (reduceMotion) {
                        tween(Durations.short3, easing = Easings.standard)
                    } else {
                        Springs.gentle(reduceMotion = false)
                    },
                    label = "swatchRingScale"
                )
                val ringAlpha by animateFloatAsState(
                    targetValue = if (isSel) 1f else 0f,
                    animationSpec = tween(Durations.short3, easing = Easings.standard),
                    label = "swatchRingAlpha"
                )
                val ringColor = if (pref == AccentColorPreference.MONOCHROME) {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                } else {
                    swatchColor
                }

                Box(
                    modifier = Modifier
                        .size(Sizes.touchTarget)
                        .pressScale(PressScale.button)
                        .semantics { this.selected = isSel }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.RadioButton
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(pref)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Outer selection ring (always composed so spring scale & alpha settle smoothly)
                    Box(
                        modifier = Modifier
                            .size(Sizes.touchTarget - Spacing.s4)
                            .graphicsLayer {
                                scaleX = ringScale
                                scaleY = ringScale
                                alpha = ringAlpha
                            }
                            .border(
                                width = 2.dp,
                                color = ringColor,
                                shape = CircleShape
                            )
                    )

                    // Inner 34.dp circle swatch
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .then(
                                if (pref == AccentColorPreference.MONOCHROME) {
                                    Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isSel,
                            enter = if (reduceMotion) {
                                fadeIn(tween(Durations.short3, easing = Easings.standard))
                            } else {
                                fadeIn(tween(Durations.short3, easing = Easings.emphasizedDecelerate)) +
                                    scaleIn(initialScale = 0.5f, animationSpec = Springs.gentle(reduceMotion = false))
                            },
                            exit = if (reduceMotion) {
                                fadeOut(tween(Durations.short2, easing = Easings.standard))
                            } else {
                                fadeOut(tween(Durations.short2, easing = Easings.emphasizedAccelerate)) +
                                    scaleOut(
                                        targetScale = 0.5f,
                                        animationSpec = tween(Durations.short2, easing = Easings.emphasizedAccelerate)
                                    )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePreview(pref: ThemePreference, isSelected: Boolean) {
    val reduceMotion = VidFlowTheme.reduceMotion
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = tween(Durations.short4, easing = Easings.standard),
        label = "themePreviewBorderColor"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 2.dp else 1.dp,
        animationSpec = if (reduceMotion) {
            tween(Durations.short3, easing = Easings.standard)
        } else {
            Springs.snappy()
        },
        label = "themePreviewBorderWidth"
    )
    val (bg, card, line) = when (pref) {
        ThemePreference.LIGHT -> Triple(NeutralLightBackground, NeutralLightContainer, NeutralLightOutline)
        ThemePreference.DARK -> Triple(NeutralDarkBackground, NeutralDarkContainerHigh, NeutralDarkOutline)
        ThemePreference.OLED_DARK -> Triple(NeutralDarkBackground, NeutralDarkContainerHigh, NeutralDarkOutline)
        ThemePreference.SYSTEM -> Triple(NeutralLightBackground, NeutralLightContainer, NeutralLightOutline)
    }
    Box(
        modifier = Modifier
            .width(54.dp)
            .aspectRatio(0.5f)
            .clip(AppShapes.medium)
            .border(borderWidth, borderColor, AppShapes.medium)
    ) {
        if (pref == ThemePreference.SYSTEM) {
            // Split light / dark preview
            Row(Modifier.fillMaxSize()) {
                MiniScreen(NeutralLightBackground, NeutralLightContainer, NeutralLightOutline, Modifier.weight(1f))
                MiniScreen(NeutralDarkBackground, NeutralDarkContainerHigh, NeutralDarkOutline, Modifier.weight(1f))
            }
        } else {
            MiniScreen(bg, card, line, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun MiniScreen(bg: Color, card: Color, line: Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .padding(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.fillMaxWidth(0.7f).height(4.dp).clip(CircleShape).background(line))
        repeat(3) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(AppShapes.extraSmall).background(card))
        }
    }
}

@Composable
private fun InformationalDialog(title: String, content: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(content, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TabularNumbers), color = MaterialTheme.colorScheme.primary)
            }
        },
        shape = AppShapes.dialog,
        containerColor = MaterialTheme.colorScheme.surface
    )
}
