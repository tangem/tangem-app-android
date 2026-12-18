package com.tangem.domain.txhistory.models.type

/**
 * How a transaction ended on the network. It is a fact of the transaction apart from what it did ([TxType]) and how it
 * was paid for ([TxFeeType]): every type can come from a transaction that failed. A failed transaction keeps the type
 * its call names, but it moved nothing, so what the type reads from what moved is `null`: each property of [TxType]
 * that can be missing says so.
 *
 * It is not `TxInfo.TransactionStatus` of the old history: the detector finds it from the records of the explorer, and
 * the two are not converted into each other.
 */
sealed interface TxStatus {

    /** The network executed the transaction, and it reverted: nothing moved, only the fee was spent */
    data object Failed : TxStatus

    /** The transaction is known, but the network has not put it into a block yet */
    data object Unconfirmed : TxStatus

    /** The network executed the transaction */
    data object Confirmed : TxStatus
}