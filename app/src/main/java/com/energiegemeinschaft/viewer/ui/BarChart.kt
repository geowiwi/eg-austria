package com.energiegemeinschaft.viewer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** One stacked bar: [bottom] (community) + [top] (rest). Null = no data yet. */
data class Bar(val label: String, val bottom: Double?, val top: Double?, val detail: String)

@Composable
fun StackedBarChart(
    bars: List<Bar>,
    bottomColor: Pair<Color, Color>,
    topColor: Pair<Color, Color>,
    modifier: Modifier = Modifier,
) {
    var selected by remember(bars) { mutableStateOf<Int?>(null) }
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val highlight = MaterialTheme.colorScheme.primary

    Column(modifier) {
        Text(
            text = selected?.let { bars.getOrNull(it)?.detail } ?: "Balken antippen für Details",
            style = MaterialTheme.typography.bodySmall,
            color = axisColor,
            minLines = 2,
        )
        androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .pointerInput(bars) {
                    detectTapGestures { pos ->
                        val left = 40.dp.toPx()
                        val slot = (size.width - left) / bars.size.coerceAtLeast(1)
                        val i = floor((pos.x - left) / slot).toInt()
                        selected = if (i in bars.indices && i != selected) i else null
                    }
                },
        ) {
            if (bars.isEmpty()) return@Canvas
            val left = 40.dp.toPx()
            val bottomPad = 18.dp.toPx()
            val chartH = size.height - bottomPad
            val max = bars.maxOf { (it.bottom ?: 0.0) + (it.top ?: 0.0) }
            val (step, top) = niceScale(max)
            val slot = (size.width - left) / bars.size
            val barW = (slot * 0.7f).coerceAtMost(28.dp.toPx())
            val labelStyle = TextStyle(fontSize = 10.sp, color = axisColor, fontFamily = Montserrat)

            // Grid + y labels
            var v = 0.0
            while (v <= top + 1e-9) {
                val y = (chartH - v / top * chartH).toFloat()
                drawLine(gridColor, Offset(left, y), Offset(size.width, y), 1f,
                    pathEffect = if (v == 0.0) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawLabel(measurer, axisLabel(v, step), labelStyle, Offset(0f, y - 7.sp.toPx()))
                v += step
            }

            val labelEvery = ceil(bars.size / 12.0).toInt().coerceAtLeast(1)
            bars.forEachIndexed { i, b ->
                val x = left + slot * i + (slot - barW) / 2
                val bh = ((b.bottom ?: 0.0) / top * chartH).toFloat()
                val th = ((b.top ?: 0.0) / top * chartH).toFloat()
                val radius = CornerRadius(3.dp.toPx())
                if (th > 0) drawRoundRect(gradient(topColor, chartH - bh - th, chartH - bh), Offset(x, chartH - bh - th), Size(barW, th), radius)
                if (bh > 0) drawRoundRect(gradient(bottomColor, chartH - bh, chartH), Offset(x, chartH - bh), Size(barW, bh), radius)
                if (b.bottom == null && b.top == null) {
                    drawLine(gridColor, Offset(x, chartH - 2), Offset(x + barW, chartH - 2), 3f)
                }
                if (i == selected) {
                    drawRoundRect(highlight, Offset(x - 2, chartH - bh - th - 2), Size(barW + 4, bh + th + 4), radius,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
                if (i % labelEvery == 0) {
                    drawLabel(measurer, b.label, labelStyle, Offset(left + slot * i + slot / 2 - 6.sp.toPx(), chartH + 3.dp.toPx()))
                }
            }
        }
    }
}

private fun gradient(c: Pair<Color, Color>, top: Float, bottom: Float) =
    androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.first, c.second), startY = top, endY = bottom)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabel(
    m: TextMeasurer, text: String, style: TextStyle, at: Offset,
) = drawText(m, text, at, style)

/** Shows as many decimals as the axis step needs (0,025 → 3), but none for whole numbers. */
internal fun axisLabel(v: Double, step: Double = 1.0): String {
    if (v == 0.0) return "0"
    val digits = if (v == floor(v)) 0 else (0..4).first { d -> val f = 10.0.pow(d); kotlin.math.abs(step * f - kotlin.math.round(step * f)) < 1e-9 }
    return "%.${digits}f".format(v).replace('.', ',')
}

/** Returns (step, top) so the y axis ends on a round number with 3–5 lines. */
internal fun niceScale(max: Double): Pair<Double, Double> {
    if (max <= 0) return 1.0 to 1.0
    val raw = max / 5
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
    return step to ceil(max / step) * step
}
