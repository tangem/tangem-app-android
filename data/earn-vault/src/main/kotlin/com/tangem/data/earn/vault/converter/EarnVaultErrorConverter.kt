package com.tangem.data.earn.vault.converter

import com.tangem.core.remote.json.NetworkJson
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.grow.datasource.earnvault.models.EarnVaultErrorCodeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultErrorResponse
import com.tangem.utils.converter.Converter
import kotlinx.datetime.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** The HTTP status alone does not tell the vault errors apart: the backend's own code comes in the body */
internal class EarnVaultErrorConverter @Inject constructor(
    @NetworkJson private val json: Json,
) : Converter<ApiResponseError, EarnVaultError> {

    override fun convert(value: ApiResponseError): EarnVaultError = when {
        value is ApiResponseError.HttpException -> value.toVaultError()
        value is ApiResponseError.UnknownException && value.cause.isDecodingFailure() ->
            EarnVaultError.Parsing(value.cause)
        else -> EarnVaultError.Network(value)
    }

    /** Numbers are decoded by `BigDecimal(raw)`, which throws outside the serialization exceptions */
    private fun Throwable.isDecodingFailure(): Boolean = this is SerializationException || this is NumberFormatException

    private fun ApiResponseError.HttpException.toVaultError(): EarnVaultError {
        val body = errorBody
            ?.let { runCatching { json.decodeFromString<EarnVaultErrorResponse>(it) }.getOrNull() }
            ?: EarnVaultErrorResponse()

        return when (body.code) {
            EarnVaultErrorCodeDto.VAULT_UNAVAILABLE -> EarnVaultError.VaultUnavailable
            EarnVaultErrorCodeDto.VAULT_MARKET_NOT_FOUND -> EarnVaultError.MarketNotFound
            EarnVaultErrorCodeDto.INSUFFICIENT_BALANCE -> EarnVaultError.InsufficientBalance
            EarnVaultErrorCodeDto.RECEIVER_MISMATCH -> EarnVaultError.ReceiverMismatch
            EarnVaultErrorCodeDto.UNKNOWN_TRANSACTION -> EarnVaultError.UnknownTransaction
            EarnVaultErrorCodeDto.INVALID_TRANSACTION -> EarnVaultError.InvalidTransaction
            EarnVaultErrorCodeDto.MODE_UNSUPPORTED -> EarnVaultError.ModeUnsupported
            EarnVaultErrorCodeDto.UNITS_LOCKED -> EarnVaultError.UnitsLocked(
                lockedUntil = body.details?.lockedUntil?.let { runCatching { Instant.parse(it) }.getOrNull() },
            )
            EarnVaultErrorCodeDto.GENERIC,
            EarnVaultErrorCodeDto.UNKNOWN,
            -> EarnVaultError.Unknown(httpCode = code.numericCode, message = body.message)
        }
    }
}