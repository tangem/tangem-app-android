package com.tangem.domain.transaction.error

import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.TangemSdkError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GaslessSendErrorMapperTest {

    @ParameterizedTest
    @ProvideTestModels
    fun mapToGaslessSendError(model: TestModel) {
        // Act
        val actual = model.throwable.mapToGaslessSendError()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideFailureModels")
    fun `GIVEN failure and request phase WHEN mapToGaslessSendFailure THEN classified by what the request proves`(
        model: FailureModel,
    ) {
        // Act
        val actual = model.throwable.mapToGaslessSendFailure(isRequestStarted = model.isRequestStarted)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class TestModel(val throwable: Throwable, val expected: SendTransactionError)

    internal data class FailureModel(
        val throwable: Throwable,
        val isRequestStarted: Boolean,
        val expected: GaslessSendFailure,
    )

    private fun provideFailureModels() = listOf(
        FailureModel(
            throwable = TangemSdkError.UserCancelled(),
            isRequestStarted = false,
            expected = GaslessSendFailure.Cancelled,
        ),
        FailureModel(
            throwable = IllegalStateException("Signing failed"),
            isRequestStarted = false,
            expected = GaslessSendFailure.NotSent(SendTransactionError.DataError("Signing failed")),
        ),
        FailureModel(
            throwable = GaslessServiceException(httpCode = 503, message = "Service Unavailable"),
            isRequestStarted = false,
            expected = GaslessSendFailure.NotSent(SendTransactionError.NetworkError("Service Unavailable", "503")),
        ),
        FailureModel(
            throwable = GaslessServiceException(
                httpCode = 400,
                message = "Bad Request",
                errorCode = "GAS_ESTIMATION_FAILED",
                isRefusedBeforeBroadcast = true,
            ),
            isRequestStarted = true,
            expected = GaslessSendFailure.NotSent(
                cause = SendTransactionError.NetworkError("Bad Request", "400"),
                serviceErrorCode = "GAS_ESTIMATION_FAILED",
            ),
        ),
        FailureModel(
            throwable = GaslessServiceException(httpCode = 400, message = "Bad Request", errorCode = "CONFLICT"),
            isRequestStarted = true,
            expected = GaslessSendFailure.OutcomeUnknown(
                cause = SendTransactionError.NetworkError("Bad Request", "400"),
                serviceErrorCode = "CONFLICT",
            ),
        ),
        FailureModel(
            throwable = GaslessServiceException(httpCode = 503, message = "Service Unavailable"),
            isRequestStarted = true,
            expected = GaslessSendFailure.OutcomeUnknown(
                SendTransactionError.NetworkError("Service Unavailable", "503"),
            ),
        ),
        FailureModel(
            throwable = GaslessServiceException(httpCode = null, message = "Gasless service request timed out"),
            isRequestStarted = true,
            expected = GaslessSendFailure.OutcomeUnknown(
                SendTransactionError.NetworkError("Gasless service request timed out", null),
            ),
        ),
        FailureModel(
            throwable = IllegalArgumentException("Tx hash must not be blank"),
            isRequestStarted = true,
            expected = GaslessSendFailure.OutcomeUnknown(
                SendTransactionError.DataError("Tx hash must not be blank"),
            ),
        ),
        FailureModel(
            throwable = TangemSdkError.UserCancelled(),
            isRequestStarted = true,
            expected = GaslessSendFailure.OutcomeUnknown(SendTransactionError.UserCancelledError),
        ),
    )

    private fun provideTestModels() = listOf(
        TestModel(
            throwable = TangemSdkError.UserCancelled(),
            expected = SendTransactionError.UserCancelledError,
        ),
        TestModel(
            throwable = GaslessServiceException(httpCode = 503, message = "Service Unavailable"),
            expected = SendTransactionError.NetworkError(message = "Service Unavailable", code = "503"),
        ),
        TestModel(
            throwable = GaslessServiceException(httpCode = null, message = "Gasless service is unreachable"),
            expected = SendTransactionError.NetworkError(message = "Gasless service is unreachable", code = null),
        ),
        TestModel(
            throwable = IllegalStateException("Uncompiled transaction data required"),
            expected = SendTransactionError.DataError(message = "Uncompiled transaction data required"),
        ),
    )
}