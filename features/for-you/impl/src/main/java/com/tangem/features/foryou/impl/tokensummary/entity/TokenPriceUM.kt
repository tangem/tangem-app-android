package com.tangem.features.foryou.impl.tokensummary.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.extensions.TextReference

/**
 * Price block under the period picker: the current [price], the [periodCaption] ("<start date> – Now") and the
 * price change over the selected period. [change] is `null` when the market data has no change for that period.
 */
@Immutable
internal data class TokenPriceUM(
    val price: String,
    val periodCaption: TextReference,
    val change: Change?,
) {

    data class Change(val text: String, val type: PriceChangeType)
}