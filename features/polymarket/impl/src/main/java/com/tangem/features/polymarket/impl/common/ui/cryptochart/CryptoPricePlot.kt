@file:Suppress("MagicNumber")

package com.tangem.features.polymarket.impl.common.ui.cryptochart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.haze.ProvideHaze
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart.Snapshot

@Composable
@Suppress("LongParameterList", "LongMethod")
internal fun CryptoPricePlot(
    snapshot: Snapshot,
    targetLabel: TextReference,
    emptyLabel: TextReference,
    formatPrice: (Double, Int) -> String,
    formatTime: (Long) -> String,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
    liveFrame: State<CryptoChartFrame>? = null,
) {
    val initial = remember(snapshot) { CryptoChartFrame.from(snapshot) }
    val frame = liveFrame ?: rememberUpdatedState(initial)
    val isEmpty by remember(frame) { derivedStateOf { frame.value.points.isEmpty() } }
    val style = TangemTheme.typography3.caption.medium.copy(color = TangemTheme.colors3.text.secondary)
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val labels = remember(measurer, style, formatPrice) { CryptoPriceLabels(measurer, style, formatPrice) }
    val labelSize = remember(labels, snapshot.points, snapshot.targetPrice, snapshot.minimumPriceSpan) {
        labels.widest(snapshot).size
    }
    val density = LocalDensity.current
    val labelHeight = with(density) { labelSize.height.toDp() }
    val axisWidth = with(density) { labelSize.width.toDp() }
    val plotHeight = if (isCompact) {
        124.dp
    } else {
        maxOf(364.dp, labelHeight * CryptoPriceScale.MAXIMUM_INTERVALS * 1.5f)
    }
    val lineColor = TangemTheme.colors3.border.accent.yellow
    val gridColor = TangemTheme.colors3.border.primary
    val background = if (isCompact) TangemTheme.colors3.bg.secondary else TangemTheme.colors3.bg.primary
    ProvideHaze {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(plotHeight).semantics {
                        initial.points.lastOrNull()?.let { point ->
                            contentDescription = listOf(
                                formatPrice(point.price, initial.scale.fractionDigits),
                                formatTime(point.timestampMillis),
                            ).filter(String::isNotEmpty).joinToString()
                        }
                    },
                ) {
                    Canvas(
                        Modifier.matchParentSize().hazeSourceTangem().background(background)
                            .padding(vertical = labelHeight / 2).clearAndSetSemantics {},
                    ) {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                        val current = frame.value
                        current.scale.forEachTick { value, _, alpha ->
                            val y = current.scale.y(value) * size.height
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = dash,
                                alpha = alpha,
                            )
                        }
                        drawCryptoPrice(
                            points = current.points,
                            range = current.range,
                            scale = current.scale,
                            color = lineColor,
                        )
                    }
                    if (isEmpty) {
                        Text(
                            text = emptyLabel.resolveReference(),
                            modifier = Modifier.align(Alignment.Center),
                            color = TangemTheme.colors3.text.secondary,
                            style = TangemTheme.typography3.caption.medium,
                        )
                    } else if (snapshot.targetPrice != null) {
                        CryptoChartTarget(
                            price = snapshot.targetPrice,
                            label = targetLabel,
                            frame = frame,
                            labelHeight = labelHeight,
                        )
                    }
                    if (liveFrame != null) {
                        CryptoChartScrubber(
                            frame = frame,
                            formatPrice = formatPrice,
                            formatTime = formatTime,
                            modifier = Modifier.matchParentSize().padding(vertical = labelHeight / 2),
                        )
                    }
                }
                if (!isCompact) {
                    Canvas(Modifier.width(axisWidth).height(plotHeight).clearAndSetSemantics {}) {
                        val scale = frame.value.scale
                        val gridHeight = size.height - labelHeight.toPx()
                        scale.forEachTick { value, fractionDigits, alpha ->
                            val label = labels.label(value, fractionDigits)
                            val lineY = labelHeight.toPx() / 2 + scale.y(value) * gridHeight
                            drawText(
                                textLayoutResult = label,
                                topLeft = Offset(size.width - label.size.width, lineY - label.size.height / 2f),
                                alpha = alpha,
                            )
                        }
                    }
                }
            }
            if (!isCompact) {
                CryptoChartDates(
                    frame = frame,
                    formatTime = formatTime,
                    modifier = Modifier.fillMaxWidth().padding(end = axisWidth + 8.dp),
                )
            }
        }
    }
}

/**
 * Measured axis labels, kept per grid value: the scale stands still most of the time, so a frame should format and
 * measure only a value it has not shown yet.
 */
private class CryptoPriceLabels(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val formatPrice: (Double, Int) -> String,
) {
    private val cache = HashMap<Key, TextLayoutResult>()

    fun label(value: Double, fractionDigits: Int): TextLayoutResult {
        if (cache.size >= CACHE_LIMIT) cache.clear()
        return cache.getOrPut(Key(value, fractionDigits)) { measure(value, fractionDigits) }
    }

    /** A label no narrower than any the scale may show for these prices, so the axis keeps its width. */
    fun widest(snapshot: Snapshot): TextLayoutResult {
        val lowest = snapshot.points.minOfOrNull { it.price } ?: snapshot.targetPrice ?: 0.0
        val highest = snapshot.points.maxOfOrNull { it.price } ?: lowest
        val widest = highest + (highest - lowest) + snapshot.minimumPriceSpan
        // The scale reads its minimum step off the highest price, which may need more digits than the widest.
        val fractionDigits = CryptoPriceScale.axisFractionDigits(
            minimumSpan = snapshot.minimumPriceSpan,
            minimumStep = minOf(CryptoPriceScale.minimumStepFor(highest), CryptoPriceScale.minimumStepFor(widest)),
        )
        return measure(widest, fractionDigits)
    }

    private fun measure(value: Double, fractionDigits: Int): TextLayoutResult =
        measurer.measure(formatPrice(value, fractionDigits), style)

    private data class Key(val value: Double, val fractionDigits: Int)

    private companion object {
        const val CACHE_LIMIT = 64
    }
}

@Composable
private fun CryptoChartDates(
    frame: State<CryptoChartFrame>,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val style = TangemTheme.typography3.caption.medium.copy(color = TangemTheme.colors3.text.secondary)
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val labels = remember(measurer, style, formatTime) { CryptoTimeLabels(measurer, style, formatTime) }
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    Canvas(modifier.height(height).clearAndSetSemantics {}) {
        val range = frame.value.range
        val step = CryptoTimeAxis.stepMillis(
            plotWidth = size.width,
            visibleMillis = range.endMillis - range.startMillis,
            labelWidth = labels.width(range.endMillis),
            minimumGap = 12.dp.toPx(),
        )
        var tick = CryptoTimeAxis.firstTick(range.startMillis, step)
        var shown = 0
        while (tick <= range.endMillis && shown < CryptoTimeAxis.MAXIMUM_LABELS) {
            val label = labels.label(tick)
            val centerX = range.x(tick) * size.width
            val alpha = CryptoTimeAxis.labelAlpha(
                centerX = centerX,
                labelWidth = label.size.width.toFloat(),
                plotWidth = size.width,
                fadeInDistance = 16.dp.toPx(),
            )
            if (alpha > 0f) drawText(label, topLeft = Offset(centerX - label.size.width / 2f, 0f), alpha = alpha)
            tick += step
            shown++
        }
    }
}

/** Measured time labels, kept per moment: a label travels across the plot for many frames. */
private class CryptoTimeLabels(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val formatTime: (Long) -> String,
) {
    private val cache = HashMap<Long, TextLayoutResult>()
    private var width: Float? = null

    fun label(timestampMillis: Long): TextLayoutResult {
        if (cache.size >= CACHE_LIMIT) cache.clear()
        return cache.getOrPut(timestampMillis) { measurer.measure(formatTime(timestampMillis), style) }
    }

    /** Labels of one chart are as good as equally wide, so the step is chosen by the first one measured. */
    fun width(timestampMillis: Long): Float = width ?: label(timestampMillis).size.width.toFloat().also { width = it }

    private companion object {
        const val CACHE_LIMIT = 64
    }
}