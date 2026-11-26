package com.tangem.features.polymarket.impl.crypto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dot_12_filled
import com.tangem.core.ui.res.generated.icons.ic_triangle_down_12
import com.tangem.core.ui.res.generated.icons.ic_triangle_up_12
import com.tangem.features.polymarket.impl.common.ui.PolymarketLiveBadge
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoPriceUM
import com.tangem.utils.StringsSigns

private const val MIN_PRICE_TEXT_SCALE = 0.7f
private const val MIN_MOVE_TEXT_SCALE = 0.5f
private const val LARGE_FONT_SCALE = 1.3f

/** The first item of the screen: the event's question and where its window stands in time. */
@Composable
internal fun PolymarketCryptoEventHeader(state: PolymarketCryptoEventUM.Content, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = state.title.resolveReference(),
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography3.heading.medium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.isLive) PolymarketLiveBadge()
            state.countdown?.let { countdown ->
                TangemBadge(text = countdown, status = TangemBadge.Status.Warning, size = TangemBadge.Size.X4)
            }
            state.categoryLabel?.let { category ->
                TangemBadge(text = category, size = TangemBadge.Size.X4)
            }
        }
    }
}

/**
 * The price to beat and the coin's price side by side. The price move stands next to its title and shrinks to the
 * room left there. With long prices, a large font, or once it has not fitted even shrunk, it takes a line of its
 * own, kept in both columns so that the values stay level. Its text changes every second, so it never goes back
 * next to the title: the block must not jump.
 */
@Suppress("LongParameterList")
@Composable
internal fun PolymarketCryptoPrices(
    priceToBeat: PolymarketCryptoPriceUM,
    currentPrice: PolymarketCryptoPriceUM,
    isFinalPrice: Boolean,
    priceMove: TangemPriceChange.State?,
    isPriceMoveBelowTitle: Boolean,
    modifier: Modifier = Modifier,
) {
    var hasMoveOverflowed by remember { mutableStateOf(false) }
    val isLargeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val isMoveBelowTitle = isPriceMoveBelowTitle || isLargeFont || hasMoveOverflowed
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        PriceColumn(
            modifier = Modifier
                .weight(1f)
                .padding(start = 16.dp, end = 8.dp),
            title = stringResourceSafe(R.string.prediction_crypto_price_to_beat),
            titleColor = TangemTheme.colors3.text.secondary,
            value = priceToBeat,
            valueColor = TangemTheme.colors3.text.secondary,
            move = null,
            isMoveBelowTitle = isMoveBelowTitle,
            onMoveOverflow = {},
        )
        PriceColumn(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 16.dp),
            title = stringResourceSafe(
                if (isFinalPrice) R.string.prediction_crypto_final_price else R.string.prediction_crypto_current_price,
            ),
            titleColor = TangemTheme.colors3.text.primary,
            value = currentPrice,
            valueColor = TangemTheme.colors3.text.accent.yellow,
            move = priceMove,
            isMoveBelowTitle = isMoveBelowTitle,
            onMoveOverflow = { hasMoveOverflowed = true },
        )
    }
}

@Suppress("LongParameterList")
@Composable
private fun PriceColumn(
    title: String,
    titleColor: Color,
    value: PolymarketCryptoPriceUM,
    valueColor: Color,
    move: TangemPriceChange.State?,
    isMoveBelowTitle: Boolean,
    onMoveOverflow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val titleStyle = TangemTheme.typography3.body.medium
    val valueStyle = TangemTheme.typography3.heading.small
    val density = LocalDensity.current
    Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, color = titleColor, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (move != null && !isMoveBelowTitle) PriceMove(state = move, onOverflow = onMoveOverflow)
        }
        if (isMoveBelowTitle) {
            Box(
                modifier = Modifier.heightIn(min = with(density) { titleStyle.lineHeight.toDp() }),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (move != null) PriceMove(state = move, onOverflow = {})
            }
        }
        Box(
            modifier = Modifier.heightIn(min = with(density) { valueStyle.lineHeight.toDp() }),
            contentAlignment = Alignment.CenterStart,
        ) {
            when (value) {
                PolymarketCryptoPriceUM.Loading -> TangemShimmer(style = valueStyle)
                is PolymarketCryptoPriceUM.Value -> ShrinkingText(
                    text = value.text.resolveReference(),
                    color = valueColor,
                    style = valueStyle,
                    minScale = MIN_PRICE_TEXT_SCALE,
                )
                is PolymarketCryptoPriceUM.Note -> ShrinkingText(
                    text = value.text.resolveReference(),
                    color = valueColor,
                    style = titleStyle,
                    minScale = MIN_PRICE_TEXT_SCALE,
                )
            }
        }
    }
}

/** A price is never cut short while it can still shrink to fit; [onOverflow] tells when it could not. */
@Composable
private fun ShrinkingText(text: String, color: Color, style: TextStyle, minScale: Float, onOverflow: () -> Unit = {}) {
    Text(
        text = text,
        color = color,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = style.fontSize * minScale,
            maxFontSize = style.fontSize,
            stepSize = 1.sp,
        ),
        onTextLayout = { layout -> if (layout.hasVisualOverflow) onOverflow() },
    )
}

/** The design-system price change has a fixed caption size; this one is body text that shrinks to fit. */
@Composable
private fun PriceMove(state: TangemPriceChange.State, onOverflow: () -> Unit) {
    val amount = state.value.resolveReference()
    val spoken = when (state.direction) {
        TangemPriceChange.Direction.Up -> "${StringsSigns.PLUS} $amount"
        TangemPriceChange.Direction.Down -> "${StringsSigns.MINUS_SIGN} $amount"
        TangemPriceChange.Direction.Neutral -> amount
    }
    val color = when (state.direction) {
        TangemPriceChange.Direction.Up -> TangemTheme.colors3.text.accent.blue
        TangemPriceChange.Direction.Down -> TangemTheme.colors3.text.accent.red
        TangemPriceChange.Direction.Neutral -> TangemTheme.colors3.text.secondary
    }
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(12.dp),
            imageVector = when (state.direction) {
                TangemPriceChange.Direction.Up -> Icons.ic_triangle_up_12
                TangemPriceChange.Direction.Down -> Icons.ic_triangle_down_12
                TangemPriceChange.Direction.Neutral -> Icons.ic_dot_12_filled
            },
            tint = color,
            contentDescription = null,
        )
        ShrinkingText(
            text = amount,
            color = color,
            style = TangemTheme.typography3.body.medium,
            minScale = MIN_MOVE_TEXT_SCALE,
            onOverflow = onOverflow,
        )
    }
}