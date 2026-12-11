package com.tangem.features.onramp.selectcurrency.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.search.TangemSearch
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal sealed interface CurrenciesListUM {

    val search: TangemSearch.State

    data class Loading(
        override val search: TangemSearch.State,
        val sections: ImmutableList<CurrenciesSection<CurrencyItemState.Loading>>,
    ) : CurrenciesListUM

    data class Error(override val search: TangemSearch.State, val onRetry: () -> Unit) : CurrenciesListUM

    data class Content(
        override val search: TangemSearch.State,
        val sections: ImmutableList<CurrenciesSection<CurrencyItemState.Content>>,
    ) : CurrenciesListUM

    fun copySealed(search: TangemSearch.State = this.search): CurrenciesListUM {
        return when (this) {
            is Loading -> this.copy(search = search)
            is Error -> this.copy(search = search)
            is Content -> this.copy(search = search)
        }
    }
}