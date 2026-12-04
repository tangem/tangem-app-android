package com.tangem.features.kyc

import com.google.common.truth.Truth.assertThat
import com.sumsub.sns.core.data.model.SNSCompletionResult
import com.sumsub.sns.core.data.model.SNSSDKState
import com.tangem.domain.tangempay.KycSdkState
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents.KycSdkStatus
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class KycSdkStateConverterTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToKycSdkState {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN sdk state WHEN toKycSdkState THEN returns stored state`(model: ToKycSdkStateModel) {
            // Act
            val actual = KycSdkStateConverter.toKycSdkState(model.state)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ToKycSdkStateModel(state = SNSSDKState.Ready, expected = null),
            ToKycSdkStateModel(state = SNSSDKState.Initial, expected = KycSdkState.INITIAL),
            ToKycSdkStateModel(state = SNSSDKState.Incomplete, expected = KycSdkState.INCOMPLETE),
            ToKycSdkStateModel(state = SNSSDKState.Pending, expected = KycSdkState.PENDING),
            ToKycSdkStateModel(state = SNSSDKState.TemporarilyDeclined, expected = KycSdkState.TEMPORARILY_DECLINED),
            ToKycSdkStateModel(state = SNSSDKState.FinallyRejected, expected = KycSdkState.FINALLY_REJECTED),
            ToKycSdkStateModel(state = SNSSDKState.Approved, expected = KycSdkState.APPROVED),
        ) + failedStates().map { ToKycSdkStateModel(state = it, expected = null) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToClosedStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN completion result and sdk state WHEN toClosedStatus THEN returns analytics status`(
            model: ToClosedStatusModel,
        ) {
            // Act
            val actual = KycSdkStateConverter.toClosedStatus(model.result, model.state)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            closedNormally(state = SNSSDKState.Ready, expected = KycSdkStatus.NONE),
            closedNormally(state = SNSSDKState.Initial, expected = KycSdkStatus.INITIAL),
            closedNormally(state = SNSSDKState.Incomplete, expected = KycSdkStatus.INCOMPLETE),
            closedNormally(state = SNSSDKState.Pending, expected = KycSdkStatus.PENDING),
            closedNormally(state = SNSSDKState.TemporarilyDeclined, expected = KycSdkStatus.TEMPORARILY_DECLINED),
            closedNormally(state = SNSSDKState.FinallyRejected, expected = KycSdkStatus.FINALLY_REJECTED),
            closedNormally(state = SNSSDKState.Approved, expected = KycSdkStatus.APPROVED),
            ToClosedStatusModel(
                result = SNSCompletionResult.AbnormalTermination(Exception("crash")),
                state = SNSSDKState.Pending,
                expected = KycSdkStatus.FAILED,
            ),
            ToClosedStatusModel(
                result = SNSCompletionResult.AbnormalTermination(),
                state = SNSSDKState.Ready,
                expected = KycSdkStatus.FAILED,
            ),
        ) + failedStates().map { closedNormally(state = it, expected = KycSdkStatus.FAILED) }

        private fun closedNormally(state: SNSSDKState, expected: KycSdkStatus) = ToClosedStatusModel(
            result = SNSCompletionResult.SuccessTermination,
            state = state,
            expected = expected,
        )
    }

    private fun failedStates(): List<SNSSDKState.Failed> = listOf(
        SNSSDKState.Failed.ApplicantMisconfigured,
        SNSSDKState.Failed.ApplicantNotFound(Exception("not found")),
        SNSSDKState.Failed.InitialLoadingFailed(Exception("loading failed")),
        SNSSDKState.Failed.InvalidParameters(listOf("accessToken")),
        SNSSDKState.Failed.NetworkError(Exception("network")),
        SNSSDKState.Failed.Unauthorized,
        SNSSDKState.Failed.Unknown(Exception("unknown")),
    )

    data class ToKycSdkStateModel(val state: SNSSDKState, val expected: KycSdkState?)

    data class ToClosedStatusModel(
        val result: SNSCompletionResult,
        val state: SNSSDKState,
        val expected: KycSdkStatus,
    )
}