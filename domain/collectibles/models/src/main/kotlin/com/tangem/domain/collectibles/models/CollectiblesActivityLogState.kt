package com.tangem.domain.collectibles.models

sealed interface CollectiblesActivityLogState {

    /** Nothing to show yet: no cache and the first page is on its way. */
    data object Loading : CollectiblesActivityLogState

    /** Nothing to show: no cache and the first page failed. */
    data class Error(val cause: Throwable) : CollectiblesActivityLogState

    /**
     * @property events newest first
     * @property isRefreshing the first page is being loaded again over what is shown
     * @property isRefreshFailed the last refresh failed, or the backend's events did, so [events] may be out of date
     */
    data class Content(
        val events: List<CollectibleActivityEvent>,
        val isRefreshing: Boolean,
        val isRefreshFailed: Boolean,
        val nextPage: NextPage,
    ) : CollectiblesActivityLogState

    enum class NextPage {
        /** Nothing is loading: the next page is not asked for yet, or there is none. */
        Idle,
        Loading,
        Failed,
    }
}