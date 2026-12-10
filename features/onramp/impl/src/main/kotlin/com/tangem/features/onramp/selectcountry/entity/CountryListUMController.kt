package com.tangem.features.onramp.selectcountry.entity

import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

internal class CountryListUMController(
    search: TangemSearch.State,
    loadingItems: ImmutableList<CountryItemState.Loading>,
) {

    val state: StateFlow<CountryListUM>
        field = MutableStateFlow<CountryListUM>(
            value = CountryListUM.Loading(search = search, items = loadingItems),
        )

    fun update(transformer: Transformer<CountryListUM>) {
        state.update(transformer::transform)
    }

    fun updateSearch(block: (TangemSearch.State) -> TangemSearch.State) {
        state.update { prevState -> prevState.copySealed(block(prevState.search)) }
    }
}