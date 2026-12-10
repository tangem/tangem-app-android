package com.tangem.domain.txhistory.models

/** How far the loading of one list, of the wallet or of one of its token accounts, has come */
sealed interface SolanaLoadState {

    /** Nothing of the list is loaded: ask for the first page */
    data object NotStarted : SolanaLoadState

    /** The pages before [paginationToken] are loaded: go on with it */
    data class InProgress(val paginationToken: String) : SolanaLoadState

    /** The list is loaded down to its oldest transaction */
    data object Completed : SolanaLoadState
}