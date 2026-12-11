package com.tangem.data.polymarket.error

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.createNetworkJsonCodec
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionWithdrawErrorResolverTest {

    private val resolver = PredictionWithdrawErrorResolver(ProblemDetailParser(errorBodyDecoder = createNetworkJsonCodec()))

    @ParameterizedTest
    @ProvideTestModels
    fun resolve(model: TestModel) {
        // Act
        val actual = resolver.resolve(model.error)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class TestModel(val error: ApiResponseError, val expected: PredictionWithdrawError)

    private fun provideTestModels() = listOf(
        TestModel(
            error = http(code = Code.BAD_REQUEST, detail = "data is not a transfer"),
            expected = PredictionWithdrawError.InvalidRequest("data is not a transfer"),
        ),
        TestModel(http(code = Code.UNAUTHORIZED), PredictionWithdrawError.Unauthorized),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.FORBIDDEN,
                message = "",
                errorBody = WALLET_NOT_AUTHORIZED,
            ),
            expected = PredictionWithdrawError.WalletNotAuthorized,
        ),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.UNAUTHORIZED,
                message = "",
                errorBody = WALLET_NOT_AUTHORIZED,
            ),
            expected = PredictionWithdrawError.Unauthorized,
        ),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.FORBIDDEN,
                message = "",
                errorBody = """{"status":403,"detail":"Deposit wallet belongs to another account"}""",
            ),
            expected = PredictionWithdrawError.ForeignDepositWallet("Deposit wallet belongs to another account"),
        ),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.FORBIDDEN,
                message = "",
                errorBody = """{"code":"FOREIGN_DEPOSIT_WALLET"}""",
            ),
            expected = PredictionWithdrawError.ForeignDepositWallet(detail = null),
        ),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.FORBIDDEN,
                message = "",
                errorBody = """{"reason":"FOREIGN_DEPOSIT_WALLET"}""",
            ),
            expected = PredictionWithdrawError.ForeignDepositWallet(detail = null),
        ),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.FORBIDDEN,
                message = "",
                errorBody = """{"status":400,"detail":"forbidden"}""",
            ),
            expected = PredictionWithdrawError.Unexpected(httpCode = Code.FORBIDDEN.numericCode, detail = "forbidden"),
        ),
        TestModel(
            error = ApiResponseError.HttpException(code = Code.FORBIDDEN, message = "", errorBody = "<html>blocked</html>"),
            expected = PredictionWithdrawError.Unexpected(httpCode = Code.FORBIDDEN.numericCode, detail = null),
        ),
        TestModel(
            error = http(code = Code.FORBIDDEN, detail = "forbidden"),
            expected = PredictionWithdrawError.Unexpected(httpCode = Code.FORBIDDEN.numericCode, detail = "forbidden"),
        ),
        TestModel(http(code = Code.NOT_FOUND), PredictionWithdrawError.NotFound),
        TestModel(
            error = http(code = Code.CONFLICT, detail = "A different withdrawal with nonce 7 is already recorded"),
            expected = PredictionWithdrawError.NonceTaken("A different withdrawal with nonce 7 is already recorded"),
        ),
        TestModel(
            error = http(code = Code.CONFLICT, detail = "The deposit wallet is DEPLOYMENT_IN_PROGRESS"),
            expected = PredictionWithdrawError.Conflict("The deposit wallet is DEPLOYMENT_IN_PROGRESS"),
        ),
        TestModel(http(code = Code.CONFLICT), PredictionWithdrawError.Conflict(detail = null)),
        TestModel(
            error = http(code = Code.UNPROCESSABLE_ENTITY, detail = "invalid signature"),
            expected = PredictionWithdrawError.RelayerRejected("invalid signature"),
        ),
        TestModel(http(code = Code.BAD_GATEWAY), PredictionWithdrawError.RelayerUnavailable),
        TestModel(
            error = http(code = Code.IM_A_TEAPOT, detail = "teapot"),
            expected = PredictionWithdrawError.Unexpected(httpCode = Code.IM_A_TEAPOT.numericCode, detail = "teapot"),
        ),
        TestModel(ApiResponseError.NetworkException(), PredictionWithdrawError.Network),
        TestModel(ApiResponseError.TimeoutException(), PredictionWithdrawError.Network),
        TestModel(
            error = ApiResponseError.UnknownException(cause = IllegalStateException("moshi blew up")),
            expected = PredictionWithdrawError.Unexpected(httpCode = null, detail = "moshi blew up"),
        ),
    )

    private fun http(code: Code, detail: String? = null): ApiResponseError.HttpException =
        ApiResponseError.HttpException(
            code = code,
            message = "",
            errorBody = detail?.let { """{"detail":"$it"}""" },
        )

    private companion object {
        const val WALLET_NOT_AUTHORIZED = """{"status":403,"code":"WALLET_NOT_AUTHORIZED"}"""
    }
}