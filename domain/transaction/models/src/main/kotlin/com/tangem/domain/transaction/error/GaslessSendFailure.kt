package com.tangem.domain.transaction.error

sealed interface GaslessSendFailure {

    data object Cancelled : GaslessSendFailure

    /**
     * This request did not reach the network: it failed before it was sent, or the service refused it before
     * broadcasting. It says nothing about the executor nonce. When the caller signs with a nonce it passed in,
     * a refusal such as `GAS_ESTIMATION_FAILED` can mean an earlier message with that nonce has already executed,
     * so the caller reads the nonce again before offering a retry.
     */
    data class NotSent(val cause: SendTransactionError, val serviceErrorCode: String? = null) : GaslessSendFailure

    data class OutcomeUnknown(
        val cause: SendTransactionError,
        val serviceErrorCode: String? = null,
    ) : GaslessSendFailure
}