package com.tangem.domain.txhistory.models

/** How far the loading of one explorer list of an address has come */
sealed interface EtherscanLoadState {

    /** Nothing of the list is loaded: ask for the latest block */
    data object NotStarted : EtherscanLoadState

    /** The pages above [nextEndBlock] are loaded: go on with it as the `endBlock` */
    data class InProgress(val nextEndBlock: Long) : EtherscanLoadState

    /** The list is loaded down to its oldest record */
    data object Completed : EtherscanLoadState
}

/** The state of each of the three explorer lists of an address */
data class EtherscanLoadStates(
    val normal: EtherscanLoadState,
    val token: EtherscanLoadState,
    val internal: EtherscanLoadState,
)