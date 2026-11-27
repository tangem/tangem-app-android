package com.tangem.lib.auth.session

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class WalletNotAuthorizedErrorParserTest {

    private val parser = WalletNotAuthorizedErrorParser(NetworkJsonFactory.create())

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN api error WHEN isWalletNotAuthorized THEN only a 403 with the code matches`(model: ErrorModel) {
        // Act
        val actual = parser.isWalletNotAuthorized(model.error)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ErrorModel(name = "refusal with wallet id", error = http(Code.FORBIDDEN, FULL_BODY), expected = true),
        ErrorModel(
            name = "refusal without wallet id",
            error = http(Code.FORBIDDEN, """{"status":403,"code":"WALLET_NOT_AUTHORIZED"}"""),
            expected = true,
        ),
        ErrorModel(name = "401 with the code", error = http(Code.UNAUTHORIZED, FULL_BODY), expected = false),
        ErrorModel(
            name = "403 with another code",
            error = http(Code.FORBIDDEN, """{"code":"FORBIDDEN"}"""),
            expected = false,
        ),
        ErrorModel(name = "403 without body", error = http(Code.FORBIDDEN, null), expected = false),
        ErrorModel(name = "403 with non-json body", error = http(Code.FORBIDDEN, "Forbidden"), expected = false),
        ErrorModel(name = "network error", error = ApiResponseError.NetworkException(), expected = false),
    )

    private fun http(code: Code, body: String?): ApiResponseError {
        return ApiResponseError.HttpException(code = code, message = null, errorBody = body)
    }

    internal data class ErrorModel(val name: String, val error: ApiResponseError, val expected: Boolean) {
        override fun toString(): String = name
    }

    private companion object {
        const val FULL_BODY = """{"message":"Wallet is not registered for this device","error":"Forbidden",""" +
            """"statusCode":403,"code":"WALLET_NOT_AUTHORIZED","walletId":"0A0B0C"}"""
    }
}