package com.tangem.features.walletconnect.connections.model

import com.tangem.core.remote.response.ApiResponseError

/** Error codes the history analytics reports, in the format of the authorization and intent ones. */
internal object McpIntentHistoryErrorCode {

    private const val NETWORK = "network"
    private const val TIMEOUT = "timeout"
    private const val UNKNOWN = "unknown"

    fun of(error: Throwable): String = when (error) {
        is ApiResponseError.HttpException -> error.code.numericCode.toString()
        is ApiResponseError.NetworkException -> NETWORK
        is ApiResponseError.TimeoutException -> TIMEOUT
        else -> UNKNOWN
    }
}