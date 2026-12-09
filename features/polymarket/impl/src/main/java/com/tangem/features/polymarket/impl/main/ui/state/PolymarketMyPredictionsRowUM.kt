package com.tangem.features.polymarket.impl.main.ui.state

import androidx.compose.runtime.Immutable

@Immutable
internal data class PolymarketMyPredictionsRowUM(
    val subtitle: Subtitle = Subtitle.Loading,
    val value: Value = Value.Loading,
    val isBalanceHidden: Boolean = false,
) {

    @Immutable
    sealed interface Subtitle {
        data object Loading : Subtitle
        data object Empty : Subtitle
        data class Counts(val active: String?, val resolved: String?) : Subtitle
        data object Unavailable : Subtitle
    }

    @Immutable
    sealed interface Value {
        data object Loading : Value
        data class Amount(val text: String) : Value
        data object Unavailable : Value
    }
}