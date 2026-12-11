package com.tangem.data.txhistory.type

import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType

/**
 * What the detector found out about a transaction: what it did, how its fee was paid and how it ended.
 *
 * @property type what the transaction did; a failed transaction keeps the type its call names
 * @property feeType how the account paid for it
 * @property status how it ended on the network
 */
internal data class TxTypeResult(
    val type: TxType,
    val feeType: TxFeeType,
    val status: TxStatus,
)

/** The status the explorer gives a call, in the terms of the history of types */
internal fun TxInfo.TransactionStatus.toTxStatus(): TxStatus = when (this) {
    TxInfo.TransactionStatus.Failed -> TxStatus.Failed
    TxInfo.TransactionStatus.Unconfirmed -> TxStatus.Unconfirmed
    TxInfo.TransactionStatus.Confirmed -> TxStatus.Confirmed
}