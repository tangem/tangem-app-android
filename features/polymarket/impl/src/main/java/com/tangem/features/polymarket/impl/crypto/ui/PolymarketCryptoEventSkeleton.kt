package com.tangem.features.polymarket.impl.crypto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.tabnavigation.TangemTabNavigation
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoPriceUM
import kotlinx.collections.immutable.toImmutableList

private const val TITLE_LINES = 2
private val BadgeHeight = 16.dp
private val LiveBadgeWidth = 46.dp
private val CountdownBadgeWidth = 64.dp
private val LoadingTabs = List(size = 4) { index -> TangemTabItemUM.Loading(id = index.toString()) }.toImmutableList()

/** The screen while its event is loading, laid out like the content that replaces it. */
@Composable
internal fun PolymarketCryptoEventSkeleton(modifier: Modifier = Modifier) {
    ProvideTangemShimmer {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(CryptoSectionGap)) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(TITLE_LINES) { TangemShimmer(style = TangemTheme.typography3.heading.medium) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TangemShimmer(modifier = Modifier.size(width = LiveBadgeWidth, height = BadgeHeight))
                    TangemShimmer(modifier = Modifier.size(width = CountdownBadgeWidth, height = BadgeHeight))
                }
            }
            PolymarketCryptoPrices(
                priceToBeat = PolymarketCryptoPriceUM.Loading,
                currentPrice = PolymarketCryptoPriceUM.Loading,
                isFinalPrice = false,
                priceMove = null,
                isPriceMoveBelowTitle = false,
            )
            TangemShimmer(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(CryptoChartHeight),
                radius = 12.dp,
            )
            TangemTabNavigation(
                modifier = Modifier.padding(top = TabsTopGap),
                tabs = LoadingTabs,
                contentPadding = PaddingValues(horizontal = 16.dp),
            )
        }
    }
}