@file:Suppress("MagicNumber")

package com.tangem.features.polymarket.impl.common.ui.cryptochart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.res.TangemTheme

/** Stands in for the live chart until its first prices come; takes the room the chart takes. */
@Composable
internal fun CryptoChartSkeleton(modifier: Modifier = Modifier) {
    val timeRowHeight = with(LocalDensity.current) { TangemTheme.typography3.caption.medium.lineHeight.toDp() }
    ProvideTangemShimmer {
        Column(modifier.clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TangemShimmer(modifier = Modifier.weight(1f).height(PLOT_HEIGHT), radius = 12.dp)
                Column(Modifier.height(PLOT_HEIGHT), verticalArrangement = Arrangement.SpaceBetween) {
                    repeat(PRICE_BARS) { TangemShimmer(Modifier.size(width = PRICE_BAR_WIDTH, height = BAR_HEIGHT)) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(timeRowHeight).padding(end = PRICE_BAR_WIDTH + 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(TIME_BARS) { TangemShimmer(Modifier.size(width = 72.dp, height = BAR_HEIGHT)) }
            }
        }
    }
}

private val PLOT_HEIGHT = 364.dp
private val PRICE_BAR_WIDTH = 48.dp
private val BAR_HEIGHT = 12.dp
private const val PRICE_BARS = 5
private const val TIME_BARS = 4