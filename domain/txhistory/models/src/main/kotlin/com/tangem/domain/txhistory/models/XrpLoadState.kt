package com.tangem.domain.txhistory.models

/** How far the loading of the XRP Ledger history of an account has come */
sealed interface XrpLoadState {

    /** Nothing of the list is loaded: ask for the first page */
    data object NotStarted : XrpLoadState

    /** The pages before [marker] are loaded: go on with it */
    data class InProgress(val marker: String) : XrpLoadState

    /** The list is loaded down to its oldest transaction */
    data object Completed : XrpLoadState
}