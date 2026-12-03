package com.tangem.domain.transaction.models

/**
 * [Single] carries exactly one user call. [Batch] carries several user calls in execution order, wrapped by the
 * fee-plan sub-calls of a token-paid fee.
 */
sealed interface GaslessPayload {

    data class Single(val data: GaslessTransactionData) : GaslessPayload

    data class Batch(val data: GaslessBatchTransactionData) : GaslessPayload
}