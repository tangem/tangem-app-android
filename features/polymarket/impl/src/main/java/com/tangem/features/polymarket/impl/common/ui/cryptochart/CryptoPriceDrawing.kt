@file:Suppress("MagicNumber")

package com.tangem.features.polymarket.impl.common.ui.cryptochart

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Point
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.TimeRange

internal fun DrawScope.drawCryptoPrice(points: List<Point>, range: TimeRange, scale: CryptoChartScale, color: Color) {
    val path = Path()
    val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.24f), Color.Transparent))
    val stroke = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun x(point: Point): Float = range.x(point.timestampMillis) * size.width
    fun y(price: Double): Float = scale.y(price) * size.height
    clipRect {
        points.forEachRun { run ->
            // More points than pixels draw the same line as the few that bound each pixel column.
            val line = CryptoLineDecimation.decimate(points = run, columnWidth = 1f, x = ::x, value = { it.price })
            path.reset()
            path.moveTo(x(line.first()), y(line.first().price))
            for (index in 1 until line.size) {
                val previous = line[index - 1]
                val current = line[index]
                val third = (current.timestampMillis - previous.timestampMillis) / 3.0
                val leaving = previous.price + CryptoLineCurve.tangent(index - 1, line) * third
                val arriving = current.price - CryptoLineCurve.tangent(index, line) * third
                val width = x(current) - x(previous)
                path.cubicTo(
                    x1 = x(previous) + width / 3,
                    y1 = y(leaving),
                    x2 = x(current) - width / 3,
                    y2 = y(arriving),
                    x3 = x(current),
                    y3 = y(current.price),
                )
            }
            drawPath(path, color, style = stroke)
            path.lineTo(x(line.last()), size.height)
            path.lineTo(x(line.first()), size.height)
            path.close()
            drawPath(path, fill)
        }
    }
    points.lastOrNull()?.let { latest -> drawCircle(color, 3.dp.toPx(), Offset(x(latest), y(latest.price))) }
}

/** Calls [action] with each stretch of points that has no gap inside it. */
private inline fun List<Point>.forEachRun(action: (List<Point>) -> Unit) {
    var start = 0
    for (index in 1..size) {
        if (index == size || this[index].isSegmentStart) {
            if (index > start) action(subList(start, index))
            start = index
        }
    }
}