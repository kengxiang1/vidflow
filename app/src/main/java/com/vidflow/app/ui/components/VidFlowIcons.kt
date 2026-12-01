package com.vidflow.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom Apple-styled stroke and filled vector icons for VidFlow navigation and UI.
 * Guaranteed to compile without external extended icon dependencies.
 */
object VidFlowIcons {

    val Download: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowDownloadOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 15f)
                moveTo(7f, 10f)
                lineTo(12f, 15f)
                lineTo(17f, 10f)
                moveTo(4f, 17f)
                verticalLineTo(19f)
                curveTo(4f, 20.1f, 4.9f, 21f, 6f, 21f)
                horizontalLineTo(18f)
                curveTo(19.1f, 21f, 20f, 20.1f, 20f, 19f)
                verticalLineTo(17f)
            }
        }.build()
    }

    val DownloadFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowDownloadFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Downward arrow shaft and arrowhead
                moveTo(12f, 3f)
                lineTo(12f, 15f)
                moveTo(7f, 10f)
                lineTo(12f, 15f)
                lineTo(17f, 10f)
                // Base tray
                moveTo(4f, 17f)
                verticalLineTo(19f)
                curveTo(4f, 20.1f, 4.9f, 21f, 6f, 21f)
                horizontalLineTo(18f)
                curveTo(19.1f, 21f, 20f, 20.1f, 20f, 19f)
                verticalLineTo(17f)
            }
        }.build()
    }

    val Browser: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowBrowserOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Outer circle
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f)
                close()
                // Equator
                moveTo(2f, 12f)
                horizontalLineTo(22f)
                // Longitude ellipse
                moveTo(12f, 2f)
                curveTo(9.5f, 5.5f, 8f, 8.5f, 8f, 12f)
                curveTo(8f, 15.5f, 9.5f, 18.5f, 12f, 22f)
                curveTo(14.5f, 18.5f, 16f, 15.5f, 16f, 12f)
                curveTo(16f, 8.5f, 14.5f, 5.5f, 12f, 2f)
            }
        }.build()
    }

    val BrowserFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowBrowserFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Outer circle with subtle fill and bold stroke
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.16f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.35f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2f)
                curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
                curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f)
                close()
            }
            // Equator and meridian lines with stroke only (no fill)
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.35f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Equator
                moveTo(2f, 12f)
                horizontalLineTo(22f)
                // Longitude ellipse
                moveTo(12f, 2f)
                curveTo(9.5f, 5.5f, 8f, 8.5f, 8f, 12f)
                curveTo(8f, 15.5f, 9.5f, 18.5f, 12f, 22f)
                curveTo(14.5f, 18.5f, 16f, 15.5f, 16f, 12f)
                curveTo(16f, 8.5f, 14.5f, 5.5f, 12f, 2f)
            }
        }.build()
    }

    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowSettingsOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Inner circle centered at (12, 12) with radius 3
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 15f)
                curveTo(13.6569f, 15f, 15f, 13.6569f, 15f, 12f)
                curveTo(15f, 10.3431f, 13.6569f, 9f, 12f, 9f)
                curveTo(10.3431f, 9f, 9f, 10.3431f, 9f, 12f)
                curveTo(9f, 13.6569f, 10.3431f, 15f, 12f, 15f)
                close()
            }
            // Symmetrical 1:1 outer gear teeth centered at (12, 12)
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19.40f, 13.77f)
                curveTo(19.49f, 13.19f, 19.55f, 12.59f, 19.55f, 12.00f)
                curveTo(19.55f, 11.41f, 19.49f, 10.81f, 19.40f, 10.23f)
                lineTo(21.54f, 8.79f)
                curveTo(21.73f, 8.66f, 21.78f, 8.42f, 21.66f, 8.22f)
                lineTo(19.66f, 5.16f)
                curveTo(19.54f, 4.97f, 19.27f, 4.89f, 19.05f, 4.97f)
                lineTo(16.56f, 5.85f)
                curveTo(16.04f, 5.51f, 15.48f, 5.21f, 14.87f, 4.99f)
                lineTo(14.49f, 2.64f)
                curveTo(14.46f, 2.43f, 14.25f, 2.27f, 14.00f, 2.27f)
                horizontalLineTo(10.00f)
                curveTo(9.75f, 2.27f, 9.54f, 2.43f, 9.51f, 2.64f)
                lineTo(9.13f, 4.99f)
                curveTo(8.52f, 5.21f, 7.96f, 5.51f, 7.44f, 5.85f)
                lineTo(4.95f, 4.97f)
                curveTo(4.72f, 4.89f, 4.46f, 4.97f, 4.34f, 5.16f)
                lineTo(2.34f, 8.22f)
                curveTo(2.21f, 8.42f, 2.27f, 8.66f, 2.46f, 8.79f)
                lineTo(4.60f, 10.23f)
                curveTo(4.51f, 10.82f, 4.45f, 11.42f, 4.45f, 12.00f)
                curveTo(4.45f, 12.58f, 4.51f, 13.18f, 4.60f, 13.77f)
                lineTo(2.46f, 15.21f)
                curveTo(2.27f, 15.34f, 2.21f, 15.58f, 2.34f, 15.78f)
                lineTo(4.34f, 18.84f)
                curveTo(4.46f, 19.03f, 4.73f, 19.11f, 4.95f, 19.03f)
                lineTo(7.44f, 18.15f)
                curveTo(7.96f, 18.49f, 8.52f, 18.79f, 9.13f, 19.01f)
                lineTo(9.51f, 21.36f)
                curveTo(9.54f, 21.57f, 9.75f, 21.73f, 10.00f, 21.73f)
                horizontalLineTo(14.00f)
                curveTo(14.25f, 21.73f, 14.46f, 21.57f, 14.49f, 21.36f)
                lineTo(14.87f, 19.01f)
                curveTo(15.48f, 18.79f, 16.04f, 18.49f, 16.56f, 18.15f)
                lineTo(19.05f, 19.03f)
                curveTo(19.28f, 19.11f, 19.54f, 19.03f, 19.66f, 18.84f)
                lineTo(21.66f, 15.78f)
                curveTo(21.78f, 15.58f, 21.73f, 15.34f, 21.54f, 15.21f)
                lineTo(19.40f, 13.77f)
                close()
            }
        }.build()
    }

    val SettingsFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowSettingsFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Symmetrical 1:1 outer gear teeth with subtle fill and bold stroke
            path(
                fill = SolidColor(Color.White.copy(alpha = 0.14f)),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.35f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19.40f, 13.77f)
                curveTo(19.49f, 13.19f, 19.55f, 12.59f, 19.55f, 12.00f)
                curveTo(19.55f, 11.41f, 19.49f, 10.81f, 19.40f, 10.23f)
                lineTo(21.54f, 8.79f)
                curveTo(21.73f, 8.66f, 21.78f, 8.42f, 21.66f, 8.22f)
                lineTo(19.66f, 5.16f)
                curveTo(19.54f, 4.97f, 19.27f, 4.89f, 19.05f, 4.97f)
                lineTo(16.56f, 5.85f)
                curveTo(16.04f, 5.51f, 15.48f, 5.21f, 14.87f, 4.99f)
                lineTo(14.49f, 2.64f)
                curveTo(14.46f, 2.43f, 14.25f, 2.27f, 14.00f, 2.27f)
                horizontalLineTo(10.00f)
                curveTo(9.75f, 2.27f, 9.54f, 2.43f, 9.51f, 2.64f)
                lineTo(9.13f, 4.99f)
                curveTo(8.52f, 5.21f, 7.96f, 5.51f, 7.44f, 5.85f)
                lineTo(4.95f, 4.97f)
                curveTo(4.72f, 4.89f, 4.46f, 4.97f, 4.34f, 5.16f)
                lineTo(2.34f, 8.22f)
                curveTo(2.21f, 8.42f, 2.27f, 8.66f, 2.46f, 8.79f)
                lineTo(4.60f, 10.23f)
                curveTo(4.51f, 10.82f, 4.45f, 11.42f, 4.45f, 12.00f)
                curveTo(4.45f, 12.58f, 4.51f, 13.18f, 4.60f, 13.77f)
                lineTo(2.46f, 15.21f)
                curveTo(2.27f, 15.34f, 2.21f, 15.58f, 2.34f, 15.78f)
                lineTo(4.34f, 18.84f)
                curveTo(4.46f, 19.03f, 4.73f, 19.11f, 4.95f, 19.03f)
                lineTo(7.44f, 18.15f)
                curveTo(7.96f, 18.49f, 8.52f, 18.79f, 9.13f, 19.01f)
                lineTo(9.51f, 21.36f)
                curveTo(9.54f, 21.57f, 9.75f, 21.73f, 10.00f, 21.73f)
                horizontalLineTo(14.00f)
                curveTo(14.25f, 21.73f, 14.46f, 21.57f, 14.49f, 21.36f)
                lineTo(14.87f, 19.01f)
                curveTo(15.48f, 18.79f, 16.04f, 18.49f, 16.56f, 18.15f)
                lineTo(19.05f, 19.03f)
                curveTo(19.28f, 19.11f, 19.54f, 19.03f, 19.66f, 18.84f)
                lineTo(21.66f, 15.78f)
                curveTo(21.78f, 15.58f, 21.73f, 15.34f, 21.54f, 15.21f)
                lineTo(19.40f, 13.77f)
                close()
            }
            // Inner circle cut-through (no fill)
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.35f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 15f)
                curveTo(13.6569f, 15f, 15f, 13.6569f, 15f, 12f)
                curveTo(15f, 10.3431f, 13.6569f, 9f, 12f, 9f)
                curveTo(10.3431f, 9f, 9f, 10.3431f, 9f, 12f)
                curveTo(9f, 13.6569f, 10.3431f, 15f, 12f, 15f)
                close()
            }
        }.build()
    }

    val Palette: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowPalette",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
                curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
                curveTo(12.83f, 21f, 13.5f, 20.33f, 13.5f, 19.5f)
                curveTo(13.5f, 19.11f, 13.35f, 18.76f, 13.11f, 18.49f)
                curveTo(12.88f, 18.23f, 12.73f, 17.88f, 12.73f, 17.5f)
                curveTo(12.73f, 16.67f, 13.4f, 16f, 14.23f, 16f)
                horizontalLineTo(16f)
                curveTo(18.76f, 16f, 21f, 13.76f, 21f, 11f)
                curveTo(21f, 6.58f, 16.97f, 3f, 12f, 3f)
                close()
            }
            path(fill = SolidColor(Color.White)) {
                moveTo(6.5f, 12f)
                curveTo(7.33f, 12f, 8f, 11.33f, 8f, 10.5f)
                curveTo(8f, 9.67f, 7.33f, 9f, 6.5f, 9f)
                curveTo(5.67f, 9f, 5f, 9.67f, 5f, 10.5f)
                curveTo(5f, 11.33f, 5.67f, 12f, 6.5f, 12f)
                close()
                moveTo(9.5f, 8f)
                curveTo(10.33f, 8f, 11f, 7.33f, 11f, 6.5f)
                curveTo(11f, 5.67f, 10.33f, 5f, 9.5f, 5f)
                curveTo(8.67f, 5f, 8f, 5.67f, 8f, 6.5f)
                curveTo(8f, 7.33f, 8.67f, 8f, 9.5f, 8f)
                close()
                moveTo(14.5f, 8f)
                curveTo(15.33f, 8f, 16f, 7.33f, 16f, 6.5f)
                curveTo(16f, 5.67f, 15.33f, 5f, 14.5f, 5f)
                curveTo(13.67f, 5f, 13f, 5.67f, 13f, 6.5f)
                curveTo(13f, 7.33f, 13.67f, 8f, 14.5f, 8f)
                close()
                moveTo(17.5f, 12f)
                curveTo(18.33f, 12f, 19f, 11.33f, 19f, 10.5f)
                curveTo(19f, 9.67f, 18.33f, 9f, 17.5f, 9f)
                curveTo(16.67f, 9f, 16f, 9.67f, 16f, 10.5f)
                curveTo(16f, 11.33f, 16.67f, 12f, 17.5f, 12f)
                close()
            }
        }.build()
    }

    val Home: ImageVector by lazy {
        ImageVector.Builder(
            name = "VidFlowHomeOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 10.5f)
                lineTo(12f, 3f)
                lineTo(21f, 10.5f)
                moveTo(5f, 9.5f)
                verticalLineTo(19f)
                curveTo(5f, 20.1f, 5.9f, 21f, 7f, 21f)
                horizontalLineTo(17f)
                curveTo(18.1f, 21f, 19f, 20.1f, 19f, 19f)
                verticalLineTo(9.5f)
                moveTo(9.5f, 21f)
                verticalLineTo(14.5f)
                curveTo(9.5f, 13.95f, 9.95f, 13.5f, 10.5f, 13.5f)
                horizontalLineTo(13.5f)
                curveTo(14.05f, 13.5f, 14.5f, 13.95f, 14.5f, 14.5f)
                verticalLineTo(21f)
            }
        }.build()
    }
}
