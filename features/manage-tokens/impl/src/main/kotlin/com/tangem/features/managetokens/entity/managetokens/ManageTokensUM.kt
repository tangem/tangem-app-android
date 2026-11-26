package com.tangem.features.managetokens.entity.managetokens

import androidx.compose.runtime.Immutable
import com.tangem.core.ui.components.fields.entity.SearchBarUM
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.event.StateEvent
import com.tangem.core.ui.event.consumedEvent
import com.tangem.features.managetokens.entity.item.CurrencyItemUM
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList

@Immutable
internal sealed class ManageTokensUM {

    abstract val popBack: () -> Unit
    abstract val isInitialBatchLoading: Boolean
    abstract val isNextBatchLoading: Boolean
    abstract val items: ImmutableList<CurrencyItemUM>
    abstract val topBar: ManageTokensTopBarUM?
    abstract val search: SearchBarUM
    abstract val loadMore: () -> Boolean
    abstract val scrollToTop: StateEvent<Unit>

    @RemoveWithToggle(
        toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
        description = "Replace search: SearchBarUM with TangemSearch.State and drop this getter",
    )
    val searchState: TangemSearch.State
        get() = search.toTangemSearchState()

    data class ReadContent(
        override val popBack: () -> Unit,
        override val isInitialBatchLoading: Boolean,
        override val isNextBatchLoading: Boolean,
        override val items: ImmutableList<CurrencyItemUM>,
        override val topBar: ManageTokensTopBarUM?,
        override val search: SearchBarUM,
        override val loadMore: () -> Boolean,
        override val scrollToTop: StateEvent<Unit> = consumedEvent(),
    ) : ManageTokensUM()

    data class ManageContent(
        override val popBack: () -> Unit,
        override val isInitialBatchLoading: Boolean,
        override val isNextBatchLoading: Boolean,
        override val items: ImmutableList<CurrencyItemUM>,
        override val topBar: ManageTokensTopBarUM?,
        override val search: SearchBarUM,
        override val loadMore: () -> Boolean,
        override val scrollToTop: StateEvent<Unit> = consumedEvent(),
        val saveChanges: () -> Unit,
        val hasChanges: Boolean,
        val isSavingInProgress: Boolean,
        val shouldInteractWithColdWallet: Boolean,
    ) : ManageTokensUM()

    fun copySealed(
        search: SearchBarUM = this.search,
        items: ImmutableList<CurrencyItemUM> = this.items,
        hasChanges: Boolean = this is ManageContent && this.hasChanges,
        isInitialBatchLoading: Boolean = this.isInitialBatchLoading,
        isNextBatchLoading: Boolean = this.isNextBatchLoading,
        isSavingInProgress: Boolean = this is ManageContent && this.isSavingInProgress,
        scrollToTop: StateEvent<Unit> = this.scrollToTop,
        needToInteractWithColdWallet: Boolean = this is ManageContent && this.shouldInteractWithColdWallet,
        topBar: ManageTokensTopBarUM? = this.topBar,
    ): ManageTokensUM {
        return when (this) {
            is ManageContent -> copy(
                search = search,
                items = items,
                hasChanges = hasChanges,
                isInitialBatchLoading = isInitialBatchLoading,
                isNextBatchLoading = isNextBatchLoading,
                isSavingInProgress = isSavingInProgress,
                scrollToTop = scrollToTop,
                shouldInteractWithColdWallet = needToInteractWithColdWallet,
                topBar = topBar,
            )
            is ReadContent -> copy(
                search = search,
                items = items,
                isInitialBatchLoading = isInitialBatchLoading,
                isNextBatchLoading = isNextBatchLoading,
                scrollToTop = scrollToTop,
                topBar = topBar,
            )
        }
    }
}

@RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Replace SearchBarUM with TangemSearch.State in the UMs and drop this mapping",
)
internal fun SearchBarUM.toTangemSearchState(): TangemSearch.State = TangemSearch.State(
    placeholderText = placeholderText,
    query = query,
    onQueryChange = onQueryChange,
    isActive = isActive,
    onActiveChange = onActiveChange,
    onClearClick = onClearClick,
    onCloseClick = onCancelClick,
)