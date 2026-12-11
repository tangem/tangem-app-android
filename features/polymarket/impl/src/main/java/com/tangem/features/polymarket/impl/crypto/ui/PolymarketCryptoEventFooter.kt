package com.tangem.features.polymarket.impl.crypto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.Ref
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.menu.TangemMenu
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dot_12_filled
import com.tangem.features.polymarket.impl.common.toButtonAppearance
import com.tangem.features.polymarket.impl.common.ui.PolymarketOutcomeButton
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoFooterUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import kotlinx.collections.immutable.ImmutableList

private val ButtonsGap = 8.dp
private val ButtonHeight = 40.dp
private val MenuGap = 8.dp

/** The checkmark of a held outcome takes its room from the side padding, not from the title. */
private val MarkedOutcomePadding = 8.dp

/** Pinned under the content: the result of an ended window, the way to the live one, and Up and Down. */
@Suppress("LongParameterList")
@Composable
internal fun PolymarketCryptoEventFooter(
    state: PolymarketCryptoFooterUM,
    eventTitle: TextReference,
    onGoToLiveClick: () -> Unit,
    onOutcomeClick: (String) -> Unit,
    onQuickBetClick: (String, PolymarketCryptoQuickBetUM.Action) -> Unit,
    onQuickBetDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isEmpty) return
    TangemFooter(modifier = modifier) {
        state.result?.let { result ->
            Text(
                text = result.resolveReference() + "\n" + eventTitle.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography3.caption.medium,
                textAlign = TextAlign.Center,
            )
        }
        if (state.liveLink != PolymarketCryptoFooterUM.LiveLink.Hidden) {
            TangemButton(
                modifier = Modifier.fillMaxWidth(),
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X10,
                isLoading = state.liveLink == PolymarketCryptoFooterUM.LiveLink.Loading,
                iconStart = TangemIconUM.Icon(Icons.ic_dot_12_filled),
                text = resourceReference(R.string.prediction_crypto_go_to_live_market),
                onClick = onGoToLiveClick,
            )
        }
        if (state.outcomes.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonsGap)) {
                state.outcomes.forEach { outcome ->
                    Box(modifier = Modifier.weight(1f)) {
                        PolymarketOutcomeButton(
                            modifier = Modifier.fillMaxWidth(),
                            title = outcome.title,
                            price = outcome.price,
                            appearance = outcome.accent.toButtonAppearance(),
                            size = PolymarketOutcomeButton.Size.X10,
                            hasPrediction = outcome.hasPrediction,
                            isEnabled = outcome.isEnabled,
                            horizontalPadding = MarkedOutcomePadding.takeIf { outcome.hasPrediction },
                            onClick = { onOutcomeClick(outcome.assetId) },
                        )
                        QuickBetMenu(
                            options = outcome.quickBet,
                            onOptionClick = { action -> onQuickBetClick(outcome.assetId, action) },
                            onDismiss = onQuickBetDismiss,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickBetMenu(
    options: ImmutableList<PolymarketCryptoQuickBetUM>?,
    onOptionClick: (PolymarketCryptoQuickBetUM.Action) -> Unit,
    onDismiss: () -> Unit,
) {
    val optionsWhileClosing = remember { Ref<ImmutableList<PolymarketCryptoQuickBetUM>>() }
    if (options != null) optionsWhileClosing.value = options
    val gapPx = with(LocalDensity.current) { MenuGap.roundToPx() }

    TangemMenu(
        isExpanded = options != null,
        onDismissRequest = onDismiss,
        positionProvider = remember(gapPx) { AboveButtonPositionProvider(gapPx = gapPx) },
    ) {
        optionsWhileClosing.value?.forEachIndexed { index, option ->
            if (index > 0 && option.action == PolymarketCryptoQuickBetUM.Action.CashOut) TangemMenu.Divider()
            TangemMenu.Item(
                label = option.title,
                description = option.caption,
                isEnabled = option.isEnabled,
                onClick = { onOptionClick(option.action) },
            )
        }
    }
}

/**
 * The menu's own placement keeps a margin to the bottom of the window, which a menu over a footer button cannot
 * keep, and then opens it at the top of the screen. This one puts it right above the button, edge to edge with it.
 */
private class AboveButtonPositionProvider(private val gapPx: Int) : PopupPositionProvider {

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val leftAligned = anchorBounds.left
        val rightAligned = anchorBounds.right - popupContentSize.width
        val (startAligned, endAligned) = when (layoutDirection) {
            LayoutDirection.Ltr -> leftAligned to rightAligned
            LayoutDirection.Rtl -> rightAligned to leftAligned
        }
        val x = sequenceOf(startAligned, endAligned).firstOrNull { it in 0..maxX } ?: startAligned.coerceIn(0, maxX)
        val y = (anchorBounds.top - gapPx - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(x = x, y = y)
    }
}

@Composable
internal fun PolymarketCryptoEventFooterSkeleton(modifier: Modifier = Modifier) {
    TangemFooter(modifier = modifier) {
        ProvideTangemShimmer {
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonsGap)) {
                repeat(times = 2) {
                    TangemShimmer(
                        modifier = Modifier
                            .weight(1f)
                            .height(ButtonHeight),
                        radius = ButtonHeight / 2,
                    )
                }
            }
        }
    }
}