package com.tangem.data.transaction

import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.NetworkJsonDecoder
import com.tangem.core.remote.response.decode
import com.tangem.domain.transaction.error.GaslessServiceException
import com.tangem.domain.transaction.error.TronActivationRefusal
import com.tangem.domain.transaction.error.TronAllowanceTooHigh
import com.tangem.grow.datasource.gasless.models.GaslessErrorDto
import com.tangem.grow.datasource.gasless.models.GaslessErrorResponse

/**
 * Unwraps a gasless-service response, converting a failure into [GaslessServiceException].
 *
 * Plain `getOrThrow` rethrows [ApiResponseError], whose type and HTTP status the domain layer cannot read,
 * so the send flow ends up showing an error with no code at all.
 *
 * With [errorBodyDecoder] the error body is read as well: the service's own message replaces the HTTP reason phrase,
 * and the Tron refusals the app reacts to are carried as [GaslessServiceException.tronActivationRefusal] and
 * [GaslessServiceException.tronAllowanceTooHigh].
 */
internal fun <T : Any> ApiResponse<T>.getOrThrowGaslessError(errorBodyDecoder: NetworkJsonDecoder? = null): T =
    when (this) {
        is ApiResponse.Success -> data
        is ApiResponse.Error -> throw cause.toGaslessServiceException(errorBodyDecoder)
    }

internal fun ApiResponseError.toGaslessServiceException(
    errorBodyDecoder: NetworkJsonDecoder? = null,
): GaslessServiceException = when (this) {
    is ApiResponseError.HttpException -> {
        val error = errorBodyDecoder?.let { parseError(it) }
        GaslessServiceException(
            httpCode = code.numericCode,
            // The reason phrase is absent over HTTP/2; the error body may be an arbitrarily long page from a proxy
            message = error?.message?.takeIf(String::isNotBlank)
                ?: message?.takeIf(String::isNotBlank)
                ?: code.readableName(),
            cause = this,
            tronActivationRefusal = error?.toTronActivationRefusal(),
            tronAllowanceTooHigh = error?.toTronAllowanceTooHigh(),
        )
    }
    is ApiResponseError.NetworkException -> GaslessServiceException(
        httpCode = null,
        message = "Gasless service is unreachable",
        cause = this,
    )
    is ApiResponseError.TimeoutException -> GaslessServiceException(
        httpCode = null,
        message = "Gasless service request timed out",
        cause = this,
    )
    is ApiResponseError.UnknownException -> GaslessServiceException(
        httpCode = null,
        message = cause.message?.takeIf(String::isNotBlank) ?: "Gasless service request failed",
        cause = this,
    )
}

internal fun ApiResponseError.HttpException.parseError(errorBodyDecoder: NetworkJsonDecoder): GaslessErrorDto? {
    val body = errorBody?.takeIf(String::isNotBlank) ?: return null
    // A proxy may answer with an HTML page instead of the service's JSON — that is simply "no error code".
    return errorBodyDecoder.decode<GaslessErrorResponse>(body)?.error
}

private fun GaslessErrorDto.toTronActivationRefusal(): TronActivationRefusal? = when (code) {
    "TRON_ACTIVATION_BALANCE_TOO_LOW" -> details?.minimum?.toBigIntegerOrNull()?.let(
        TronActivationRefusal::BalanceTooLow,
    )
    "TRON_ACTIVATION_RATE_LIMITED" -> TronActivationRefusal.RateLimited(isPerWallet = details?.scope == "wallet")
    else -> null
}

private fun GaslessErrorDto.toTronAllowanceTooHigh(): TronAllowanceTooHigh? {
    if (code != "TRON_ALLOWANCE_TOO_HIGH") return null
    val details = details ?: return null
    return TronAllowanceTooHigh(
        balanceRaw = details.balance?.toBigIntegerOrNull() ?: return null,
        requiredRaw = details.required?.toBigIntegerOrNull() ?: return null,
        allowanceRaw = details.allowance?.toBigIntegerOrNull() ?: return null,
        allowancesRaw = details.allowances.orEmpty().mapNotNull { (address, allowance) ->
            allowance.toBigIntegerOrNull()?.let { address to it }
        }.toMap(),
    )
}

private fun ApiResponseError.HttpException.Code.readableName(): String {
    return name.split('_').joinToString(separator = " ") { word ->
        word.lowercase().replaceFirstChar(Char::uppercaseChar)
    }
}