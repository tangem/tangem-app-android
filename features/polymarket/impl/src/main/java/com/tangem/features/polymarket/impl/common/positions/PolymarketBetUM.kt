package com.tangem.features.polymarket.impl.common.positions

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent

@Immutable
internal data class PolymarketBetUM(
    val marketId: String,
    val assetId: String,
    val outcome: TextReference,
    val accent: PolymarketOutcomeAccent,
    val shares: TextReference?,
    val value: Value,
    val cashOut: TextReference,
    val isCashOutEnabled: Boolean,
) {

    @Immutable
    sealed interface Value {
        data class Change(val state: TangemPriceChange.State) : Value
        data class Status(val text: TextReference) : Value
    }
}