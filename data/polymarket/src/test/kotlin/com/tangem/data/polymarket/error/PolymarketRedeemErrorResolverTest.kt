package com.tangem.data.polymarket.error

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.domain.polymarket.model.PolymarketRedeemError
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.network.createNetworkJsonDecoder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketRedeemErrorResolverTest {

    private val resolver = PolymarketRedeemErrorResolver(ProblemDetailParser(errorBodyDecoder = createNetworkJsonDecoder()))

    @ParameterizedTest
    @ProvideTestModels
    fun resolve(model: TestModel) {
        // Act
        val actual = resolver.resolve(model.error)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN a 409 saying nothing to redeem WHEN the call lookup is resolved THEN there is nothing to redeem`() {
        // Act
        val actual = resolver.resolveCallLookup(http(code = Code.CONFLICT, detail = "Nothing to redeem on market 0xabc"))

        // Assert
        assertThat(actual).isEqualTo(PolymarketRedeemError.NothingToRedeem(detail = "Nothing to redeem on market 0xabc"))
    }

    @Test
    fun `GIVEN another 409 WHEN the call lookup is resolved THEN it is unexpected`() {
        // Arrange
        val detail = "Market 0xabc is on a Polymarket protocol version that cannot be redeemed"

        // Act
        val actual = resolver.resolveCallLookup(http(code = Code.CONFLICT, detail = detail))

        // Assert
        assertThat(actual).isEqualTo(PolymarketRedeemError.Unexpected(httpCode = Code.CONFLICT.numericCode, detail = detail))
    }

    @Test
    fun `GIVEN a 409 without a detail WHEN the call lookup is resolved THEN it is unexpected`() {
        // Act
        val actual = resolver.resolveCallLookup(http(code = Code.CONFLICT))

        // Assert
        assertThat(actual).isEqualTo(PolymarketRedeemError.Unexpected(httpCode = Code.CONFLICT.numericCode, detail = null))
    }

    @Test
    fun `GIVEN a 404 WHEN the call lookup is resolved THEN it is the usual not found`() {
        // Act
        val actual = resolver.resolveCallLookup(http(code = Code.NOT_FOUND))

        // Assert
        assertThat(actual).isEqualTo(PolymarketRedeemError.NotFound)
    }

    internal data class TestModel(val error: ApiResponseError, val expected: PolymarketRedeemError)

    private fun provideTestModels() = listOf(
        TestModel(
            error = http(code = Code.BAD_REQUEST, detail = "Invalid conditionId: 0x00"),
            expected = PolymarketRedeemError.InvalidRequest("Invalid conditionId: 0x00"),
        ),
        TestModel(http(code = Code.UNAUTHORIZED), PolymarketRedeemError.Unauthorized),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.FORBIDDEN,
                message = "",
                errorBody = WALLET_NOT_AUTHORIZED,
            ),
            expected = PolymarketRedeemError.WalletNotAuthorized,
        ),
        TestModel(
            error = ApiResponseError.HttpException(
                code = Code.UNAUTHORIZED,
                message = "",
                errorBody = WALLET_NOT_AUTHORIZED,
            ),
            expected = PolymarketRedeemError.Unauthorized,
        ),
        TestModel(
            error = http(code = Code.FORBIDDEN, detail = "forbidden"),
            expected = PolymarketRedeemError.Unexpected(httpCode = Code.FORBIDDEN.numericCode, detail = "forbidden"),
        ),
        TestModel(http(code = Code.NOT_FOUND), PolymarketRedeemError.NotFound),
        TestModel(
            error = http(code = Code.UNPROCESSABLE_ENTITY, detail = "position is not redeemable"),
            expected = PolymarketRedeemError.RelayerRejected("position is not redeemable"),
        ),
        TestModel(http(code = Code.BAD_GATEWAY), PolymarketRedeemError.RelayerUnavailable),
        TestModel(
            error = http(code = Code.CONFLICT, detail = "in flight"),
            expected = PolymarketRedeemError.Unexpected(httpCode = Code.CONFLICT.numericCode, detail = "in flight"),
        ),
        TestModel(
            error = http(code = Code.IM_A_TEAPOT, detail = "teapot"),
            expected = PolymarketRedeemError.Unexpected(httpCode = Code.IM_A_TEAPOT.numericCode, detail = "teapot"),
        ),
        TestModel(ApiResponseError.NetworkException(), PolymarketRedeemError.Network),
        TestModel(ApiResponseError.TimeoutException(), PolymarketRedeemError.Network),
        TestModel(
            error = ApiResponseError.UnknownException(cause = IllegalStateException("moshi blew up")),
            expected = PolymarketRedeemError.Unexpected(httpCode = null, detail = "moshi blew up"),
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