package com.tangem.domain.jointaccount.model

import com.tangem.domain.models.currency.CryptoCurrency

/**
 * What a joint operation does, decoded from its `SafeTx` and matched to a currency the account holds. Sealed so a
 * place that reads a recipient or an amount cannot be handed a Yield Mode operation by mistake.
 */
sealed interface JointOperationSubject {

    val currency: CryptoCurrency

    /** The withdraw of the fee the operation ends with; `null` when the Safe pays from what it holds */
    val feeWithdraw: JointYieldIntent.Withdraw?
}

/** Whether the operation moves funds to a recipient: a transfer, or a token sent through its Yield Module */
val JointOperationSubject.isSending: Boolean
    get() = when (this) {
        is JointOperationTransfer -> true
        is JointOperationYield -> intent is JointYieldIntent.Send
    }