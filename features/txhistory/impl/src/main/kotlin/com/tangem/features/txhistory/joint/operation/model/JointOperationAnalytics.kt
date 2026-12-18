package com.tangem.features.txhistory.joint.operation.model

import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.domain.jointaccount.model.JointOperationSignError
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.txhistory.joint.operation.model.JointOperationState.Role

/** @param signedOperation the operation as the backend returned it after the signature */
internal fun operationSignedEvent(
    state: JointOperationState,
    signedOperation: JointOperation,
    currency: CryptoCurrency,
): JointAccountAnalyticsEvent.OperationSigned {
    val signedBy = signedOperation.signatures
        .filter { it.state == JointOperation.MemberSignature.State.SIGNED }
        .map(JointOperation.MemberSignature::address)
        .plus(listOfNotNull(signedOperation.initiator ?: state.initiator))
        .distinct()

    return JointAccountAnalyticsEvent.OperationSigned(
        signaturesCollected = signedBy.size,
        membersCount = state.membersCount,
        threshold = state.threshold,
        // An operation executed or failed right after this signature comes back with an unknown status
        isThresholdReached = signedBy.size >= state.threshold,
        blockchain = currency.network.name,
        token = currency.symbol,
    )
}

internal fun JointOperationSignError.toAnalyticsEvent(): JointAccountError = when (this) {
    is JointOperationSignError.Failed -> JointAccountError(source = ErrorSource.Sign, cause = cause)
    else -> JointAccountError(source = ErrorSource.Sign, errorMessage = toString())
}

internal fun JointOperationRejectError.toAnalyticsEvent(role: Role): JointAccountError {
    val source = if (role == Role.INITIATOR) ErrorSource.Cancel else ErrorSource.Decline

    return when (this) {
        is JointOperationRejectError.Failed -> JointAccountError(source = source, cause = cause)
        else -> JointAccountError(source = source, errorMessage = toString())
    }
}