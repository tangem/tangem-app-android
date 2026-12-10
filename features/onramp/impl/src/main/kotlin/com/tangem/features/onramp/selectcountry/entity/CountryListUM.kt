package com.tangem.features.onramp.selectcountry.entity

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.ds2.search.TangemSearch
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal sealed interface CountryListUM {

    val search: TangemSearch.State

    data class Loading(
        override val search: TangemSearch.State,
        val items: ImmutableList<CountryItemState.Loading>,
    ) : CountryListUM

    data class Error(override val search: TangemSearch.State, val onRetry: () -> Unit) : CountryListUM

    data class Content(
        override val search: TangemSearch.State,
        val items: ImmutableList<CountryItemState.WithContent>,
    ) : CountryListUM

    fun copySealed(search: TangemSearch.State = this.search): CountryListUM {
        return when (this) {
            is Loading -> this.copy(search = search)
            is Error -> this.copy(search = search)
            is Content -> this.copy(search = search)
        }
    }
}