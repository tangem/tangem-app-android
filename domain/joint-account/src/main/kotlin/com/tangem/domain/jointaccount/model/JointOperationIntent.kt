package com.tangem.domain.jointaccount.model

/**
 * What a joint operation does, as the screen shows it. The mode decides which shape of `SafeTx` the verifier accepts:
 * each one has its own payload and form checks, while the checks of the account, the refund and the votes are shared.
 */
sealed interface JointOperationIntent {

    data class Transfer(val transfer: JointTransferIntent) : JointOperationIntent

    data class Yield(val yield: JointYieldIntent) : JointOperationIntent
}