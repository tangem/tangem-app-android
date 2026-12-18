package com.tangem.features.polymarket.impl.common.positions

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.messagebubble.TangemMessageBubble
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.toBubbleVariant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun PolymarketPredictions(
    bets: ImmutableList<PolymarketBetUM>,
    onCashOutClick: (PolymarketBetUM) -> Unit,
    modifier: Modifier = Modifier,
    title: TextReference? = null,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            modifier = Modifier.semantics { heading() },
            text = (title ?: resourceReference(R.string.prediction_history_your_prediction)).resolveReference(),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
            maxLines = if (title == null) 1 else Int.MAX_VALUE,
        )
        bets.forEachIndexed { index, bet ->
            key(bet.assetId) {
                if (index > 0) HorizontalDivider(thickness = 1.dp, color = TangemTheme.colors3.border.primary)
                BetRow(bet = bet, onCashOutClick = { onCashOutClick(bet) })
            }
        }
    }
}

@Composable
private fun BetRow(bet: PolymarketBetUM, onCashOutClick: () -> Unit) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        measurePolicy = BetRowMeasurePolicy,
        content = {
            TangemMessageBubble(
                text = bet.outcome,
                variant = bet.accent.toBubbleVariant(),
            )
            BetMetrics(
                bet = bet,
                modifier = Modifier.semantics(mergeDescendants = true) {},
            )
            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X7,
                text = bet.cashOut,
                isEnabled = bet.isCashOutEnabled,
                onClick = onCashOutClick,
            )
        },
    )
}

@Composable
private fun BetMetrics(bet: PolymarketBetUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        bet.shares?.let { shares ->
            Text(
                text = shares.resolveReference(),
                color = TangemTheme.colors3.text.primary,
                style = TangemTheme.typography3.caption.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (val value = bet.value) {
            is PolymarketBetUM.Value.Change -> TangemPriceChange(state = value.state)
            is PolymarketBetUM.Value.Status -> Text(
                text = value.text.resolveReference(),
                color = TangemTheme.colors3.text.tertiary,
                style = TangemTheme.typography3.caption.medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal data class BetRowSizes(
    val bubble: IntSize,
    val metrics: IntSize,
    val action: IntSize,
)

internal data class BetRowGaps(
    val bubbleMetrics: Int,
    val action: Int,
    val tier: Int,
)

internal data class BetRowPlacement(
    val width: Int,
    val height: Int,
    val bubble: IntOffset,
    val metrics: IntOffset,
    val action: IntOffset,
)

/**
 * Places outcome bubble, shares/P&L metrics and cash-out action in a single row when all three fit without
 * clipping; otherwise stacks the outcome bubble above metrics + action (or stacks all three on very narrow /
 * large-font layouts). Implements intrinsics directly without subcomposition so `TangemModal` measures sheet
 * height accurately.
 */
private object BetRowMeasurePolicy : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val (bubbleMeasurable, metricsMeasurable, actionMeasurable) = measurables
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val bubble = bubbleMeasurable.measure(childConstraints)
        val metrics = metricsMeasurable.measure(childConstraints)
        val action = actionMeasurable.measure(childConstraints)
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val placement = resolveBetRowPlacement(
            maxWidth = maxWidth,
            sizes = BetRowSizes(
                bubble = IntSize(bubble.width, bubble.height),
                metrics = IntSize(metrics.width, metrics.height),
                action = IntSize(action.width, action.height),
            ),
            gaps = gaps(),
        )
        val width = constraints.constrainWidth(placement.width)
        val height = constraints.constrainHeight(placement.height)
        return layout(width, height) {
            bubble.placeRelative(placement.bubble)
            metrics.placeRelative(placement.metrics)
            action.placeRelative(placement.action)
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        intrinsicHeight(measurables, width) { intrinsic, w -> intrinsic.minIntrinsicHeight(w) }

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        intrinsicHeight(measurables, width) { intrinsic, w -> intrinsic.maxIntrinsicHeight(w) }

    private inline fun IntrinsicMeasureScope.intrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
        heightOf: (IntrinsicMeasurable, Int) -> Int,
    ): Int {
        val (bubble, metrics, action) = measurables
        val maxWidth = if (width == Constraints.Infinity) Int.MAX_VALUE else width
        return resolveBetRowPlacement(
            maxWidth = maxWidth,
            sizes = BetRowSizes(
                bubble = IntSize(bubble.maxIntrinsicWidth(Constraints.Infinity), heightOf(bubble, width)),
                metrics = IntSize(metrics.maxIntrinsicWidth(Constraints.Infinity), heightOf(metrics, width)),
                action = IntSize(action.maxIntrinsicWidth(Constraints.Infinity), heightOf(action, width)),
            ),
            gaps = gaps(),
        ).height
    }

    private fun IntrinsicMeasureScope.gaps(): BetRowGaps = BetRowGaps(
        bubbleMetrics = BubbleMetricsGap.roundToPx(),
        action = ActionGap.roundToPx(),
        tier = TierGap.roundToPx(),
    )
}

internal fun resolveBetRowPlacement(maxWidth: Int, sizes: BetRowSizes, gaps: BetRowGaps): BetRowPlacement {
    val singleRowWidth =
        sizes.bubble.width.toLong() + gaps.bubbleMetrics + sizes.metrics.width + gaps.action + sizes.action.width
    val isBounded = maxWidth != Int.MAX_VALUE

    if (singleRowWidth <= maxWidth.toLong()) {
        val rowWidth = if (isBounded) maxWidth else singleRowWidth.toInt()
        val leftHeight = maxOf(sizes.bubble.height, sizes.metrics.height)
        val totalHeight = maxOf(leftHeight, sizes.action.height)
        val leftTop = (totalHeight - leftHeight) / 2
        return BetRowPlacement(
            width = rowWidth,
            height = totalHeight,
            bubble = IntOffset(x = 0, y = leftTop + (leftHeight - sizes.bubble.height)),
            metrics = IntOffset(
                x = sizes.bubble.width + gaps.bubbleMetrics,
                y = leftTop + (leftHeight - sizes.metrics.height),
            ),
            action = IntOffset(
                x = (rowWidth - sizes.action.width).coerceAtLeast(0),
                y = (totalHeight - sizes.action.height) / 2,
            ),
        )
    }

    val secondTierWidth = sizes.metrics.width.toLong() + gaps.action + sizes.action.width
    if (secondTierWidth <= maxWidth.toLong()) {
        val rowWidth = maxWidth
        val secondTierTop = sizes.bubble.height + gaps.tier
        val secondTierHeight = maxOf(sizes.metrics.height, sizes.action.height)
        return BetRowPlacement(
            width = rowWidth,
            height = secondTierTop + secondTierHeight,
            bubble = IntOffset.Zero,
            metrics = IntOffset(x = 0, y = secondTierTop + (secondTierHeight - sizes.metrics.height) / 2),
            action = IntOffset(
                x = (rowWidth - sizes.action.width).coerceAtLeast(0),
                y = secondTierTop + (secondTierHeight - sizes.action.height) / 2,
            ),
        )
    }

    val metricsTop = sizes.bubble.height + gaps.tier
    val actionTop = metricsTop + sizes.metrics.height + gaps.tier
    return BetRowPlacement(
        width = maxWidth,
        height = actionTop + sizes.action.height,
        bubble = IntOffset.Zero,
        metrics = IntOffset(x = 0, y = metricsTop),
        action = IntOffset(x = (maxWidth - sizes.action.width).coerceAtLeast(0), y = actionTop),
    )
}

private val BubbleMetricsGap = 4.dp
private val ActionGap = 12.dp
private val TierGap = 8.dp

@Preview(name = "Light", widthDp = 360, showBackground = true)
@Preview(name = "Dark", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Narrow Large Font", widthDp = 320, fontScale = 1.5f, showBackground = true)
@Composable
private fun PolymarketPredictionsPreview() {
    TangemThemePreviewRedesign {
        PolymarketPredictions(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.secondary)
                .padding(16.dp),
            bets = persistentListOf(
                PolymarketBetUM(
                    marketId = "market",
                    assetId = "home",
                    outcome = stringReference("HOM"),
                    accent = PolymarketOutcomeAccent.Info,
                    shares = stringReference("2.38 Shares"),
                    value = PolymarketBetUM.Value.Change(
                        TangemPriceChange.State(stringReference("$1.12 (+12.00%)"), TangemPriceChange.Direction.Up),
                    ),
                    cashOut = stringReference("Cash Out · $1.12"),
                    isCashOutEnabled = true,
                ),
                PolymarketBetUM(
                    marketId = "exact-score",
                    assetId = "exact-score-yes",
                    outcome = stringReference("Chelsea FC 0 - 0 Manchester United FC"),
                    accent = PolymarketOutcomeAccent.Info,
                    shares = stringReference("2.38 Shares"),
                    value = PolymarketBetUM.Value.Change(
                        TangemPriceChange.State(stringReference("$1.12 (+12.00%)"), TangemPriceChange.Direction.Up),
                    ),
                    cashOut = stringReference("Cash Out · $1.12"),
                    isCashOutEnabled = true,
                ),
                PolymarketBetUM(
                    marketId = "market",
                    assetId = "draw",
                    outcome = stringReference("Draw"),
                    accent = PolymarketOutcomeAccent.Neutral,
                    shares = null,
                    value = PolymarketBetUM.Value.Status(
                        resourceReference(R.string.prediction_crypto_confirming_order),
                    ),
                    cashOut = resourceReference(R.string.prediction_cash_out),
                    isCashOutEnabled = false,
                ),
            ),
            onCashOutClick = {},
        )
    }
}