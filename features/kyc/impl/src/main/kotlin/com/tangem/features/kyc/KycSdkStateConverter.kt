package com.tangem.features.kyc

import com.sumsub.sns.core.data.model.SNSCompletionResult
import com.sumsub.sns.core.data.model.SNSSDKState
import com.tangem.domain.tangempay.KycSdkState
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkStatus

internal object KycSdkStateConverter {

    fun toKycSdkState(state: SNSSDKState): KycSdkState? = when (state) {
        is SNSSDKState.Ready -> null
        is SNSSDKState.Failed -> null
        is SNSSDKState.Initial -> KycSdkState.INITIAL
        is SNSSDKState.Incomplete -> KycSdkState.INCOMPLETE
        is SNSSDKState.Pending -> KycSdkState.PENDING
        is SNSSDKState.TemporarilyDeclined -> KycSdkState.TEMPORARILY_DECLINED
        is SNSSDKState.FinallyRejected -> KycSdkState.FINALLY_REJECTED
        is SNSSDKState.Approved -> KycSdkState.APPROVED
    }

    fun toClosedStatus(result: SNSCompletionResult, state: SNSSDKState): KycSdkStatus {
        return when (result) {
            is SNSCompletionResult.AbnormalTermination -> KycSdkStatus.FAILED
            is SNSCompletionResult.SuccessTermination -> toClosedStatus(state)
        }
    }

    private fun toClosedStatus(state: SNSSDKState): KycSdkStatus = when (state) {
        is SNSSDKState.Ready -> KycSdkStatus.NONE
        is SNSSDKState.Failed -> KycSdkStatus.FAILED
        is SNSSDKState.Initial -> KycSdkStatus.INITIAL
        is SNSSDKState.Incomplete -> KycSdkStatus.INCOMPLETE
        is SNSSDKState.Pending -> KycSdkStatus.PENDING
        is SNSSDKState.TemporarilyDeclined -> KycSdkStatus.TEMPORARILY_DECLINED
        is SNSSDKState.FinallyRejected -> KycSdkStatus.FINALLY_REJECTED
        is SNSSDKState.Approved -> KycSdkStatus.APPROVED
    }
}