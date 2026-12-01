package com.vidflow.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vidflow.app.R

// =====================================================================
// VidFlow type scale — Inter. See DESIGN_SYSTEM.md §2.
// =====================================================================

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

/** Tabular figures for times, durations, sizes and counters. */
const val TabularNumbers = "tnum"

private fun inter(
    size: Int,
    line: Int,
    weight: FontWeight,
    tracking: Double = 0.0,
    features: String? = null
) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    fontFeatureSettings = features
)

val TypeHeadlineLarge = inter(32, 38, FontWeight.Bold, -0.4)   // Screen titles
val TypeHeadlineSmall = inter(24, 30, FontWeight.SemiBold, -0.2) // Sheet titles
val TypeTitleLarge = inter(20, 26, FontWeight.SemiBold, -0.1)  // Dialog titles
val TypeTitleMedium = inter(17, 22, FontWeight.SemiBold)       // Card / player titles
val TypeBodyLarge = inter(16, 24, FontWeight.Normal)           // Body, rows, inputs
val TypeBodyMedium = inter(14, 20, FontWeight.Normal)          // Meta, URLs, values
val TypeLabelLarge = inter(16, 20, FontWeight.SemiBold)        // Buttons
val TypeLabelMedium = inter(14, 18, FontWeight.Medium)         // Chips, segments, text buttons
val TypeLabelSmall = inter(12, 16, FontWeight.Medium, 0.4)     // Section headers, helper text
val TypeCaption = inter(12, 14, FontWeight.SemiBold, features = TabularNumbers) // Badges, times

val VidFlowTypography = Typography(
    displayLarge = TypeHeadlineLarge,
    displayMedium = TypeHeadlineLarge,
    displaySmall = TypeHeadlineSmall,
    headlineLarge = TypeHeadlineLarge,
    headlineMedium = TypeHeadlineSmall,
    headlineSmall = TypeHeadlineSmall,
    titleLarge = TypeTitleLarge,
    titleMedium = TypeTitleMedium,
    titleSmall = TypeLabelMedium.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = TypeBodyLarge,
    bodyMedium = TypeBodyMedium,
    bodySmall = inter(12, 16, FontWeight.Normal),
    labelLarge = TypeLabelLarge,
    labelMedium = TypeLabelMedium,
    labelSmall = TypeLabelSmall
)
