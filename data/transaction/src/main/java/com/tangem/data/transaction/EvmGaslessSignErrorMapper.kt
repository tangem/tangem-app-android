package com.tangem.data.transaction

import com.squareup.moshi.JsonAdapter
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.transaction.error.GaslessServiceException
import com.tangem.grow.datasource.gasless.models.GaslessErrorResponse

internal class EvmGaslessSignErrorMapper(private val errorAdapter: JsonAdapter<GaslessErrorResponse>) {

    fun map(cause: ApiResponseError): GaslessServiceException {
        val exception = cause.toGaslessServiceException()
        val httpError = cause as? ApiResponseError.HttpException ?: return exception
        val errorCode = httpError.parseError(errorAdapter)?.code
        return GaslessServiceException(
            httpCode = exception.httpCode,
            message = exception.message,
            cause = cause,
            errorCode = errorCode,
            isRefusedBeforeBroadcast = httpError.code.numericCode in HTTP_CLIENT_ERRORS &&
                errorCode in REFUSED_BEFORE_BROADCAST_CODES,
        )
    }

    private companion object {
        val HTTP_CLIENT_ERRORS = 400 until 500
        val REFUSED_BEFORE_BROADCAST_CODES = setOf(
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
            "CONFLICT",
        )
    }
}