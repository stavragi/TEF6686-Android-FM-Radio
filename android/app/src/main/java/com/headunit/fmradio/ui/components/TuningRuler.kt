package com.headunit.fmradio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.headunit.fmradio.R
import com.headunit.fmradio.data.Band
import com.headunit.fmradio.ui.LayoutConfig
import com.headunit.fmradio.ui.theme.RadioTheme
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Horizontal dial across the FM band with a needle at [freqKhz].
 * Tap to jump, or drag to move the needle and tune when you let go.
 * [onPreview] reports the frequency under the finger while dragging (null when done).
 */
@Composable
fun TuningRuler(
    freqKhz: Int,
    band: Band,
    onTune: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onPreview: (Int?) -> Unit = {},
) {
    val colors = RadioTheme.colors
    val labelStyle = RadioTheme.typography.rulerLabel.copy(color = colors.textSecondary)
    val inset = RadioTheme.dimens.rulerInset
    val measurer = rememberTextMeasurer()
    val description = stringResource(R.string.tuning_ruler)

    var dragKhz by remember { mutableStateOf<Int?>(null) }
    val currentBand by rememberUpdatedState(band)
    val currentOnTune by rememberUpdatedState(onTune)
    val currentOnPreview by rememberUpdatedState(onPreview)

    Canvas(
        modifier
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { offset ->
                    currentOnTune(xToKhz(offset.x, size.width.toFloat(), inset.toPx(), currentBand))
                })
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragKhz = xToKhz(offset.x, size.width.toFloat(), inset.toPx(), currentBand)
                        currentOnPreview(dragKhz)
                    },
                    onDragEnd = {
                        dragKhz?.let(currentOnTune)
                        dragKhz = null
                        currentOnPreview(null)
                    },
                    onDragCancel = {
                        dragKhz = null
                        currentOnPreview(null)
                    },
                ) { change, _ ->
                    change.consume()
                    dragKhz = xToKhz(change.position.x, size.width.toFloat(), inset.toPx(), currentBand)
                    currentOnPreview(dragKhz)
                }
            },
    ) {
        val left = inset.toPx()
        val usable = size.width - 2 * left
        val span = (band.maxKhz - band.minKhz).coerceAtLeast(1)
        fun xOf(khz: Int): Float = left + (khz - band.minKhz).toFloat() / span * usable

        val tickBottom = size.height * 0.55f
        val firstMhz = ceil(band.minKhz / 1000.0).toInt()
        val lastMhz = band.maxKhz / 1000
        for (mhz in firstMhz..lastMhz) {
            val major = mhz % LayoutConfig.RULER_LABEL_EVERY_MHZ == 0
            val x = xOf(mhz * 1000)
            drawLine(
                color = colors.rulerTick,
                start = Offset(x, if (major) size.height * 0.12f else size.height * 0.3f),
                end = Offset(x, tickBottom),
                strokeWidth = 1.dp.toPx(),
            )
            if (major) {
                val text = measurer.measure(mhz.toString(), labelStyle)
                drawText(
                    textLayoutResult = text,
                    topLeft = Offset(x - text.size.width / 2f, size.height - text.size.height),
                )
            }
        }

        val needleX = xOf((dragKhz ?: freqKhz).coerceIn(band.minKhz, band.maxKhz))
        drawLine(
            color = colors.accent,
            start = Offset(needleX, 0f),
            end = Offset(needleX, tickBottom + 2.dp.toPx()),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun xToKhz(x: Float, width: Float, inset: Float, band: Band): Int {
    val usable = (width - 2 * inset).coerceAtLeast(1f)
    val fraction = ((x - inset) / usable).coerceIn(0f, 1f)
    val steps = (fraction * (band.maxKhz - band.minKhz) / band.stepKhz).roundToInt()
    return (band.minKhz + steps * band.stepKhz).coerceIn(band.minKhz, band.maxKhz)
}
