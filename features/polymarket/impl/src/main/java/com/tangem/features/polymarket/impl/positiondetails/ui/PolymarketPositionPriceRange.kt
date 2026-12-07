package com.tangem.features.polymarket.impl.positiondetails.ui

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.TangemColorPalette
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.PriceMark
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.PriceRange
import kotlin.math.roundToInt

private val TrackHeight = 6.dp
private val TrackAreaHeight = 16.dp
private val DotDiameter = 10.dp
private val DotShadowOffsetY = 1.dp
private val DotShadowExtraRadius = 1.5.dp
private val LabelSpacing = 4.dp
private const val DOT_SHADOW_ALPHA = 0.25f
private const val MARK_SEPARATOR = " \u00B7 "

private enum class PriceDirection { Flat, Up, Down }

@Composable
internal fun PolymarketPositionPriceRange(state: PriceRange, modifier: Modifier = Modifier) {
    val direction = when {
        state.now.position > state.bought.position -> PriceDirection.Up
        state.now.position < state.bought.position -> PriceDirection.Down
        else -> PriceDirection.Flat
    }
    val boughtPosition by animateFloatAsState(targetValue = state.bought.position, label = "priceRangeBought")
    val nowPosition by animateFloatAsState(targetValue = state.now.position, label = "priceRangeNow")

    TangemSurface(
        modifier = modifier.fillMaxWidth(),
        color = TangemTheme.colors3.bg.secondary,
        shape = PolymarketCardShape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResourceSafe(R.string.prediction_positions_price_changes),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
                maxLines = 1,
            )
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PriceScaleRow(minLabel = state.minLabel, maxLabel = state.maxLabel)
                    PriceRangeTrack(
                        boughtPosition = boughtPosition,
                        nowPosition = nowPosition,
                        direction = direction,
                    )
                    PriceRangeMarkers(
                        bought = state.bought,
                        now = state.now,
                        boughtPosition = boughtPosition,
                        nowPosition = nowPosition,
                        direction = direction,
                    )
                }
            }
        }
    }
}

@Composable
private fun PriceScaleRow(minLabel: TextReference, maxLabel: TextReference) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = minLabel.resolveReference(),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
        )
        Text(
            text = maxLabel.resolveReference(),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PriceRangeTrack(boughtPosition: Float, nowPosition: Float, direction: PriceDirection) {
    val trackColor = TangemTheme.colors3.bg.transparent.primary
    val segmentColor = when (direction) {
        PriceDirection.Up -> TangemTheme.colors3.bg.brand
        PriceDirection.Down -> TangemTheme.colors3.bg.accent.red
        PriceDirection.Flat -> Color.Transparent
    }
    val dotColor = TangemColorPalette.Base.white
    val shadowColor = TangemColorPalette.Base.black.copy(alpha = DOT_SHADOW_ALPHA)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(TrackAreaHeight),
    ) {
        val trackHeightPx = TrackHeight.toPx()
        val trackTop = (size.height - trackHeightPx) / 2f
        val trackRadius = CornerRadius(trackHeightPx / 2f)
        val dotDiameterPx = DotDiameter.toPx()
        val dotRadiusPx = dotDiameterPx / 2f
        val centerY = size.height / 2f

        drawRoundRect(
            color = trackColor,
            topLeft = Offset(x = 0f, y = trackTop),
            size = Size(width = size.width, height = trackHeightPx),
            cornerRadius = trackRadius,
        )

        val boughtX = markerX(position = boughtPosition, width = size.width, dotDiameter = dotDiameterPx)
        val nowX = markerX(position = nowPosition, width = size.width, dotDiameter = dotDiameterPx)

        if (direction != PriceDirection.Flat) {
            val startX = minOf(boughtX, nowX)
            val endX = maxOf(boughtX, nowX)
            val segmentWidth = (endX - startX).coerceAtLeast(0f)
            if (segmentWidth > 0f) {
                drawRoundRect(
                    color = segmentColor,
                    topLeft = Offset(x = startX, y = trackTop),
                    size = Size(width = segmentWidth, height = trackHeightPx),
                    cornerRadius = trackRadius,
                )
            }
        }

        val dots = if (direction == PriceDirection.Flat) listOf(nowX) else listOf(boughtX, nowX)
        val shadowOffsetY = DotShadowOffsetY.toPx()
        val shadowRadius = dotRadiusPx + DotShadowExtraRadius.toPx()
        dots.forEach { dotX ->
            drawCircle(
                color = shadowColor,
                radius = shadowRadius,
                center = Offset(x = dotX, y = centerY + shadowOffsetY),
            )
            drawCircle(
                color = dotColor,
                radius = dotRadiusPx,
                center = Offset(x = dotX, y = centerY),
            )
        }
    }
}

@Composable
private fun PriceRangeMarkers(
    bought: PriceMark,
    now: PriceMark,
    boughtPosition: Float,
    nowPosition: Float,
    direction: PriceDirection,
) {
    val boughtTitle = stringResourceSafe(R.string.prediction_history_bought)
    val nowTitle = stringResourceSafe(R.string.common_now)

    when (direction) {
        PriceDirection.Flat -> CenteredMarkLabelLayout(
            position = nowPosition,
            dotDiameter = DotDiameter,
        ) {
            PriceMarkLabel(
                title = "$boughtTitle$MARK_SEPARATOR$nowTitle",
                value = now.label,
                valueColor = TangemTheme.colors3.text.primary,
                alignment = Alignment.CenterHorizontally,
            )
        }
        PriceDirection.Up -> PairMarkLabelsLayout(
            leadingPosition = boughtPosition,
            trailingPosition = nowPosition,
            dotDiameter = DotDiameter,
            spacing = LabelSpacing,
        ) {
            PriceMarkLabel(
                title = boughtTitle,
                value = bought.label,
                valueColor = TangemTheme.colors3.text.primary,
                alignment = Alignment.End,
            )
            PriceMarkLabel(
                title = nowTitle,
                value = now.label,
                valueColor = TangemTheme.colors3.text.accent.blue,
                alignment = Alignment.Start,
            )
        }
        PriceDirection.Down -> PairMarkLabelsLayout(
            leadingPosition = nowPosition,
            trailingPosition = boughtPosition,
            dotDiameter = DotDiameter,
            spacing = LabelSpacing,
        ) {
            PriceMarkLabel(
                title = nowTitle,
                value = now.label,
                valueColor = TangemTheme.colors3.text.status.error,
                alignment = Alignment.End,
            )
            PriceMarkLabel(
                title = boughtTitle,
                value = bought.label,
                valueColor = TangemTheme.colors3.text.primary,
                alignment = Alignment.Start,
            )
        }
    }
}

@Composable
private fun PriceMarkLabel(title: String, value: TextReference, valueColor: Color, alignment: Alignment.Horizontal) {
    Column(horizontalAlignment = alignment) {
        Text(
            text = title,
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
        )
        Text(
            text = value.resolveReference(),
            style = TangemTheme.typography3.caption.medium,
            color = valueColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun CenteredMarkLabelLayout(position: Float, dotDiameter: Dp, content: @Composable () -> Unit) {
    val dotDiameterPx = with(LocalDensity.current) { dotDiameter.toPx() }
    Layout(modifier = Modifier.fillMaxWidth(), content = content) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeable = measurables.firstOrNull()?.measure(childConstraints)
            ?: return@Layout layout(constraints.maxWidth, 0) {}
        val width = constraints.maxWidth
        val anchorX = markerX(position = position, width = width.toFloat(), dotDiameter = dotDiameterPx)
        val maxX = (width - placeable.width).coerceAtLeast(0)
        val x = (anchorX - placeable.width / 2f).roundToInt().coerceIn(0, maxX)
        layout(width = width, height = placeable.height) {
            placeable.placeRelative(x = x, y = 0)
        }
    }
}

@Composable
private fun PairMarkLabelsLayout(
    leadingPosition: Float,
    trailingPosition: Float,
    dotDiameter: Dp,
    spacing: Dp,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val dotDiameterPx = with(density) { dotDiameter.toPx() }
    val spacingPx = with(density) { spacing.roundToPx() }
    Layout(modifier = Modifier.fillMaxWidth(), content = content) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        if (placeables.size < 2) return@Layout layout(constraints.maxWidth, 0) {}

        val leading = placeables[0]
        val trailing = placeables[1]
        val width = constraints.maxWidth
        val leadingAnchorX = markerX(position = leadingPosition, width = width.toFloat(), dotDiameter = dotDiameterPx)
        val trailingAnchorX = markerX(position = trailingPosition, width = width.toFloat(), dotDiameter = dotDiameterPx)

        if (leading.width + spacingPx + trailing.width <= width) {
            val maxLeadingX = (width - trailing.width - spacingPx - leading.width).coerceAtLeast(0)
            val leadingX = (leadingAnchorX - leading.width).roundToInt().coerceIn(0, maxLeadingX)
            val minTrailingX = leadingX + leading.width + spacingPx
            val maxTrailingX = (width - trailing.width).coerceAtLeast(minTrailingX)
            val trailingX = trailingAnchorX.roundToInt().coerceIn(minTrailingX, maxTrailingX)
            val height = maxOf(leading.height, trailing.height)
            layout(width = width, height = height) {
                leading.placeRelative(x = leadingX, y = 0)
                trailing.placeRelative(x = trailingX, y = 0)
            }
        } else {
            val leadingX = (leadingAnchorX - leading.width).roundToInt()
                .coerceIn(0, (width - leading.width).coerceAtLeast(0))
            val trailingX = trailingAnchorX.roundToInt()
                .coerceIn(0, (width - trailing.width).coerceAtLeast(0))
            val height = leading.height + spacingPx + trailing.height
            layout(width = width, height = height) {
                leading.placeRelative(x = leadingX, y = 0)
                trailing.placeRelative(x = trailingX, y = leading.height + spacingPx)
            }
        }
    }
}

private fun markerX(position: Float, width: Float, dotDiameter: Float): Float {
    val radius = dotDiameter / 2f
    if (width <= dotDiameter) return radius
    return (width * position).coerceIn(radius, width - radius)
}

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketPositionPriceRangePreview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PolymarketPositionPriceRange(
                state = PriceRange(
                    minLabel = stringReference("0%"),
                    maxLabel = stringReference("100%"),
                    bought = PriceMark(position = 0.50f, label = stringReference("50%")),
                    now = PriceMark(position = 0.5804f, label = stringReference("58.04%")),
                ),
            )
            PolymarketPositionPriceRange(
                state = PriceRange(
                    minLabel = stringReference("0%"),
                    maxLabel = stringReference("100%"),
                    bought = PriceMark(position = 0.5804f, label = stringReference("58.04%")),
                    now = PriceMark(position = 0.50f, label = stringReference("50%")),
                ),
            )
            PolymarketPositionPriceRange(
                state = PriceRange(
                    minLabel = stringReference("0%"),
                    maxLabel = stringReference("100%"),
                    bought = PriceMark(position = 0.50f, label = stringReference("50%")),
                    now = PriceMark(position = 0.50f, label = stringReference("50%")),
                ),
            )
        }
    }
}