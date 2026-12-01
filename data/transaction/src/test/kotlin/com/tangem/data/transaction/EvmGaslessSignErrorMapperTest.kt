package com.tangem.data.transaction

import com.google.common.truth.Truth.assertThat
import com.squareup.moshi.Moshi
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.grow.datasource.gasless.models.GaslessErrorResponse
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EvmGaslessSignErrorMapperTest {

    private val mapper = EvmGaslessSignErrorMapper(Moshi.Builder().build().adapter(GaslessErrorResponse::class.java))

    @ParameterizedTest
    @ValueSource(
        strings = [
            "VALIDATION_FAILED",
            "VALUE_NOT_SUPPORTED",
            "INVALID_BASE_GAS",
            "INVALID_FEE_RECEIVER",
            "UNSUPPORTED_CHAIN",
            "UNSUPPORTED_TOKEN",
            "INVALID_EIP7702_CHAIN_ID",
            "INVALID_EIP7702_ADDRESS",
            "INVALID_EIP7702_SIGNER",
            "INVALID_DELEGATION",
            "INVALID_SIGNATURE",
            "PRICE_BELOW_MARKET",
            "PRICE_TOLERANCE_EXCEEDED",
            "GAS_ESTIMATION_FAILED",
            "MAX_TOKEN_FEE_EXCEEDED",
            "AUTH_UNAUTHORIZED",
            "UNSUPPORTED_APP_VERSION",
            "DEVICE_RISK_TIER_NOT_ALLOWED",
            "FORBIDDEN",
            "RATE_LIMIT_EXCEEDED",
        ],
    )
    fun `GIVEN client error with a code raised before broadcast WHEN map THEN refused before broadcast`(code: String) {
        // Act
        val actual = mapper.map(httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody(code)))

        // Assert
        assertThat(actual.isRefusedBeforeBroadcast).isTrue()
        assertThat(actual.errorCode).isEqualTo(code)
    }

    @ParameterizedTest
    @MethodSource("provideStatusModels")
    fun `GIVEN code raised before broadcast WHEN map THEN refused only with a client error status`(model: StatusModel) {
        // Act
        val actual = mapper.map(httpError(model.status, errorBody(model.code)))

        // Assert
        assertThat(actual.isRefusedBeforeBroadcast).isEqualTo(model.isRefusedBeforeBroadcast)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "BROADCAST_FAILED",
            "NONCE_TOO_LOW",
            "NONCE_TOO_HIGH",
            "REPLACEMENT_UNDERPRICED",
            "INSUFFICIENT_BALANCE",
            "EXTERNAL_SERVICE_TIMEOUT",
            "INTERNAL_ERROR",
            "RPC_ERROR",
            "NONCE_LOCK_FAILED",
            "CONFLICT",
        ],
    )
    fun `GIVEN client error with a code not proving refusal WHEN map THEN broadcast is not ruled out`(code: String) {
        // Act
        val actual = mapper.map(httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody(code)))

        // Assert
        assertThat(actual.isRefusedBeforeBroadcast).isFalse()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN any other answer WHEN map THEN broadcast is not ruled out`(model: UnknownOutcomeModel) {
        // Act
        val actual = mapper.map(model.error)

        // Assert
        assertThat(actual.isRefusedBeforeBroadcast).isFalse()
        assertThat(actual.errorCode).isEqualTo(model.expectedErrorCode)
    }

    @ParameterizedTest
    @MethodSource("provideMessageModels")
    fun `GIVEN error WHEN map THEN status and message stay those of the transport error`(model: MessageModel) {
        // Act
        val actual = mapper.map(model.error)

        // Assert
        assertThat(actual.httpCode).isEqualTo(model.expectedHttpCode)
        assertThat(actual.message).isEqualTo(model.expectedMessage)
    }

    @Test
    fun `GIVEN error WHEN map THEN original error is kept as cause`() {
        // Arrange
        val error = httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody("CONFLICT"))

        // Act
        val actual = mapper.map(error)

        // Assert
        assertThat(actual.cause).isSameInstanceAs(error)
    }

    private fun provideTestModels() = listOf(
        UnknownOutcomeModel(
            name = "in-flight duplicate from a server error",
            error = serverError("CONFLICT"),
            expectedErrorCode = "CONFLICT",
        ),
        UnknownOutcomeModel(
            name = "unknown code",
            error = httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody("SOMETHING_NEW")),
            expectedErrorCode = "SOMETHING_NEW",
        ),
        UnknownOutcomeModel(
            name = "client error without a body",
            error = httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody = null),
            expectedErrorCode = null,
        ),
        UnknownOutcomeModel(
            name = "client error with a proxy page",
            error = httpError(ApiResponseError.HttpException.Code.FORBIDDEN, errorBody = "<html>Forbidden</html>"),
            expectedErrorCode = null,
        ),
        UnknownOutcomeModel(
            name = "client error with a body without a code",
            error = httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody = """{"error":{}}"""),
            expectedErrorCode = null,
        ),
        UnknownOutcomeModel(
            name = "service timeout",
            error = serverError("EXTERNAL_SERVICE_TIMEOUT"),
            expectedErrorCode = "EXTERNAL_SERVICE_TIMEOUT",
        ),
        UnknownOutcomeModel("broadcast failed", serverError("BROADCAST_FAILED"), "BROADCAST_FAILED"),
        UnknownOutcomeModel("relayer nonce too low", serverError("NONCE_TOO_LOW"), "NONCE_TOO_LOW"),
        UnknownOutcomeModel("relayer nonce too high", serverError("NONCE_TOO_HIGH"), "NONCE_TOO_HIGH"),
        UnknownOutcomeModel("underpriced", serverError("REPLACEMENT_UNDERPRICED"), "REPLACEMENT_UNDERPRICED"),
        UnknownOutcomeModel("relayer balance", serverError("INSUFFICIENT_BALANCE"), "INSUFFICIENT_BALANCE"),
        UnknownOutcomeModel("internal error", serverError("INTERNAL_ERROR"), "INTERNAL_ERROR"),
        UnknownOutcomeModel(
            name = "server error with a code raised before broadcast",
            error = serverError("GAS_ESTIMATION_FAILED"),
            expectedErrorCode = "GAS_ESTIMATION_FAILED",
        ),
        UnknownOutcomeModel("rpc error", serverError("RPC_ERROR"), "RPC_ERROR"),
        UnknownOutcomeModel("no connection", ApiResponseError.NetworkException(), expectedErrorCode = null),
        UnknownOutcomeModel("timeout", ApiResponseError.TimeoutException(), expectedErrorCode = null),
        UnknownOutcomeModel(
            name = "malformed answer",
            error = ApiResponseError.UnknownException(cause = IllegalStateException("boom")),
            expectedErrorCode = null,
        ),
    )

    private fun provideStatusModels() = listOf(
        StatusModel(ApiResponseError.HttpException.Code.BAD_REQUEST, "GAS_ESTIMATION_FAILED", true),
        StatusModel(ApiResponseError.HttpException.Code.UNAUTHORIZED, "AUTH_UNAUTHORIZED", true),
        StatusModel(ApiResponseError.HttpException.Code.FORBIDDEN, "UNSUPPORTED_APP_VERSION", true),
        StatusModel(ApiResponseError.HttpException.Code.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED", true),
        StatusModel(ApiResponseError.HttpException.Code.UNAVAILABLE_FOR_LEGAL_REASONS, "FORBIDDEN", true),
        StatusModel(ApiResponseError.HttpException.Code.NOT_MODIFIED, "GAS_ESTIMATION_FAILED", false),
        StatusModel(ApiResponseError.HttpException.Code.INTERNAL_SERVER_ERROR, "GAS_ESTIMATION_FAILED", false),
        StatusModel(ApiResponseError.HttpException.Code.SERVICE_UNAVAILABLE, "RATE_LIMIT_EXCEEDED", false),
    )

    private fun provideMessageModels() = listOf(
        MessageModel(
            error = ApiResponseError.HttpException(
                code = ApiResponseError.HttpException.Code.BAD_REQUEST,
                message = "Bad Request",
                errorBody = errorBody("GAS_ESTIMATION_FAILED"),
            ),
            expectedHttpCode = 400,
            expectedMessage = "Bad Request",
        ),
        MessageModel(
            error = httpError(ApiResponseError.HttpException.Code.BAD_REQUEST, errorBody("GAS_ESTIMATION_FAILED")),
            expectedHttpCode = 400,
            expectedMessage = "Bad Request",
        ),
        MessageModel(
            error = ApiResponseError.TimeoutException(),
            expectedHttpCode = null,
            expectedMessage = "Gasless service request timed out",
        ),
    )

    private fun serverError(code: String) =
        httpError(ApiResponseError.HttpException.Code.SERVICE_UNAVAILABLE, errorBody(code))

    private fun httpError(code: ApiResponseError.HttpException.Code, errorBody: String?) =
        ApiResponseError.HttpException(code = code, message = null, errorBody = errorBody)

    private fun errorBody(code: String) =
        """{"success":false,"error":{"code":"$code","message":"Service says no","details":null}}"""

    internal data class UnknownOutcomeModel(
        val name: String,
        val error: ApiResponseError,
        val expectedErrorCode: String?,
    ) {
        override fun toString(): String = name
    }

    internal data class StatusModel(
        val status: ApiResponseError.HttpException.Code,
        val code: String,
        val isRefusedBeforeBroadcast: Boolean,
    )

    internal data class MessageModel(
        val error: ApiResponseError,
        val expectedHttpCode: Int?,
        val expectedMessage: String,
    )
}