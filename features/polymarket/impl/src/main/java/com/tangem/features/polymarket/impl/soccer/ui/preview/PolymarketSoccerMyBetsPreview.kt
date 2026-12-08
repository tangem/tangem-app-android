package com.tangem.features.polymarket.impl.soccer.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM
import com.tangem.features.polymarket.impl.soccer.ui.PolymarketSoccerMyBetsFooter
import com.tangem.features.polymarket.impl.soccer.ui.PolymarketSoccerMyBetsGroups
import com.tangem.features.polymarket.impl.soccer.ui.state.PolymarketSoccerUM
import kotlinx.collections.immutable.persistentListOf

@Preview(name = "My bets", widthDp = 402)
@Preview(name = "My bets dark", widthDp = 402, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketSoccerMyBetsPreview() {
    TangemThemePreviewRedesign {
        Column(modifier = Modifier.background(TangemTheme.colors3.bg.primary)) {
            PolymarketSoccerMyBetsGroups(
                groups = persistentListOf(
                    PolymarketSoccerUM.MyBets.Group(
                        id = "moneyline",
                        title = stringReference("Moneyline"),
                        bets = persistentListOf(
                            bet(assetId = "home", outcome = "HOM", accent = PolymarketOutcomeAccent.Info),
                        ),
                    ),
                    PolymarketSoccerUM.MyBets.Group(
                        id = "first_half_totals",
                        title = stringReference("1st half · Totals"),
                        bets = persistentListOf(
                            bet(assetId = "over", outcome = "O 1.5", accent = PolymarketOutcomeAccent.Info),
                            PolymarketBetUM(
                                marketId = "totals",
                                assetId = "under",
                                outcome = stringReference("U 1.5"),
                                accent = PolymarketOutcomeAccent.Error,
                                shares = null,
                                value = PolymarketBetUM.Value.Status(
                                    resourceReference(R.string.prediction_crypto_confirming_order),
                                ),
                                cashOut = resourceReference(R.string.prediction_cash_out),
                                isCashOutEnabled = false,
                            ),
                        ),
                    ),
                ),
                onCashOutClick = {},
            )
            PolymarketSoccerMyBetsFooter(
                text = pluralReference(R.plurals.prediction_match_see_my_positions, 3, wrappedList(3)),
                onClick = {},
            )
        }
    }
}

private fun bet(assetId: String, outcome: String, accent: PolymarketOutcomeAccent) = PolymarketBetUM(
    marketId = "market",
    assetId = assetId,
    outcome = stringReference(outcome),
    accent = accent,
    shares = stringReference("2.38 Shares"),
    value = PolymarketBetUM.Value.Change(
        TangemPriceChange.State(stringReference("$1.12 (+12.00%)"), TangemPriceChange.Direction.Up),
    ),
    cashOut = stringReference("Cash Out · $1.12"),
    isCashOutEnabled = true,
)