package com.tangem.domain.txhistory.models

/** How far the loading of the BlockBook list of an address has come */
sealed interface BlockBookLoadState {

    /** Nothing of the list is loaded: ask for the first page */
    data object NotStarted : BlockBookLoadState

    /** The pages before [nextPage] are loaded: go on with it */
    data class InProgress(val nextPage: Int) : BlockBookLoadState

    /** The list is loaded down to its oldest transaction */
    data object Completed : BlockBookLoadState
}