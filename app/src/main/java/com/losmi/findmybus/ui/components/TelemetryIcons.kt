package com.losmi.findmybus.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small line-art icons the core Material set lacks. All are 24×24 and tinted by the caller. */
object TelemetryIcons {
    val Dashboard: ImageVector by lazy {
        icon("Dashboard") {
            moveTo(4f, 4f); horizontalLineTo(10f); verticalLineTo(12f); horizontalLineTo(4f); close()
            moveTo(14f, 4f); horizontalLineTo(20f); verticalLineTo(8f); horizontalLineTo(14f); close()
            moveTo(14f, 12f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(14f); close()
            moveTo(4f, 16f); horizontalLineTo(10f); verticalLineTo(20f); horizontalLineTo(4f); close()
        }
    }

    val Bus: ImageVector by lazy {
        icon("Bus") {
            moveTo(6f, 3f); horizontalLineTo(18f)
            arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
            verticalLineTo(17f); horizontalLineTo(4f); verticalLineTo(5f)
            arcToRelative(2f, 2f, 0f, false, true, 2f, -2f); close()
            moveTo(4f, 11f); horizontalLineTo(20f)
            moveTo(4f, 7f); horizontalLineTo(20f)
            moveTo(7f, 17f); verticalLineTo(20f)
            moveTo(17f, 17f); verticalLineTo(20f)
            moveTo(7.5f, 14f); horizontalLineTo(8.5f)
            moveTo(15.5f, 14f); horizontalLineTo(16.5f)
        }
    }

    val Stats: ImageVector by lazy {
        icon("Stats") {
            moveTo(4f, 20f); horizontalLineTo(20f)
            moveTo(6f, 16f); verticalLineTo(11f)
            moveTo(10f, 16f); verticalLineTo(6f)
            moveTo(14f, 16f); verticalLineTo(9f)
            moveTo(18f, 16f); verticalLineTo(4f)
        }
    }

    val Filter: ImageVector by lazy {
        icon("Filter") {
            moveTo(4f, 6f); horizontalLineTo(20f)
            moveTo(7f, 12f); horizontalLineTo(17f)
            moveTo(10f, 18f); horizontalLineTo(14f)
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            moveTo(11f, 4f)
            arcToRelative(7f, 7f, 0f, true, true, 0f, 14f)
            arcToRelative(7f, 7f, 0f, true, true, 0f, -14f); close()
            moveTo(16f, 16f); lineTo(20f, 20f)
        }
    }

    val Sync: ImageVector by lazy {
        icon("Sync") {
            moveTo(20f, 11f)
            arcTo(8f, 8f, 0f, false, false, 5.5f, 7f)
            moveTo(4f, 13f)
            arcTo(8f, 8f, 0f, false, false, 18.5f, 17f)
            moveTo(5f, 3f); verticalLineTo(7.5f); horizontalLineTo(9.5f)
            moveTo(19f, 21f); verticalLineTo(16.5f); horizontalLineTo(14.5f)
        }
    }

    private fun icon(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
            strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
            pathBuilder = block
        ).build()
}
