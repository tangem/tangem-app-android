package com.tangem.features.polymarket.impl.crypto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds.image.TangemIconUM
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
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

private val ButtonsGap = 8.dp
private val ButtonHeight = 40.dp

/** Pinned under the content: the result of an ended window, the way to the live one, and Up and Down. */
@Composable
internal fun PolymarketCryptoEventFooter(
    state: PolymarketCryptoFooterUM,
    eventTitle: TextReference,
    onGoToLiveClick: () -> Unit,
    onOutcomeClick: (String) -> Unit,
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
                    PolymarketOutcomeButton(
                        modifier = Modifier.weight(1f),
                        title = outcome.title,
                        price = outcome.price,
                        appearance = outcome.accent.toButtonAppearance(),
                        size = PolymarketOutcomeButton.Size.X10,
                        isEnabled = outcome.isEnabled,
                        onClick = { onOutcomeClick(outcome.assetId) },
                    )
                }
            }
        }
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