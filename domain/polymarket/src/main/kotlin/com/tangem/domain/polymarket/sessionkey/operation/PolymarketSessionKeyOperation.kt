package com.tangem.domain.polymarket.sessionkey.operation

import arrow.core.Either
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSigningError

sealed interface PolymarketSessionKeyOperationRequest {

    data object Activate : PolymarketSessionKeyOperationRequest

    /** Sends an authorization the owner signed earlier, in the onboarding session: the operation signs nothing. */
    data class ActivateSigned(
        val authorization: PolymarketSessionKeyAuthorization,
    ) : PolymarketSessionKeyOperationRequest {

        /** Operations are logged and kept in state: a signature that can still be sent must stay out of the text. */
        override fun toString(): String =
            "ActivateSigned(nonce=${authorization.nonce}, deadline=${authorization.deadline})"
    }

    data object Reactivate : PolymarketSessionKeyOperationRequest

    data object Extend : PolymarketSessionKeyOperationRequest

    data class Revoke(val sessionKeyAddress: String) : PolymarketSessionKeyOperationRequest

    data class SetEnabled(val sessionKeyAddress: String, val isEnabled: Boolean) : PolymarketSessionKeyOperationRequest
}

internal fun PolymarketSessionKeyOperationRequest.affects(sessionKeyAddress: String): Boolean {
    val targetAddress = when (this) {
        PolymarketSessionKeyOperationRequest.Activate,
        is PolymarketSessionKeyOperationRequest.ActivateSigned,
        PolymarketSessionKeyOperationRequest.Reactivate,
        PolymarketSessionKeyOperationRequest.Extend,
        -> null
        is PolymarketSessionKeyOperationRequest.Revoke -> this.sessionKeyAddress
        is PolymarketSessionKeyOperationRequest.SetEnabled -> this.sessionKeyAddress
    }
    return targetAddress == null || targetAddress.equals(sessionKeyAddress, ignoreCase = true)
}

enum class PolymarketSessionKeyOperationStage {
    SIGNING,
    REVOKING,
    REVOKED,
    AUTHORIZING,
    CHECKING_READINESS,
    TOGGLING,
}

data class PolymarketSessionKeyOperation(
    val id: Long,
    val request: PolymarketSessionKeyOperationRequest,
    val targetAddress: String?,
    val stage: PolymarketSessionKeyOperationStage,
)

data class PolymarketSessionKeyOperationFailure(
    val error: PolymarketSessionKeyLifecycleError,
    val isAfterRevocation: Boolean,
) {

    val isCancelled: Boolean
        get() = error == PolymarketSessionKeyLifecycleError.Failed(
            PolymarketSessionKeyError.SigningFailed(PolymarketSigningError.UserCancelled),
        )
}

data class PolymarketSessionKeyOperationOutcome(
    val id: Long,
    val request: PolymarketSessionKeyOperationRequest,
    val result: Either<PolymarketSessionKeyOperationFailure, PolymarketSessionKey>,
)

data class PolymarketSessionKeyOperationState(
    val running: PolymarketSessionKeyOperation?,
    val finished: PolymarketSessionKeyOperationOutcome?,
    val lastOutcome: PolymarketSessionKeyOperationOutcome? = null,
) {

    companion object {
        val IDLE = PolymarketSessionKeyOperationState(running = null, finished = null)
    }
}

sealed interface PolymarketSessionKeyOperationStart {

    data class Started(val id: Long) : PolymarketSessionKeyOperationStart

    data object Busy : PolymarketSessionKeyOperationStart
}