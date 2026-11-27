package com.tangem.features.mcp.api.analytics

import com.tangem.core.remote.response.ApiResponseError
import com.tangem.domain.mcp.models.McpWalletNotLinkedException

/** Error codes the MCP analytics reports, in the format of the intent events. */
object McpAnalyticsErrorCode {

    const val UNKNOWN = "unknown"

    private const val NETWORK = "network"
    private const val WALLET_NOT_LINKED = "403"
    private const val TIMEOUT = "timeout"

    fun of(error: Throwable): String = when (error) {
        is ApiResponseError.HttpException -> error.code.numericCode.toString()
        is McpWalletNotLinkedException -> WALLET_NOT_LINKED
        is ApiResponseError.NetworkException -> NETWORK
        is ApiResponseError.TimeoutException -> TIMEOUT
        else -> UNKNOWN
    }
}