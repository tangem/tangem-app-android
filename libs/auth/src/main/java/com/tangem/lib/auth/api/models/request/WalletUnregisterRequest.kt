package com.tangem.lib.auth.api.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Wallet unregister request — unbinds a wallet from the authenticated device.
 *
 * On success the server returns
 * [com.tangem.lib.auth.api.models.response.TokenApiResponse] (a fresh session token pair
 * reflecting the updated set of bound wallets).
 */
@Serializable
@JsonClass(generateAdapter = true)
data class WalletUnregisterRequest(
    /** Base64-encoded wallet identifier to unbind. */
    @Json(name = "walletId") val walletId: String,
    @SerialName("eraseData") @Json(name = "eraseData") val shouldDeleteSocialRecovery: Boolean? = null,
)