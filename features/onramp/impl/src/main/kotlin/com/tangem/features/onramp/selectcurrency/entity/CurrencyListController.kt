package com.tangem.features.onramp.selectcurrency.entity

import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

internal class CurrencyListController(
    search: TangemSearch.State,
    loadingSections: ImmutableList<CurrenciesSection<CurrencyItemState.Loading>>,
) {
    val state: StateFlow<CurrenciesListUM>
        field = MutableStateFlow<CurrenciesListUM>(
            value = CurrenciesListUM.Loading(
                search = search,
                sections = loadingSections,
            ),
        )

    fun update(transformer: Transformer<CurrenciesListUM>) {
        state.update(transformer::transform)
    }

    fun updateSearch(block: (TangemSearch.State) -> TangemSearch.State) {
        state.update { prevState -> prevState.copySealed(block(prevState.search)) }
    }
}