package com.losmi.findmybus.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Small line-art icons the core Material set lacks. All are 24×24 and tinted by the caller. */
object TelemetryIcons {
    val Sun by lazy {
        icon("Sun") {
            moveTo(8f, 12f); arcToRelative(4f, 4f, 0f, true, true, 8f, 0f)
            arcToRelative(4f, 4f, 0f, true, true, -8f, 0f); close()
            moveTo(12f, 2f); verticalLineTo(4f); moveTo(12f, 20f); verticalLineTo(22f)
            moveTo(2f, 12f); horizontalLineTo(4f); moveTo(20f, 12f); horizontalLineTo(22f)
            moveTo(5f, 5f); lineTo(6.5f, 6.5f); moveTo(17.5f, 17.5f); lineTo(19f, 19f)
            moveTo(5f, 19f); lineTo(6.5f, 17.5f); moveTo(17.5f, 6.5f); lineTo(19f, 5f)
        }
    }

    val Moon by lazy {
        icon("Moon") {
            moveTo(10f, 3f)
            arcToRelative(9f, 9f, 0f, true, false, 11f, 11f)
            arcToRelative(8f, 8f, 0f, false, true, -11f, -11f); close()
        }
    }

    val Book by lazy {
        icon("Book") {
            moveTo(12f, 6f); lineTo(8f, 4f); horizontalLineTo(2f); verticalLineTo(18f)
            horizontalLineTo(8f); lineTo(12f, 20f); lineTo(16f, 18f); horizontalLineTo(22f)
            verticalLineTo(4f); horizontalLineTo(16f); close()
            moveTo(12f, 6f); verticalLineTo(20f)
        }
    }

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
