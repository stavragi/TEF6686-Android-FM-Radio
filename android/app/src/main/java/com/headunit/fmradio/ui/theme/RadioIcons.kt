package com.headunit.fmradio.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The few icons the screen needs, drawn on a 24×24 grid. Kept here instead of
 * pulling in the large material-icons library. Colour comes from the Icon tint.
 */
object RadioIcons {
    val SeekDown: ImageVector by lazy {
        icon("SeekDown") {
            filled {
                moveTo(4f, 6f); lineTo(6f, 6f); lineTo(6f, 18f); lineTo(4f, 18f); close()
                moveTo(13f, 6f); lineTo(6.5f, 12f); lineTo(13f, 18f); close()
                moveTo(20f, 6f); lineTo(13.5f, 12f); lineTo(20f, 18f); close()
            }
        }
    }

    val SeekUp: ImageVector by lazy {
        icon("SeekUp") {
            filled {
                moveTo(20f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(20f, 18f); close()
                moveTo(11f, 6f); lineTo(17.5f, 12f); lineTo(11f, 18f); close()
                moveTo(4f, 6f); lineTo(10.5f, 12f); lineTo(4f, 18f); close()
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") { stroked { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) } }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") { stroked { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) } }
    }

    val Add: ImageVector by lazy {
        icon("Add") { stroked { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }
    }

    /** Gear with 8 teeth and a hole in the middle. */
    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                for (tooth in 0 until 8) {
                    val base = tooth * 45f
                    gearPoint(base - 12f, 7.6f, first = tooth == 0)
                    gearPoint(base - 7f, 10.6f)
                    gearPoint(base + 7f, 10.6f)
                    gearPoint(base + 12f, 7.6f)
                }
                close()
                circle(12f, 12f, 3.2f)
            }
        }
    }
}

private fun PathBuilder.gearPoint(degrees: Float, radius: Float, first: Boolean = false) {
    val rad = Math.toRadians(degrees.toDouble())
    val x = 12f + radius * cos(rad).toFloat()
    val y = 12f + radius * sin(rad).toFloat()
    if (first) moveTo(x, y) else lineTo(x, y)
}

private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

private fun ImageVector.Builder.filled(block: PathBuilder.() -> Unit) {
    path(fill = SolidColor(Color.Black), pathBuilder = block)
}

private fun ImageVector.Builder.stroked(block: PathBuilder.() -> Unit) {
    path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2.5f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
    arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
    close()
}
