package com.tangem.domain.jointaccount.model

/**
 * What a joint operation does, as the screen shows it. The mode decides which shape of `SafeTx` the verifier accepts:
 * each one has its own payload and form checks, while the checks of the account, the refund and the votes are shared.
 */
sealed interface JointOperationIntent {

    /** The withdraw of the fee the operation ends with; `null` when the Safe pays from what it holds */
    val feeWithdraw: JointYieldIntent.Withdraw?

    data class Transfer(
        val transfer: JointTransferIntent,
        override val feeWithdraw: JointYieldIntent.Withdraw? = null,
    ) : JointOperationIntent

    data class Yield(
        val yield: JointYieldIntent,
        override val feeWithdraw: JointYieldIntent.Withdraw? = null,
    ) : JointOperationIntent
}