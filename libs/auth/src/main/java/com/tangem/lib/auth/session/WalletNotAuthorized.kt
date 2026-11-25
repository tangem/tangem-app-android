package com.tangem.lib.auth.session

import com.tangem.core.remote.response.ApiResponseError
import com.tangem.core.remote.response.ApiResponseError.HttpException.Code
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Whether a session-protected service refused the request because this device never proved ownership of the wallet:
 * the access token carries no binding for it. The wallet has to be linked to the device again.
 */
fun ApiResponseError.isWalletNotAuthorized(): Boolean {
    val httpError = this as? ApiResponseError.HttpException ?: return false
    return WalletNotAuthorizedResponse.parse(httpError.code.numericCode, httpError.errorBody) != null
}

/** Body of the refusal, sent by every session-protected service in the same shape. */
@Serializable
internal data class WalletNotAuthorizedResponse(
    @SerialName("code") val code: String? = null,
    /** Hex `UserWalletId` of the refused wallet; some services leave it out. */
    @SerialName("walletId") val walletId: String? = null,
) {

    companion object {

        private const val WALLET_NOT_AUTHORIZED_CODE = "WALLET_NOT_AUTHORIZED"

        private val json = Json { ignoreUnknownKeys = true }

        /** @return `null` unless [statusCode] and [body] describe the refusal */
        fun parse(statusCode: Int, body: String?): WalletNotAuthorizedResponse? {
            if (statusCode != Code.FORBIDDEN.numericCode || body == null) return null

            return runCatching { json.decodeFromString<WalletNotAuthorizedResponse>(body) }.getOrNull()
                ?.takeIf { response -> response.code == WALLET_NOT_AUTHORIZED_CODE }
        }
    }
}