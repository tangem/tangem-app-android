package com.tangem.data.earn.vault.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.test.core.ProvideTestModels
import kotlinx.datetime.Instant
import kotlinx.serialization.SerializationException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnVaultErrorConverterTest {

    private val converter = EarnVaultErrorConverter(NetworkJsonFactory.create())

    @ParameterizedTest
    @ProvideTestModels
    fun convert(model: ConvertModel) {
        // Act
        val actual = converter.convert(model.error)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN network failure WHEN convert THEN Network`() {
        // Arrange
        val error = ApiResponseError.NetworkException()

        // Act
        val actual = converter.convert(error)

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.Network(error))
    }

    @Test
    fun `GIVEN undecodable response WHEN convert THEN Parsing`() {
        // Arrange
        val cause = SerializationException("Unexpected JSON token")

        // Act
        val actual = converter.convert(ApiResponseError.UnknownException(cause))

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.Parsing(cause))
    }

    @Test
    fun `GIVEN malformed number in response WHEN convert THEN Parsing`() {
        // Arrange
        val cause = NumberFormatException("Character a is neither a decimal digit number")

        // Act
        val actual = converter.convert(ApiResponseError.UnknownException(cause))

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.Parsing(cause))
    }

    data class ConvertModel(val error: ApiResponseError, val expected: EarnVaultError)

    private fun provideTestModels() = listOf(
        ConvertModel(http(503, code("VAULT_UNAVAILABLE")), EarnVaultError.VaultUnavailable),
        ConvertModel(http(404, code("VAULT_MARKET_NOT_FOUND")), EarnVaultError.MarketNotFound),
        ConvertModel(http(422, code("INSUFFICIENT_BALANCE")), EarnVaultError.InsufficientBalance),
        ConvertModel(http(422, code("RECEIVER_MISMATCH")), EarnVaultError.ReceiverMismatch),
        ConvertModel(http(422, code("UNKNOWN_TRANSACTION")), EarnVaultError.UnknownTransaction),
        ConvertModel(http(422, code("INVALID_TRANSACTION")), EarnVaultError.InvalidTransaction),
        ConvertModel(http(409, code("MODE_UNSUPPORTED")), EarnVaultError.ModeUnsupported),
        ConvertModel(
            error = http(409, """{"code":"UNITS_LOCKED","details":{"lockedUntil":"2026-11-30T00:00:00Z"}}"""),
            expected = EarnVaultError.UnitsLocked(Instant.parse("2026-11-30T00:00:00Z")),
        ),
        ConvertModel(http(409, code("UNITS_LOCKED")), EarnVaultError.UnitsLocked(lockedUntil = null)),
        ConvertModel(
            error = http(409, """{"code":"UNITS_LOCKED","details":{"lockedUntil":"soon"}}"""),
            expected = EarnVaultError.UnitsLocked(lockedUntil = null),
        ),
        ConvertModel(
            error = http(500, """{"code":"GENERIC","message":"boom"}"""),
            expected = EarnVaultError.Unknown(httpCode = 500, message = "boom"),
        ),
        ConvertModel(
            error = http(400, """{"message":"Validation failed"}"""),
            expected = EarnVaultError.Unknown(httpCode = 400, message = "Validation failed"),
        ),
        ConvertModel(http(503, "<html>"), EarnVaultError.Unknown(httpCode = 503, message = null)),
        ConvertModel(http(503, null), EarnVaultError.Unknown(httpCode = 503, message = null)),
    )

    private fun code(code: String) = """{"code":"$code"}"""

    private fun http(code: Int, body: String?) = ApiResponseError.HttpException(
        code = ApiResponseError.HttpException.Code.entries.first { it.numericCode == code },
        message = null,
        errorBody = body,
    )
}