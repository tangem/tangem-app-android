package com.tangem.features.polymarket.impl.details.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM
import com.tangem.features.polymarket.impl.common.positions.PolymarketPredictions
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.common.ui.PolymarketOutcomeButton
import com.tangem.features.polymarket.impl.details.ui.state.PolymarketDetailsMarketUM
import com.tangem.features.polymarket.impl.details.ui.state.PolymarketDetailsOutcomeUM
import kotlinx.collections.immutable.ImmutableList

private val ChipShape = RoundedCornerShape(50.dp)

/** One card per market, in the order the backend serves them. */
internal fun LazyListScope.marketCards(
    markets: ImmutableList<PolymarketDetailsMarketUM>,
    onCashOutClick: (PolymarketBetUM) -> Unit,
) {
    items(items = markets, key = { it.id }) { market ->
        MarketCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            state = market,
            onCashOutClick = onCashOutClick,
        )
    }
}

@Composable
private fun MarketCard(
    state: PolymarketDetailsMarketUM,
    onCashOutClick: (PolymarketBetUM) -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemSurface(
        modifier = modifier.fillMaxWidth(),
        color = TangemTheme.colors3.bg.secondary,
        shape = PolymarketCardShape,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = state.title.resolveReference(),
                        color = TangemTheme.colors3.text.primary,
                        style = TangemTheme.typography3.body.medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResourceSafe(R.string.prediction_details_market_volume),
                            color = TangemTheme.colors3.text.secondary,
                            style = TangemTheme.typography3.caption.medium,
                            maxLines = 1,
                        )
                        Text(
                            text = state.volume.resolveReference(),
                            color = TangemTheme.colors3.text.primary,
                            style = TangemTheme.typography3.caption.medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                EventIcon(iconUrl = state.iconUrl, size = 40.dp)
            }

            if (state.outcomes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                OutcomeButtons(outcomes = state.outcomes)
            }
            if (state.bets.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                PolymarketPredictions(bets = state.bets, onCashOutClick = onCashOutClick)
            }
        }
    }
}

@Composable
private fun OutcomeButtons(outcomes: ImmutableList<PolymarketDetailsOutcomeUM>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // The first outcome carries the info appearance, the second the error one — driven by
        // position, not by label, since upstream labels aren't always "Yes"/"No".
        outcomes.forEachIndexed { index, outcome ->
            PolymarketOutcomeButton(
                modifier = Modifier.weight(1f),
                title = outcome.title,
                price = outcome.price,
                appearance = if (index == 0) {
                    PolymarketOutcomeButton.Appearance.Info
                } else {
                    PolymarketOutcomeButton.Appearance.Error
                },
                size = PolymarketOutcomeButton.Size.X11,
                onClick = outcome.onClick,
                hasPrediction = outcome.hasPrediction,
            )
        }
    }
}

/** Opens and closes the fold that holds the event's resolved markets. */
@Composable
internal fun ClosedMarketsChip(count: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            modifier = Modifier
                .clip(ChipShape)
                .background(TangemTheme.colors3.bg.secondary)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            text = "${stringResourceSafe(R.string.prediction_details_closed_markets)} ($count)",
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography3.body.medium,
            maxLines = 1,
        )
    }
}