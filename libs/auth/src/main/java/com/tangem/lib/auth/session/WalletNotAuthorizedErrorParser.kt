package com.tangem.lib.auth.session

import com.tangem.core.remote.json.NetworkJson
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

/**
 * Recognises the refusal a session-protected service sends when this device never proved ownership of the wallet:
 * the access token carries no binding for it, so the wallet has to be linked to the device again.
 */
class WalletNotAuthorizedErrorParser @Inject constructor(
    @NetworkJson private val json: Json,
) {

    fun isWalletNotAuthorized(error: ApiResponseError): Boolean {
        val httpError = error as? ApiResponseError.HttpException ?: return false
        return parse(httpError.code.numericCode, httpError.errorBody) != null
    }

    /** @return hex `UserWalletId` of the refused wallet, `null` if it is not a refusal or some service left it out */
    internal fun refusedWalletId(statusCode: Int, body: String?): String? = parse(statusCode, body)?.walletId

    private fun parse(statusCode: Int, body: String?): WalletNotAuthorizedResponse? {
        if (statusCode != Code.FORBIDDEN.numericCode || body == null) return null

        return runCatching { json.decodeFromString<WalletNotAuthorizedResponse>(body) }.getOrNull()
            ?.takeIf { response -> response.code == WALLET_NOT_AUTHORIZED_CODE }
    }

    @Serializable
    private data class WalletNotAuthorizedResponse(
        @SerialName("code") val code: String? = null,
        @SerialName("walletId") val walletId: String? = null,
    )

    private companion object {
        const val WALLET_NOT_AUTHORIZED_CODE = "WALLET_NOT_AUTHORIZED"
    }
}