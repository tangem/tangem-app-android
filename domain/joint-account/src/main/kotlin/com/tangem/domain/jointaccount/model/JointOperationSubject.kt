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

/**
 * Whether a member can review the operation and answer it: sign, decline or cancel. A repeated approve is not shown
 * for review yet, and a withdraw never travels on its own.
 */
val JointOperationSubject.isReviewable: Boolean
    get() = when (this) {
        is JointOperationTransfer -> true
        is JointOperationYield -> when (intent) {
            is JointYieldIntent.Send,
            is JointYieldIntent.Enable,
            is JointYieldIntent.Disable,
            -> true
            is JointYieldIntent.Approve,
            is JointYieldIntent.Withdraw,
            -> false
        }
    }