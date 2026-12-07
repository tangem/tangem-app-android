package com.tangem.features.polymarket.impl.common.positions

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.messagebubble.TangemMessageBubble
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.toBubbleVariant
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun PolymarketBets(
    bets: ImmutableList<PolymarketBetUM>,
    onCashOutClick: (PolymarketBetUM) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            modifier = Modifier.semantics { heading() },
            text = stringResourceSafe(R.string.prediction_history_your_bet),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
            maxLines = 1,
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
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TangemMessageBubble(
                text = bet.outcome,
                variant = bet.accent.toBubbleVariant(),
                modifier = Modifier.widthIn(max = 120.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column {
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
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X7,
            text = bet.cashOut,
            isEnabled = bet.isCashOutEnabled,
            onClick = onCashOutClick,
        )
    }
}

@Preview(name = "Light", widthDp = 360, showBackground = true)
@Preview(name = "Dark", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketBetsPreview() {
    TangemThemePreviewRedesign {
        PolymarketBets(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.secondary)
                .padding(16.dp),
            bets = persistentListOf(
                PolymarketBetUM(
                    marketId = "market",
                    assetId = "home",
                    outcome = stringReference("Arsenal"),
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