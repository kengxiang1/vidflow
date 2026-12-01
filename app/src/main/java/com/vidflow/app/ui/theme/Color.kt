package com.vidflow.app.ui.theme

import androidx.compose.ui.graphics.Color

// =====================================================================
// VidFlow color tokens — see DESIGN_SYSTEM.md §1.
// Screens must read colors from MaterialTheme.colorScheme or
// VidFlowTheme.colors, never from these raw values directly.
// =====================================================================

// ---- Neutrals: Light (warm Notion greys) ----
val NeutralLightBackground = Color(0xFFFFFFFF)
val NeutralLightContainerLow = Color(0xFFF7F7F5)
val NeutralLightContainer = Color(0xFFF1F1EF)
val NeutralLightContainerHigh = Color(0xFFEAEAE8)
val NeutralLightContainerHighest = Color(0xFFE3E3E1)
val NeutralLightOnSurface = Color(0xFF1F1F1F)
val NeutralLightOnSurfaceVariant = Color(0xFF6B6B6B)
val NeutralLightTextTertiary = Color(0xFF8F8F8F)
val NeutralLightOutline = Color(0xFFD9D9D6)
val NeutralLightOutlineVariant = Color(0xFFECECEA)

// ---- Neutrals: Dark (true black, OLED) ----
val NeutralDarkBackground = Color(0xFF000000)
val NeutralDarkContainerLow = Color(0xFF0F0F0F)
val NeutralDarkContainer = Color(0xFF161616)
val NeutralDarkContainerHigh = Color(0xFF1E1E1E)
val NeutralDarkContainerHighest = Color(0xFF262626)
val NeutralDarkOnSurface = Color(0xFFF5F5F5)
val NeutralDarkOnSurfaceVariant = Color(0xFFA3A3A3)
val NeutralDarkTextTertiary = Color(0xFF7A7A7A)
val NeutralDarkOutline = Color(0xFF2E2E2E)
val NeutralDarkOutlineVariant = Color(0xFF1C1C1C)

// ---- Accents (primary) — Light / Dark ----
val AccentMonochromeLight = Color(0xFF1F1F1F)
val AccentMonochromeDark = Color(0xFFFFFFFF)
val AccentBeigeLight = Color(0xFF7A6342)
val AccentBeigeDark = Color(0xFFD4C2A8)
val AccentBlueLight = Color(0xFF0066CC)
val AccentBlueDark = Color(0xFF0A84FF)
val AccentPurpleLight = Color(0xFF5856D6)
val AccentPurpleDark = Color(0xFF7D7AFF)
val AccentGreenLight = Color(0xFF1A752F)
val AccentGreenDark = Color(0xFF30D158)
val AccentOrangeLight = Color(0xFFC23200)
val AccentOrangeDark = Color(0xFFFF9F0A)

// ---- Semantic ----
val ErrorLight = Color(0xFFD93025)
val ErrorDark = Color(0xFFFF6B6B)
val SuccessLight = Color(0xFF1A752F)
val SuccessDark = Color(0xFF30D158)
val WarningLight = Color(0xFFB06000)
val WarningDark = Color(0xFFFFB340)

// ---- Video chrome (theme-independent; player is always dark) ----
val VideoOnScrim = Color(0xFFFFFFFF)
val VideoBadgeBackground = Color(0xBF000000) // black @ 75%

// ---- Settings accent picker swatches (show each accent's dark value) ----
val SwatchMonochrome = Color(0xFF000000)
val SwatchChampagne = AccentBeigeDark
val SwatchBlue = AccentBlueDark
val SwatchIndigo = AccentPurpleDark
val SwatchEmerald = AccentGreenDark
val SwatchOrange = AccentOrangeDark
